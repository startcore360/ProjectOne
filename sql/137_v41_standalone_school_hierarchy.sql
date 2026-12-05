BEGIN;

-- EDU 360 V4.1 - standalone school hierarchy (decision TPA-16, docs/STANDALONE_SCHOOL_HIERARCHY.md).
-- Applies only to tenants whose app.tenant_local.tenant_type = 'STANDALONE_SCHOOL'. Colleges, universities and
-- university-group schools are not changed: nothing here touches ref.standard_role_action for an existing role.
-- Rollback: 137r_v41_standalone_school_hierarchy_rollback.sql.

-- 1. One place that answers "is this tenant a standalone school?"
CREATE OR REPLACE FUNCTION app.fn_is_standalone_school(p_tenant uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY INVOKER SET search_path = pg_catalog, app AS $$
  SELECT EXISTS (SELECT 1 FROM app.tenant_local t WHERE t.tenant_id = p_tenant AND t.tenant_type = 'STANDALONE_SCHOOL')
$$;

-- 2. Decision D guard: PAYROLL_APPROVE_TOTALS may also be held by the Management and Governing Body Approver
--    posts of a STANDALONE SCHOOL (TPA-16). Everywhere else the guard is exactly as before.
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

-- 3. New optional post: Office / Admin Manager. Same self-service rights as School Office Staff, no approvals.
INSERT INTO ref.standard_role (role_code, role_name, role_level, introduced_in_version, requires_two_step_login, is_staff)
VALUES ('OFFICE_ADMIN_MANAGER', 'Office / Admin Manager', 'SCHOOL', '4.1', false, true)
ON CONFLICT (role_code) DO NOTHING;

INSERT INTO ref.standard_role_action (standard_role_action_id, role_code, action_code, limited_to)
SELECT (SELECT COALESCE(max(standard_role_action_id), 0) FROM ref.standard_role_action) + row_number() OVER (ORDER BY s.action_code),
       'OFFICE_ADMIN_MANAGER', s.action_code, s.limited_to
  FROM ref.standard_role_action s
 WHERE s.role_code = 'SCHOOL_OFFICE_STAFF'
   AND NOT EXISTS (SELECT 1 FROM ref.standard_role_action x
                    WHERE x.role_code = 'OFFICE_ADMIN_MANAGER' AND x.action_code = s.action_code);

INSERT INTO ref.permission_matrix_cell (permission_matrix_cell_id, role_code, feature_area_code, letter, scope_note)
SELECT (SELECT COALESCE(max(permission_matrix_cell_id), 0) FROM ref.permission_matrix_cell) + row_number() OVER (ORDER BY c.feature_area_code),
       'OFFICE_ADMIN_MANAGER', c.feature_area_code, c.letter, c.scope_note
  FROM ref.permission_matrix_cell c
 WHERE c.role_code = 'SCHOOL_OFFICE_STAFF'
   AND NOT EXISTS (SELECT 1 FROM ref.permission_matrix_cell x
                    WHERE x.role_code = 'OFFICE_ADMIN_MANAGER' AND x.feature_area_code = c.feature_area_code);

-- 4. Fallback table for a standalone school: its own roll-down context (decision TPA-16).
--    "APPROVE" = who decides in the missing post's place, "OTHER" = who does its daily work.
--    Subject Teacher, Transport, Hostel and Security staff cannot be a missing role (RD-G4 constraint r2),
--    and the Governing Body Approver is never a stand-in (constraint r3): those two rules are kept.
ALTER TABLE ref.role_rolldown_default DROP CONSTRAINT IF EXISTS ck_role_rolldown_default_context;
ALTER TABLE ref.role_rolldown_default ADD CONSTRAINT ck_role_rolldown_default_context
  CHECK (context IN ('COLLEGE', 'SCHOOL', 'UNIVERSITY_WIDE', 'STANDALONE_SCHOOL'));

INSERT INTO ref.role_rolldown_default
       (role_rolldown_default_id, missing_role_code, context, permission_kind, preference, stand_in_role_code, note)
SELECT (SELECT COALESCE(max(role_rolldown_default_id), 0) FROM ref.role_rolldown_default) + row_number() OVER (ORDER BY v.missing, v.kind),
       v.missing, 'STANDALONE_SCHOOL', v.kind, 1, v.stand_in, 'TPA-16 standalone school fallback'
  FROM (VALUES
    ('MANAGEMENT',            'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('MANAGEMENT',            'OTHER',   'SCHOOL_ADMIN'),
    ('SCHOOL_ADMIN',          'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('SCHOOL_ADMIN',          'OTHER',   'VICE_PRINCIPAL_SCHOOL'),
    ('SCHOOL_PRINCIPAL',      'APPROVE', 'MANAGEMENT'),
    ('SCHOOL_PRINCIPAL',      'OTHER',   'VICE_PRINCIPAL_SCHOOL'),
    ('VICE_PRINCIPAL_SCHOOL', 'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('VICE_PRINCIPAL_SCHOOL', 'OTHER',   'SCHOOL_PRINCIPAL'),
    ('SCHOOL_ACCOUNTANT',     'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('SCHOOL_ACCOUNTANT',     'OTHER',   'SCHOOL_ADMIN'),
    ('CLASS_TEACHER',         'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('CLASS_TEACHER',         'OTHER',   'VICE_PRINCIPAL_SCHOOL'),
    ('SCHOOL_LIBRARIAN',      'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('SCHOOL_LIBRARIAN',      'OTHER',   'SCHOOL_ADMIN'),
    ('SCHOOL_IT_SUPPORT',     'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('SCHOOL_IT_SUPPORT',     'OTHER',   'SCHOOL_ADMIN'),
    ('SCHOOL_OFFICE_STAFF',   'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('SCHOOL_OFFICE_STAFF',   'OTHER',   'SCHOOL_ADMIN'),
    ('OFFICE_ADMIN_MANAGER',  'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('OFFICE_ADMIN_MANAGER',  'OTHER',   'SCHOOL_ADMIN'),
    ('SCHOOL_LAB_ASSISTANT',  'APPROVE', 'SCHOOL_PRINCIPAL'),
    ('SCHOOL_LAB_ASSISTANT',  'OTHER',   'SCHOOL_OFFICE_STAFF')
  ) AS v(missing, kind, stand_in)
 WHERE EXISTS (SELECT 1 FROM ref.standard_role r WHERE r.role_code = v.missing)
   AND EXISTS (SELECT 1 FROM ref.standard_role r WHERE r.role_code = v.stand_in)
   AND NOT EXISTS (SELECT 1 FROM ref.role_rolldown_default d
                    WHERE d.missing_role_code = v.missing AND d.context = 'STANDALONE_SCHOOL'
                      AND d.permission_kind = v.kind AND d.preference = 1);

-- fn_rolldown_resolve picks the standalone context for an institution of a standalone school tenant.
DO $$
DECLARE d text;
BEGIN
  d := pg_get_functiondef('app.fn_rolldown_resolve(uuid,text,text)'::regprocedure);
  IF d NOT LIKE '%STANDALONE_SCHOOL%' THEN
    d := replace(d, 'FOR i IN 1..6 LOOP',
      E'IF v_ctx = ''SCHOOL'' AND app.fn_is_standalone_school(v_tenant) THEN v_ctx := ''STANDALONE_SCHOOL''; END IF;\n  FOR i IN 1..6 LOOP');
    EXECUTE d;
  END IF;
END $$;

-- 5. Extra rights of a standalone school's posts, given per tenant (the same way as migration 132), because
--    Management and the Vice Principal are shared with university tenants and must not change there.
CREATE OR REPLACE FUNCTION app.fn_standalone_school_grants() RETURNS TABLE (role_code text, action_code text)
LANGUAGE sql IMMUTABLE AS $$
  SELECT * FROM (VALUES
    ('MANAGEMENT', 'PAYROLL_APPROVE_TOTALS'), ('MANAGEMENT', 'OWN_SALARY_CHANGE_APPROVE'),
    ('MANAGEMENT', 'PROMOTION_APPROVE'), ('MANAGEMENT', 'ATTENDANCE_CORRECTION_APPROVE'),
    ('MANAGEMENT', 'ATTENDANCE_BULK_UPLOAD_APPROVE'), ('MANAGEMENT', 'GUARDIAN_CHANGE_APPROVE'),
    ('MANAGEMENT', 'CERTIFICATE_APPROVE'), ('MANAGEMENT', 'RESULT_WITHDRAW_APPROVE'),
    ('MANAGEMENT', 'EXAM_SCHEDULE_APPROVE'), ('MANAGEMENT', 'FEE_STRUCTURE_APPROVE'),
    ('MANAGEMENT', 'FEE_EXCEPTION_APPROVE_FIRST'), ('MANAGEMENT', 'FEE_EXCEPTION_APPROVE_PRINCIPAL'),
    ('MANAGEMENT', 'CONCESSION_APPROVE'), ('MANAGEMENT', 'SCHOLARSHIP_LIST_APPROVE'),
    ('MANAGEMENT', 'LATE_FEE_WAIVER_APPROVE'), ('MANAGEMENT', 'RECEIPT_CANCEL_APPROVE'),
    ('MANAGEMENT', 'PERIOD_UNLOCK_APPROVE'), ('MANAGEMENT', 'NOTICE_APPROVE'),
    ('MANAGEMENT', 'COMMUNITY_POST_APPROVE'), ('MANAGEMENT', 'EVENT_APPROVE'),
    ('MANAGEMENT', 'APPROVALS_INBOX'), ('MANAGEMENT', 'NOTICE_PUBLISH_INSTITUTION'),
    ('MANAGEMENT', 'COMMUNITY_POST_DIRECT'),
    ('GOVERNING_BODY_APPROVER', 'PAYROLL_APPROVE_TOTALS'), ('GOVERNING_BODY_APPROVER', 'OWN_SALARY_CHANGE_APPROVE'),
    ('GOVERNING_BODY_APPROVER', 'FEE_STRUCTURE_APPROVE'), ('GOVERNING_BODY_APPROVER', 'CONCESSION_APPROVE'),
    ('GOVERNING_BODY_APPROVER', 'SCHOLARSHIP_LIST_APPROVE'), ('GOVERNING_BODY_APPROVER', 'LATE_FEE_WAIVER_APPROVE'),
    ('GOVERNING_BODY_APPROVER', 'RECEIPT_CANCEL_APPROVE'), ('GOVERNING_BODY_APPROVER', 'PERIOD_UNLOCK_APPROVE'),
    ('GOVERNING_BODY_APPROVER', 'APPROVALS_INBOX'),
    ('VICE_PRINCIPAL_SCHOOL', 'PROMOTION_APPROVE'), ('VICE_PRINCIPAL_SCHOOL', 'ATTENDANCE_BULK_UPLOAD_APPROVE'),
    ('VICE_PRINCIPAL_SCHOOL', 'GUARDIAN_CHANGE_APPROVE'), ('VICE_PRINCIPAL_SCHOOL', 'CERTIFICATE_APPROVE'),
    ('VICE_PRINCIPAL_SCHOOL', 'RESULT_WITHDRAW_APPROVE'), ('VICE_PRINCIPAL_SCHOOL', 'APPROVALS_INBOX'),
    ('SCHOOL_PRINCIPAL', 'RESULT_WITHDRAW_APPROVE'), ('SCHOOL_PRINCIPAL', 'EXAM_SCHEDULE_APPROVE'),
    ('SCHOOL_PRINCIPAL', 'APPROVALS_INBOX')
  ) AS v(role_code, action_code)
$$;

-- What the School Admin of a standalone school no longer does directly (notices and posts need the Principal).
CREATE OR REPLACE FUNCTION app.fn_standalone_school_revokes() RETURNS TABLE (role_code text, action_code text)
LANGUAGE sql IMMUTABLE AS $$
  SELECT * FROM (VALUES
    ('SCHOOL_ADMIN', 'NOTICE_PUBLISH_INSTITUTION'), ('SCHOOL_ADMIN', 'COMMUNITY_POST_DIRECT')
  ) AS v(role_code, action_code)
$$;

CREATE OR REPLACE FUNCTION app.fn_apply_standalone_school_actions(p_tenant uuid, p_role_definition uuid, p_actor uuid)
RETURNS void LANGUAGE plpgsql SECURITY INVOKER SET search_path = pg_catalog, app, ref AS $$
DECLARE v_role text;
BEGIN
  IF NOT app.fn_is_standalone_school(p_tenant) THEN
    RETURN;
  END IF;
  SELECT COALESCE(rd.base_standard_role, rd.role_code) INTO v_role
    FROM app.role_definition rd
   WHERE rd.tenant_id = p_tenant AND rd.role_definition_id = p_role_definition AND rd.role_origin = 'STANDARD';
  IF v_role IS NULL THEN
    RETURN;
  END IF;
  INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
  SELECT p_tenant, gen_random_uuid(), p_role_definition, g.action_code, p_actor, p_actor
    FROM app.fn_standalone_school_grants() g
    JOIN ref.action_catalog c ON c.action_code = g.action_code
   WHERE g.role_code = v_role
     AND NOT EXISTS (SELECT 1 FROM app.role_action x
                      WHERE x.tenant_id = p_tenant AND x.role_definition_id = p_role_definition AND x.action_code = g.action_code);
  DELETE FROM app.role_action ra
   USING app.fn_standalone_school_revokes() r
   WHERE ra.tenant_id = p_tenant AND ra.role_definition_id = p_role_definition
     AND r.role_code = v_role AND ra.action_code = r.action_code;
END $$;

CREATE OR REPLACE FUNCTION app.fn_standalone_school_role_assigned() RETURNS trigger
LANGUAGE plpgsql SECURITY INVOKER SET search_path = pg_catalog, app AS $$
BEGIN
  IF NEW.status = 'ACTIVE' THEN
    PERFORM app.fn_apply_standalone_school_actions(NEW.tenant_id, NEW.role_definition_id, NEW.created_by);
  END IF;
  RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS trg_standalone_school_actions ON app.user_role_assignment;
CREATE TRIGGER trg_standalone_school_actions AFTER INSERT ON app.user_role_assignment
  FOR EACH ROW EXECUTE FUNCTION app.fn_standalone_school_role_assigned();

-- Roles that already exist in standalone school tenants.
SELECT app.fn_apply_standalone_school_actions(rd.tenant_id, rd.role_definition_id, rd.created_by)
  FROM app.role_definition rd
  JOIN app.tenant_local t ON t.tenant_id = rd.tenant_id
 WHERE t.tenant_type = 'STANDALONE_SCHOOL' AND rd.role_origin = 'STANDARD'
   AND COALESCE(rd.base_standard_role, rd.role_code) IN
       ('MANAGEMENT', 'GOVERNING_BODY_APPROVER', 'VICE_PRINCIPAL_SCHOOL', 'SCHOOL_PRINCIPAL', 'SCHOOL_ADMIN');

COMMIT;
