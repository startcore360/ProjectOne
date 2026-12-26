BEGIN;

-- EDU 360 V4.1 - standalone college approval ladder (the college twin of 137, decision TPA-16 extended to colleges).
-- Applies only to tenants whose app.tenant_local.tenant_type = 'STANDALONE_COLLEGE'. University-group colleges,
-- schools and standalone schools are not changed: nothing here touches ref.standard_role_action, and the school
-- functions of 137/138/143/147 (fn_standalone_school_grants and its rename chain) are left alone.
--   1. app.fn_is_standalone_college(uuid).
--   2. Decision D guard: Management / Governing Body Approver (as 137 did for schools) and the HR Manager of a
--      standalone college may also hold PAYROLL_APPROVE_TOTALS.
--   3. A complete STANDALONE_COLLEGE roll-down context (copy of COLLEGE with the standalone ladder changes).
--   4. fn_rolldown_resolve: COLLEGE institution of a standalone college tenant -> STANDALONE_COLLEGE.
--   5. Per-tenant grants on assignment (trigger trg_standalone_college_actions) + backfill.
-- Rollback: 163r_v41_standalone_college_hierarchy_rollback.sql.

-- 1. One place that answers "is this tenant a standalone college?"
CREATE OR REPLACE FUNCTION app.fn_is_standalone_college(p_tenant uuid) RETURNS boolean
LANGUAGE sql STABLE SECURITY INVOKER SET search_path = pg_catalog, app AS $$
  SELECT EXISTS (SELECT 1 FROM app.tenant_local t WHERE t.tenant_id = p_tenant AND t.tenant_type = 'STANDALONE_COLLEGE')
$$;

-- 2. Decision D guard (137 version + standalone college M / GBA / HR Manager). Everywhere else the guard is exactly as before.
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
     AND ((COALESCE(v_base, v_code) IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER')
           AND (app.fn_is_standalone_school(NEW.tenant_id) OR app.fn_is_standalone_college(NEW.tenant_id)))
          OR (COALESCE(v_base, v_code) = 'HR_MANAGER' AND app.fn_is_standalone_college(NEW.tenant_id))) THEN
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
              AND ((COALESCE(NEW.base_standard_role, NEW.role_code) IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER')
                    AND (app.fn_is_standalone_school(NEW.tenant_id) OR app.fn_is_standalone_college(NEW.tenant_id)))
                   OR (COALESCE(NEW.base_standard_role, NEW.role_code) = 'HR_MANAGER' AND app.fn_is_standalone_college(NEW.tenant_id))))
   LIMIT 1;
  IF v_bad IS NOT NULL THEN
    RAISE EXCEPTION 'NEVER_ALLOWED_ACTION: role % would hold locked action % [CR-03]', NEW.role_code, v_bad
      USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;

-- 3. Roll-down context of a standalone college. The resolver reads only the matching context, so the set must be
--    complete: every COLLEGE (missing post, kind) gets a STANDALONE_COLLEGE row. RD-G4 (constraint r2: posts that
--    never roll down) and RD-G5 (constraint r3: the Governing Body Approver is never a stand-in) still apply.
ALTER TABLE ref.role_rolldown_default DROP CONSTRAINT IF EXISTS ck_role_rolldown_default_context;
ALTER TABLE ref.role_rolldown_default ADD CONSTRAINT ck_role_rolldown_default_context
  CHECK (context IN ('COLLEGE', 'SCHOOL', 'UNIVERSITY_WIDE', 'STANDALONE_SCHOOL', 'STANDALONE_COLLEGE'));

-- 3a. The standalone ladder: these posts get exactly these stand-ins ("APPROVE" decides, "OTHER" does daily work).
INSERT INTO ref.role_rolldown_default
       (role_rolldown_default_id, missing_role_code, context, permission_kind, preference, stand_in_role_code, note)
