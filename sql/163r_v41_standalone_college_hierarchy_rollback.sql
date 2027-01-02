BEGIN;
-- Rollback of 163_v41_standalone_college_hierarchy.sql.
-- The grants 163 added are removed from standalone college tenants: only (role, action) pairs from
-- fn_standalone_college_grants that the standard register does NOT give the role, because 163 inserted only
-- those. They must go before the Decision D guard is restored: a Management / Governing Body Approver role still
-- holding PAYROLL_APPROVE_TOTALS would make the restored role-definition guard refuse later updates of that role.
-- If a tenant had given one of these actions by hand, it is removed as well; re-grant it by hand if needed.

DROP TRIGGER IF EXISTS trg_standalone_college_actions ON app.user_role_assignment;

DO $$
BEGIN
  IF to_regprocedure('app.fn_standalone_college_grants()') IS NOT NULL THEN
    DELETE FROM app.role_action ra
     USING app.role_definition rd, app.tenant_local t, app.fn_standalone_college_grants() g
     WHERE rd.tenant_id = ra.tenant_id AND rd.role_definition_id = ra.role_definition_id
       AND t.tenant_id = ra.tenant_id AND t.tenant_type = 'STANDALONE_COLLEGE'
       AND rd.role_origin = 'STANDARD'
       AND g.role_code = COALESCE(rd.base_standard_role, rd.role_code) AND g.action_code = ra.action_code
       AND NOT EXISTS (SELECT 1 FROM ref.standard_role_action s
                        WHERE s.action_code = ra.action_code AND s.role_code IN (rd.role_code, rd.base_standard_role));
  END IF;
END $$;

DROP FUNCTION IF EXISTS app.fn_standalone_college_role_assigned();
DROP FUNCTION IF EXISTS app.fn_apply_standalone_college_actions(uuid, uuid, uuid);
DROP FUNCTION IF EXISTS app.fn_standalone_college_grants();

-- fn_rolldown_resolve: remove only the college line; the 137 school line stays (137r owns it).
DO $$
DECLARE
  d text;
  v_college constant text := E'IF v_ctx = ''COLLEGE'' AND app.fn_is_standalone_college(v_tenant) THEN v_ctx := ''STANDALONE_COLLEGE''; END IF;\n  ';
BEGIN
  d := pg_get_functiondef('app.fn_rolldown_resolve(uuid,text,text)'::regprocedure);
  IF position(v_college IN d) > 0 THEN
    EXECUTE replace(d, v_college, '');
  END IF;
END $$;

DELETE FROM ref.role_rolldown_default WHERE context = 'STANDALONE_COLLEGE';
ALTER TABLE ref.role_rolldown_default DROP CONSTRAINT IF EXISTS ck_role_rolldown_default_context;
ALTER TABLE ref.role_rolldown_default ADD CONSTRAINT ck_role_rolldown_default_context
  CHECK (context IN ('COLLEGE', 'SCHOOL', 'UNIVERSITY_WIDE', 'STANDALONE_SCHOOL'));

-- Decision D guard back to the 137 version (standalone schools only).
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
  IF NEW.action_code = 'PAYROLL_APPROVE_TOTALS' AND v_origin = 'STANDARD'
     AND COALESCE(v_base, v_code) IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER')
     AND app.fn_is_standalone_school(NEW.tenant_id) THEN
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
     AND NOT (ra.action_code = 'PAYROLL_APPROVE_TOTALS' AND NEW.role_origin = 'STANDARD'
              AND COALESCE(NEW.base_standard_role, NEW.role_code) IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER')
              AND app.fn_is_standalone_school(NEW.tenant_id))
   LIMIT 1;
  IF v_bad IS NOT NULL THEN
    RAISE EXCEPTION 'NEVER_ALLOWED_ACTION: role % would hold locked action % [CR-03]', NEW.role_code, v_bad
      USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;

DROP FUNCTION IF EXISTS app.fn_is_standalone_college(uuid);
COMMIT;
