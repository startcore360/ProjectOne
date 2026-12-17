BEGIN;
-- Rollback of 137_v41_standalone_school_hierarchy.sql.
-- Grants and the removal of direct notice publishing already applied to tenant roles are left as they are:
-- some may have been held before this migration. Remove them by hand if a tenant needs it.

DROP TRIGGER IF EXISTS trg_standalone_school_actions ON app.user_role_assignment;
DROP FUNCTION IF EXISTS app.fn_standalone_school_role_assigned();
DROP FUNCTION IF EXISTS app.fn_apply_standalone_school_actions(uuid, uuid, uuid);
DROP FUNCTION IF EXISTS app.fn_standalone_school_revokes();
DROP FUNCTION IF EXISTS app.fn_standalone_school_grants();

-- fn_rolldown_resolve back to the context rule of migration 56.
DO $$
DECLARE d text;
BEGIN
  d := pg_get_functiondef('app.fn_rolldown_resolve(uuid,text,text)'::regprocedure);
  IF d LIKE '%STANDALONE_SCHOOL%' THEN
    d := replace(d, E'IF v_ctx = ''SCHOOL'' AND app.fn_is_standalone_school(v_tenant) THEN v_ctx := ''STANDALONE_SCHOOL''; END IF;\n  FOR i IN 1..6 LOOP', 'FOR i IN 1..6 LOOP');
    EXECUTE d;
  END IF;
END $$;

DELETE FROM ref.role_rolldown_default WHERE context = 'STANDALONE_SCHOOL';
ALTER TABLE ref.role_rolldown_default DROP CONSTRAINT IF EXISTS ck_role_rolldown_default_context;
ALTER TABLE ref.role_rolldown_default ADD CONSTRAINT ck_role_rolldown_default_context
  CHECK (context IN ('COLLEGE', 'SCHOOL', 'UNIVERSITY_WIDE'));

DELETE FROM ref.permission_matrix_cell WHERE role_code = 'OFFICE_ADMIN_MANAGER';
DELETE FROM ref.standard_role_action WHERE role_code = 'OFFICE_ADMIN_MANAGER';
DELETE FROM ref.standard_role WHERE role_code = 'OFFICE_ADMIN_MANAGER'
   AND NOT EXISTS (SELECT 1 FROM app.role_definition rd WHERE rd.role_code = 'OFFICE_ADMIN_MANAGER');

-- Decision D guard back to migration 20.
CREATE OR REPLACE FUNCTION app.fn_role_action_never_allowed() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
  v_class text := app.fn_never_allowed_class(NEW.action_code);
  v_origin text;
  v_code text;
  v_base text;
BEGIN
  IF v_class IS NULL THEN
    RETURN NEW;
  END IF;
  IF v_class = 'DATA_PROTECTION' THEN
    RAISE EXCEPTION 'NEVER_ALLOWED_ACTION: % stays with the platform Data Protection Officer and cannot be held by a tenant role [TPA-04, CR-03]', NEW.action_code
      USING ERRCODE = 'check_violation';
  END IF;
  SELECT role_origin, role_code, base_standard_role INTO v_origin, v_code, v_base
    FROM app.role_definition
   WHERE tenant_id = NEW.tenant_id AND role_definition_id = NEW.role_definition_id;
  IF v_origin = 'STANDARD' AND EXISTS (
       SELECT 1 FROM ref.standard_role_action s
        WHERE s.action_code = NEW.action_code AND s.role_code IN (v_code, v_base)) THEN
    RETURN NEW;
  END IF;
  RAISE EXCEPTION 'NEVER_ALLOWED_ACTION: % is locked (Decision D); only a standard role the register grants it to may hold it [CR-03]', NEW.action_code
    USING ERRCODE = 'check_violation';
END $$;

CREATE OR REPLACE FUNCTION app.fn_role_definition_never_allowed() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
  v_bad text;
BEGIN
  SELECT ra.action_code INTO v_bad
    FROM app.role_action ra
   WHERE ra.tenant_id = NEW.tenant_id AND ra.role_definition_id = NEW.role_definition_id
     AND app.fn_never_allowed_class(ra.action_code) IS NOT NULL
     AND NOT (NEW.role_origin = 'STANDARD' AND EXISTS (
           SELECT 1 FROM ref.standard_role_action s
            WHERE s.action_code = ra.action_code AND s.role_code IN (NEW.role_code, NEW.base_standard_role)))
   LIMIT 1;
  IF v_bad IS NOT NULL THEN
    RAISE EXCEPTION 'NEVER_ALLOWED_ACTION: role % would hold locked action % [CR-03]', NEW.role_code, v_bad
      USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;

DROP FUNCTION IF EXISTS app.fn_is_standalone_school(uuid);
COMMIT;