SELECT (SELECT COALESCE(max(role_rolldown_default_id), 0) FROM ref.role_rolldown_default) + row_number() OVER (ORDER BY v.missing, v.kind),
       v.missing, 'STANDALONE_COLLEGE', v.kind, 1, v.stand_in, 'Standalone college ladder (163)'
  FROM (VALUES
    ('MANAGEMENT',             'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('MANAGEMENT',             'OTHER',   'COLLEGE_ADMIN'),
    ('COLLEGE_ADMIN',          'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('COLLEGE_ADMIN',          'OTHER',   'VICE_PRINCIPAL_COLLEGE'),
    ('PRINCIPAL_COLLEGE',      'APPROVE', 'MANAGEMENT'),
    ('PRINCIPAL_COLLEGE',      'OTHER',   'VICE_PRINCIPAL_COLLEGE'),
    ('VICE_PRINCIPAL_COLLEGE', 'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('VICE_PRINCIPAL_COLLEGE', 'OTHER',   'PRINCIPAL_COLLEGE'),
    ('HEAD_OF_DEPARTMENT',     'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('HEAD_OF_DEPARTMENT',     'OTHER',   'VICE_PRINCIPAL_COLLEGE'),
    ('HR_MANAGER',             'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('HR_MANAGER',             'OTHER',   'COLLEGE_ADMIN'),
    ('PAYROLL_OFFICER',        'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('PAYROLL_OFFICER',        'OTHER',   'COLLEGE_ADMIN'),
    ('COLLEGE_ACCOUNTANT',     'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('COLLEGE_ACCOUNTANT',     'OTHER',   'COLLEGE_ADMIN'),
    ('OFFICE_STAFF',           'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('OFFICE_STAFF',           'OTHER',   'COLLEGE_ADMIN'),
    ('EXAMINATION_CLERK',      'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('EXAMINATION_CLERK',      'OTHER',   'COLLEGE_ADMIN'),
    ('RECORDS_OFFICER',        'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('RECORDS_OFFICER',        'OTHER',   'COLLEGE_ADMIN'),
    ('LIBRARIAN',              'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('LIBRARIAN',              'OTHER',   'COLLEGE_ADMIN'),
    ('IT_ADMINISTRATOR',       'APPROVE', 'PRINCIPAL_COLLEGE'),
    ('IT_ADMINISTRATOR',       'OTHER',   'COLLEGE_ADMIN')
  ) AS v(missing, kind, stand_in)
 WHERE EXISTS (SELECT 1 FROM ref.standard_role r WHERE r.role_code = v.missing)
   AND EXISTS (SELECT 1 FROM ref.standard_role r WHERE r.role_code = v.stand_in)
   AND NOT EXISTS (SELECT 1 FROM ref.role_rolldown_default d
                    WHERE d.missing_role_code = v.missing AND d.context = 'STANDALONE_COLLEGE' AND d.permission_kind = v.kind);

-- 3b. Every other COLLEGE row is copied as it is (same preference order and note), so no post loses its fallback.
INSERT INTO ref.role_rolldown_default
       (role_rolldown_default_id, missing_role_code, context, permission_kind, preference, stand_in_role_code, note)
SELECT (SELECT COALESCE(max(role_rolldown_default_id), 0) FROM ref.role_rolldown_default)
         + row_number() OVER (ORDER BY c.missing_role_code, c.permission_kind, c.preference),
       c.missing_role_code, 'STANDALONE_COLLEGE', c.permission_kind, c.preference, c.stand_in_role_code, c.note
  FROM ref.role_rolldown_default c
 WHERE c.context = 'COLLEGE'
   AND NOT EXISTS (SELECT 1 FROM ref.role_rolldown_default d
                    WHERE d.missing_role_code = c.missing_role_code AND d.context = 'STANDALONE_COLLEGE'
                      AND d.permission_kind = c.permission_kind);

-- 4. fn_rolldown_resolve picks STANDALONE_COLLEGE for a college of a standalone college tenant. Idempotent string
--    patch, like 137. If 56 was re-applied after 137 (dev-up re-runs files below 76), the 137 school line is gone:
--    put it back too, in exactly the form 137 writes, so 137r can still remove it. The college line goes in front
--    of the school line so the two patches can be removed independently.
DO $$
DECLARE
  d text;
  d0 text;
  v_loop constant text := 'FOR i IN 1..6 LOOP';
  v_school constant text := E'IF v_ctx = ''SCHOOL'' AND app.fn_is_standalone_school(v_tenant) THEN v_ctx := ''STANDALONE_SCHOOL''; END IF;\n  ';
  v_college constant text := E'IF v_ctx = ''COLLEGE'' AND app.fn_is_standalone_college(v_tenant) THEN v_ctx := ''STANDALONE_COLLEGE''; END IF;\n  ';
BEGIN
  d := pg_get_functiondef('app.fn_rolldown_resolve(uuid,text,text)'::regprocedure);
  d0 := d;
  IF position(v_loop IN d) = 0 THEN
    RAISE EXCEPTION '163: fn_rolldown_resolve has no "%" line to patch', v_loop;
  END IF;
  IF d NOT LIKE '%STANDALONE_SCHOOL%' AND to_regprocedure('app.fn_is_standalone_school(uuid)') IS NOT NULL THEN
    d := replace(d, v_loop, v_school || v_loop);
  END IF;
  IF d NOT LIKE '%STANDALONE_COLLEGE%' THEN
    IF position(v_school IN d) > 0 THEN
      d := replace(d, v_school, v_college || v_school);
    ELSE
      d := replace(d, v_loop, v_college || v_loop);
    END IF;
  END IF;
  IF d <> d0 THEN
    EXECUTE d;
  END IF;
END $$;

-- 5. Extra rights of a standalone college's posts, per tenant (same mechanism as 132/137), because Management, the
--    Governing Body Approver and the Principal (College) are shared with university-group tenants.
--    Management, the Governing Body Approver and the Principal (College) hold the money final steps and the
--    records approvals, so whoever stands in at the top of the ladder can decide. Salary changes are authorised in
--    the API with PAYROLL_APPROVE_TOTALS (ApprovalInboxService); OWN_SALARY_CHANGE_APPROVE is the register's own
--    action. The HR Manager gets PAYROLL_APPROVE_TOTALS for the payroll steps the inbox routes to it, and the Vice
--    Principal (College) exam timetable approval. Only what the standard register does not already give the role
--    is inserted.
CREATE OR REPLACE FUNCTION app.fn_standalone_college_grants() RETURNS TABLE (role_code text, action_code text)
LANGUAGE sql IMMUTABLE AS $$
  SELECT r.role_code, a.action_code
    FROM (VALUES ('MANAGEMENT'), ('GOVERNING_BODY_APPROVER'), ('PRINCIPAL_COLLEGE')) AS r(role_code)
   CROSS JOIN (VALUES
    -- money final steps
    ('PAYROLL_APPROVE_TOTALS'), ('OWN_SALARY_CHANGE_APPROVE'), ('FEE_STRUCTURE_APPROVE'), ('CONCESSION_APPROVE'),
    ('SCHOLARSHIP_LIST_APPROVE'), ('LATE_FEE_WAIVER_APPROVE'), ('RECEIPT_CANCEL_APPROVE'), ('PERIOD_UNLOCK_APPROVE'),
    -- records items (CERTIFICATE_APPROVE also decides record corrections: CERTIFICATE_REQUEST / RECORD_CORRECTION)
    ('EXAM_SCHEDULE_APPROVE'), ('PROMOTION_APPROVE'), ('GUARDIAN_CHANGE_APPROVE'), ('ATTENDANCE_BULK_UPLOAD_APPROVE'),
    ('CERTIFICATE_APPROVE'), ('APPROVALS_INBOX')
   ) AS a(action_code)
   -- PAYROLL_APPROVE_TOTALS is Decision D locked: the Principal (College) holds it from the register only.
   WHERE NOT (r.role_code = 'PRINCIPAL_COLLEGE' AND a.action_code = 'PAYROLL_APPROVE_TOTALS')
  UNION
  SELECT * FROM (VALUES
    ('MANAGEMENT', 'FEE_EXCEPTION_APPROVE_FIRST'),
    ('PRINCIPAL_COLLEGE', 'COMMUNITY_POST_APPROVE'), ('PRINCIPAL_COLLEGE', 'EVENT_APPROVE'),
    -- payroll run, payroll unlock, salary change and bank change steps are authorised with PAYROLL_APPROVE_TOTALS
    ('HR_MANAGER', 'PAYROLL_APPROVE_TOTALS'),
    ('VICE_PRINCIPAL_COLLEGE', 'EXAM_SCHEDULE_APPROVE')
  ) AS v(role_code, action_code)
$$;

CREATE OR REPLACE FUNCTION app.fn_apply_standalone_college_actions(p_tenant uuid, p_role_definition uuid, p_actor uuid)
RETURNS void LANGUAGE plpgsql SECURITY INVOKER SET search_path = pg_catalog, app, ref AS $$
DECLARE v_code text; v_base text;
BEGIN
  IF NOT app.fn_is_standalone_college(p_tenant) THEN
    RETURN;
  END IF;
  SELECT rd.role_code, rd.base_standard_role INTO v_code, v_base
    FROM app.role_definition rd
   WHERE rd.tenant_id = p_tenant AND rd.role_definition_id = p_role_definition AND rd.role_origin = 'STANDARD';
  IF v_code IS NULL THEN
    RETURN;
  END IF;
  INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
  SELECT p_tenant, gen_random_uuid(), p_role_definition, g.action_code, p_actor, p_actor
    FROM app.fn_standalone_college_grants() g
    JOIN ref.action_catalog c ON c.action_code = g.action_code
   WHERE g.role_code = COALESCE(v_base, v_code)
     AND NOT EXISTS (SELECT 1 FROM ref.standard_role_action s
                      WHERE s.action_code = g.action_code AND s.role_code IN (v_code, v_base))
     AND NOT EXISTS (SELECT 1 FROM app.role_action x
                      WHERE x.tenant_id = p_tenant AND x.role_definition_id = p_role_definition AND x.action_code = g.action_code);
END $$;

CREATE OR REPLACE FUNCTION app.fn_standalone_college_role_assigned() RETURNS trigger
LANGUAGE plpgsql SECURITY INVOKER SET search_path = pg_catalog, app AS $$
BEGIN
  IF NEW.status = 'ACTIVE' THEN
    PERFORM app.fn_apply_standalone_college_actions(NEW.tenant_id, NEW.role_definition_id, NEW.created_by);
  END IF;
  RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS trg_standalone_college_actions ON app.user_role_assignment;
CREATE TRIGGER trg_standalone_college_actions AFTER INSERT ON app.user_role_assignment
  FOR EACH ROW EXECUTE FUNCTION app.fn_standalone_college_role_assigned();

-- Roles that already exist in standalone college tenants.
SELECT app.fn_apply_standalone_college_actions(rd.tenant_id, rd.role_definition_id, rd.created_by)
  FROM app.role_definition rd
  JOIN app.tenant_local t ON t.tenant_id = rd.tenant_id
 WHERE t.tenant_type = 'STANDALONE_COLLEGE' AND rd.role_origin = 'STANDARD'
   AND COALESCE(rd.base_standard_role, rd.role_code) IN (SELECT g.role_code FROM app.fn_standalone_college_grants() g);

COMMIT;
