\set ON_ERROR_STOP 1
SET client_min_messages = warning;
-- Tests for 163_v41_standalone_college_hierarchy.sql. Self-contained fixtures; everything is rolled back at the end,
-- so the file can run more than once (it runs again after the 163r -> 163 round trip).
BEGIN;

-- Tenants: C = standalone college, U = university group, S = standalone school.
INSERT INTO app.tenant_local (tenant_id, tenant_type, time_zone) VALUES
  ('00000000-0000-0000-0000-0000000d6301', 'STANDALONE_COLLEGE', 'Asia/Kolkata'),
  ('00000000-0000-0000-0000-0000000d6302', 'UNIVERSITY_GROUP', 'Asia/Kolkata'),
  ('00000000-0000-0000-0000-0000000d6303', 'STANDALONE_SCHOOL', 'Asia/Kolkata')
ON CONFLICT (tenant_id) DO NOTHING;

INSERT INTO ref.standard_role (role_code, role_name, role_level, introduced_in_version) VALUES
  ('MANAGEMENT', 'Management', 'TENANT', '4.1'),
  ('GOVERNING_BODY_APPROVER', 'Governing Body Approver', 'TENANT', '4.1'),
  ('PRINCIPAL_COLLEGE', 'Principal (College)', 'COLLEGE', '4.1'),
  ('VICE_PRINCIPAL_COLLEGE', 'Vice Principal (College)', 'COLLEGE', '4.1'),
  ('SCHOOL_PRINCIPAL', 'School Principal', 'SCHOOL', '4.1'),
  ('HR_MANAGER', 'HR Manager', 'COLLEGE', '4.1')
ON CONFLICT (role_code) DO NOTHING;

INSERT INTO ref.action_catalog (action_code, action_no, module_name, phase, description, is_approval_action) VALUES
  ('PAYROLL_APPROVE_TOTALS', 963, 'HR and payroll', 1, 'Approve payroll totals', true),
  ('RECEIPT_CANCEL_APPROVE', 964, 'Fees', 1, 'Approve a receipt cancellation', true),
  ('EXAM_SCHEDULE_APPROVE',  965, 'Examinations', 1, 'Approve the exam timetable', true),
  ('PROMOTION_APPROVE',      966, 'Academic', 1, 'Approve promotion', true),
  ('CERTIFICATE_APPROVE',    967, 'Certificates', 1, 'Approve a certificate or record correction', true)
ON CONFLICT DO NOTHING;

INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, created_by, updated_by) VALUES
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6321', 'COLLEGE', 'D63C1', 'D63 Standalone College One', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6322', 'COLLEGE', 'D63C2', 'D63 Standalone College Two', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6302', '00000000-0000-0000-0000-0000000d6323', 'COLLEGE', 'D63U1', 'D63 University College', '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312'),
  ('00000000-0000-0000-0000-0000000d6303', '00000000-0000-0000-0000-0000000d6324', 'SCHOOL', 'D63S1', 'D63 Standalone School', '00000000-0000-0000-0000-0000000d6313', '00000000-0000-0000-0000-0000000d6313');

INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, email, status, created_by, updated_by) VALUES
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6311', 'STAFF', 'D63 College Management', 'd63.cm@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6314', 'STAFF', 'D63 College GBA', 'd63.cg@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6315', 'STAFF', 'D63 College Principal', 'd63.cp@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6317', 'STAFF', 'D63 College HR Manager', 'd63.ch@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6318', 'STAFF', 'D63 College VP', 'd63.cv@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6302', '00000000-0000-0000-0000-0000000d6312', 'STAFF', 'D63 University Management', 'd63.um@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312'),
  ('00000000-0000-0000-0000-0000000d6302', '00000000-0000-0000-0000-0000000d6316', 'STAFF', 'D63 University VP', 'd63.uv@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312'),
  ('00000000-0000-0000-0000-0000000d6303', '00000000-0000-0000-0000-0000000d6313', 'STAFF', 'D63 School Management', 'd63.sm@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d6313', '00000000-0000-0000-0000-0000000d6313');

INSERT INTO app.role_definition (tenant_id, role_definition_id, role_code, role_name, role_origin, role_level, base_standard_role, custom_scope, status, is_sensitive_role, created_by, updated_by) VALUES
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6331', 'MANAGEMENT', 'Management', 'STANDARD', 'TENANT', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6332', 'GOVERNING_BODY_APPROVER', 'Governing Body Approver', 'STANDARD', 'TENANT', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6333', 'PRINCIPAL_COLLEGE', 'Principal (College)', 'STANDARD', 'COLLEGE', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6337', 'HR_MANAGER', 'HR Manager', 'STANDARD', 'COLLEGE', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6338', 'VICE_PRINCIPAL_COLLEGE', 'Vice Principal (College)', 'STANDARD', 'COLLEGE', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6302', '00000000-0000-0000-0000-0000000d6339', 'HR_MANAGER', 'HR Manager', 'STANDARD', 'COLLEGE', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312'),
  ('00000000-0000-0000-0000-0000000d6302', '00000000-0000-0000-0000-0000000d6334', 'MANAGEMENT', 'Management', 'STANDARD', 'TENANT', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312'),
  ('00000000-0000-0000-0000-0000000d6302', '00000000-0000-0000-0000-0000000d6335', 'VICE_PRINCIPAL_COLLEGE', 'Vice Principal (College)', 'STANDARD', 'COLLEGE', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312'),
  ('00000000-0000-0000-0000-0000000d6303', '00000000-0000-0000-0000-0000000d6336', 'MANAGEMENT', 'Management', 'STANDARD', 'TENANT', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d6313', '00000000-0000-0000-0000-0000000d6313');

-- Assign the posts: the 163 trigger gives the standalone college its extra rights. The college Principal holds only
-- College One, so College Two has no Principal (used by the roll-down checks below).
INSERT INTO app.user_role_assignment (tenant_id, user_role_assignment_id, user_account_id, role_definition_id, scope_type, institution_id, status, created_by, updated_by) VALUES
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6351', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6331', 'TENANT', NULL, 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6352', '00000000-0000-0000-0000-0000000d6314', '00000000-0000-0000-0000-0000000d6332', 'TENANT', NULL, 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6353', '00000000-0000-0000-0000-0000000d6315', '00000000-0000-0000-0000-0000000d6333', 'INSTITUTION', '00000000-0000-0000-0000-0000000d6321', 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6357', '00000000-0000-0000-0000-0000000d6317', '00000000-0000-0000-0000-0000000d6337', 'TENANT', NULL, 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6301', '00000000-0000-0000-0000-0000000d6358', '00000000-0000-0000-0000-0000000d6318', '00000000-0000-0000-0000-0000000d6338', 'INSTITUTION', '00000000-0000-0000-0000-0000000d6321', 'ACTIVE', '00000000-0000-0000-0000-0000000d6311', '00000000-0000-0000-0000-0000000d6311'),
  ('00000000-0000-0000-0000-0000000d6302', '00000000-0000-0000-0000-0000000d6354', '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6334', 'TENANT', NULL, 'ACTIVE', '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312'),
  ('00000000-0000-0000-0000-0000000d6302', '00000000-0000-0000-0000-0000000d6355', '00000000-0000-0000-0000-0000000d6316', '00000000-0000-0000-0000-0000000d6335', 'TENANT', NULL, 'ACTIVE', '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312'),
  ('00000000-0000-0000-0000-0000000d6303', '00000000-0000-0000-0000-0000000d6356', '00000000-0000-0000-0000-0000000d6313', '00000000-0000-0000-0000-0000000d6336', 'TENANT', NULL, 'ACTIVE', '00000000-0000-0000-0000-0000000d6313', '00000000-0000-0000-0000-0000000d6313');

DO $$
DECLARE
  n int;
  n2 int;
  r text;
  c_m  constant uuid := '00000000-0000-0000-0000-0000000d6331';
  c_g  constant uuid := '00000000-0000-0000-0000-0000000d6332';
  c_p  constant uuid := '00000000-0000-0000-0000-0000000d6333';
  c_h  constant uuid := '00000000-0000-0000-0000-0000000d6337';
  c_v  constant uuid := '00000000-0000-0000-0000-0000000d6338';
  t_c  constant uuid := '00000000-0000-0000-0000-0000000d6301';
  t_u  constant uuid := '00000000-0000-0000-0000-0000000d6302';
  t_s  constant uuid := '00000000-0000-0000-0000-0000000d6303';
BEGIN
  -- 1. Detection.
  IF NOT app.fn_is_standalone_college(t_c) THEN RAISE EXCEPTION '163-01: standalone college not recognised'; END IF;
  IF app.fn_is_standalone_college(t_u) THEN RAISE EXCEPTION '163-02: university tenant wrongly recognised'; END IF;
  IF app.fn_is_standalone_college(t_s) THEN RAISE EXCEPTION '163-03: standalone school wrongly recognised as a college'; END IF;
  IF app.fn_is_standalone_college(NULL) OR app.fn_is_standalone_college(gen_random_uuid()) THEN
    RAISE EXCEPTION '163-04: unknown tenant must not be a standalone college';
  END IF;

  -- 2. Grants on assignment: Management and the Governing Body Approver take the money final steps
  --    (Decision D relaxed for this tenant kind only); the Principal gets exam timetable approval.
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_c AND role_definition_id = c_m
     AND action_code IN ('PAYROLL_APPROVE_TOTALS', 'RECEIPT_CANCEL_APPROVE');
  IF n <> 2 THEN RAISE EXCEPTION '163-05: standalone college Management should hold payroll + receipt-cancel approval (got %)', n; END IF;
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_c AND role_definition_id = c_g AND action_code = 'PAYROLL_APPROVE_TOTALS';
  IF n <> 1 THEN RAISE EXCEPTION '163-06: standalone college Governing Body Approver should hold PAYROLL_APPROVE_TOTALS (got %)', n; END IF;
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_c AND role_definition_id = c_p AND action_code = 'EXAM_SCHEDULE_APPROVE';
  IF n <> 1 THEN RAISE EXCEPTION '163-07: standalone college Principal should hold EXAM_SCHEDULE_APPROVE (got %)', n; END IF;

  -- 2b. Coordinator grant list: Management and the GBA also take the records approvals; the HR Manager approves
  --     payroll totals (Decision D relaxed for standalone colleges); the Vice Principal holds exam timetable approval
  --     (from the register or from 163).
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_c AND role_definition_id IN (c_m, c_g)
     AND action_code IN ('PROMOTION_APPROVE', 'CERTIFICATE_APPROVE', 'EXAM_SCHEDULE_APPROVE');
  IF n <> 6 THEN RAISE EXCEPTION '163-07b: Management + GBA should hold promotion, certificate and exam timetable approval (got % of 6)', n; END IF;
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_c AND role_definition_id = c_h AND action_code = 'PAYROLL_APPROVE_TOTALS';
  IF n <> 1 THEN RAISE EXCEPTION '163-07c: standalone college HR Manager should hold PAYROLL_APPROVE_TOTALS (got %)', n; END IF;
  IF NOT EXISTS (SELECT 1 FROM app.role_action WHERE tenant_id = t_c AND role_definition_id = c_v AND action_code = 'EXAM_SCHEDULE_APPROVE')
     AND NOT EXISTS (SELECT 1 FROM ref.standard_role_action WHERE role_code = 'VICE_PRINCIPAL_COLLEGE' AND action_code = 'EXAM_SCHEDULE_APPROVE') THEN
    RAISE EXCEPTION '163-07d: standalone college Vice Principal must be able to approve the exam timetable';
  END IF;
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_c AND role_definition_id = c_p
     AND action_code IN ('PROMOTION_APPROVE', 'CERTIFICATE_APPROVE');
  SELECT count(*) INTO n2 FROM ref.standard_role_action WHERE role_code = 'PRINCIPAL_COLLEGE'
     AND action_code IN ('PROMOTION_APPROVE', 'CERTIFICATE_APPROVE');
  IF n + n2 <> 2 THEN RAISE EXCEPTION '163-07e: Principal must hold promotion and certificate approval once (grant % + register %)', n, n2; END IF;

  -- 3. Only what the register does not already give is inserted, and nothing outside the 163 list.
  SELECT count(*) INTO n FROM app.role_action ra
   WHERE ra.tenant_id = t_c AND ra.role_definition_id IN (c_m, c_g, c_p, c_h, c_v)
     AND EXISTS (SELECT 1 FROM app.role_definition rd JOIN ref.standard_role_action s ON s.role_code = rd.role_code
                  WHERE rd.tenant_id = ra.tenant_id AND rd.role_definition_id = ra.role_definition_id AND s.action_code = ra.action_code);
  IF n <> 0 THEN RAISE EXCEPTION '163-08: % grant(s) duplicate the standard register', n; END IF;
  SELECT count(*) INTO n FROM app.role_action ra JOIN app.role_definition rd
      ON rd.tenant_id = ra.tenant_id AND rd.role_definition_id = ra.role_definition_id
   WHERE ra.tenant_id = t_c AND ra.role_definition_id IN (c_m, c_g, c_p, c_h, c_v)
     AND NOT EXISTS (SELECT 1 FROM app.fn_standalone_college_grants() g WHERE g.role_code = rd.role_code AND g.action_code = ra.action_code);
  IF n <> 0 THEN RAISE EXCEPTION '163-09: % role_action row(s) outside the 163 grant list', n; END IF;

  -- 4. Applying again changes nothing (idempotent backfill).
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_c;
  PERFORM app.fn_apply_standalone_college_actions(t_c, c_m, '00000000-0000-0000-0000-0000000d6311');
  PERFORM app.fn_apply_standalone_college_actions(t_c, c_p, '00000000-0000-0000-0000-0000000d6311');
  SELECT count(*) INTO n2 FROM app.role_action WHERE tenant_id = t_c;
  IF n <> n2 THEN RAISE EXCEPTION '163-10: second apply added % row(s)', n2 - n; END IF;

  -- 5. University group and standalone school get nothing from the college grants.
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_u
     AND role_definition_id IN ('00000000-0000-0000-0000-0000000d6334', '00000000-0000-0000-0000-0000000d6335', '00000000-0000-0000-0000-0000000d6339');
  IF n <> 0 THEN RAISE EXCEPTION '163-11: university tenant roles must get no extra rights (got %)', n; END IF;
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_s AND role_definition_id = '00000000-0000-0000-0000-0000000d6336';
  PERFORM app.fn_apply_standalone_college_actions(t_s, '00000000-0000-0000-0000-0000000d6336', '00000000-0000-0000-0000-0000000d6313');
  SELECT count(*) INTO n2 FROM app.role_action WHERE tenant_id = t_s AND role_definition_id = '00000000-0000-0000-0000-0000000d6336';
  IF n <> n2 THEN RAISE EXCEPTION '163-12: college grants must not apply to a standalone school'; END IF;

  -- 6. The guard still refuses the locked action in a university tenant.
  IF EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_never_allowed' AND tgrelid = 'app.role_action'::regclass) THEN
  BEGIN
    INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
    VALUES (t_u, gen_random_uuid(), '00000000-0000-0000-0000-0000000d6334', 'PAYROLL_APPROVE_TOTALS',
            '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312');
    RAISE EXCEPTION '163-13: university Management must NOT be allowed PAYROLL_APPROVE_TOTALS';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
    VALUES (t_u, gen_random_uuid(), '00000000-0000-0000-0000-0000000d6339', 'PAYROLL_APPROVE_TOTALS',
            '00000000-0000-0000-0000-0000000d6312', '00000000-0000-0000-0000-0000000d6312');
    RAISE EXCEPTION '163-13b: university HR Manager must NOT be allowed PAYROLL_APPROVE_TOTALS';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  END IF;

  -- 7. Context rows: complete (every COLLEGE missing post and kind has a STANDALONE_COLLEGE row) ...
  SELECT count(*) INTO n FROM (SELECT DISTINCT missing_role_code, permission_kind FROM ref.role_rolldown_default WHERE context = 'COLLEGE') c
   WHERE NOT EXISTS (SELECT 1 FROM ref.role_rolldown_default d WHERE d.context = 'STANDALONE_COLLEGE'
                      AND d.missing_role_code = c.missing_role_code AND d.permission_kind = c.permission_kind);
  IF n <> 0 THEN RAISE EXCEPTION '163-14: % COLLEGE (post, kind) pair(s) have no STANDALONE_COLLEGE row', n; END IF;
  -- ... the ladder is exactly as decided (one row per post and kind) ...
  SELECT string_agg(missing_role_code || '/' || permission_kind || '=' || stand_in_role_code, ',' ORDER BY missing_role_code, permission_kind) INTO r
    FROM ref.role_rolldown_default
   WHERE context = 'STANDALONE_COLLEGE' AND missing_role_code IN ('MANAGEMENT', 'PRINCIPAL_COLLEGE', 'VICE_PRINCIPAL_COLLEGE');
  IF r IS DISTINCT FROM 'MANAGEMENT/APPROVE=PRINCIPAL_COLLEGE,MANAGEMENT/OTHER=COLLEGE_ADMIN,PRINCIPAL_COLLEGE/APPROVE=MANAGEMENT,PRINCIPAL_COLLEGE/OTHER=VICE_PRINCIPAL_COLLEGE,VICE_PRINCIPAL_COLLEGE/APPROVE=PRINCIPAL_COLLEGE,VICE_PRINCIPAL_COLLEGE/OTHER=PRINCIPAL_COLLEGE'
     AND EXISTS (SELECT 1 FROM ref.standard_role WHERE role_code = 'COLLEGE_ADMIN') THEN
    RAISE EXCEPTION '163-15: standalone college ladder is wrong: %', r;
  END IF;
  -- ... RD-G4 / RD-G5 hold ...
  IF EXISTS (SELECT 1 FROM ref.role_rolldown_default WHERE context = 'STANDALONE_COLLEGE'
              AND (missing_role_code IN ('APPLICANT','BILLING_MANAGER','DATA_PROTECTION_OFFICER','DRIVER','GOVERNING_BODY_APPROVER','HOSTEL_STAFF','HOUSEKEEPING_SUPERVISOR','PARENT_COLLEGE','PARENT_SCHOOL','PLATFORM_ADMIN','PRODUCT_OWNER','RELEASE_MANAGER','SECURITY_STAFF','SECURITY_SUPERVISOR','STUDENT_COLLEGE','STUDENT_SCHOOL','SUBJECT_TEACHER','SUPPORT_MANAGER','TRANSPORT_STAFF')
                   OR stand_in_role_code IN ('APPLICANT','BILLING_MANAGER','DATA_PROTECTION_OFFICER','GOVERNING_BODY_APPROVER','PARENT_COLLEGE','PARENT_SCHOOL','PLATFORM_ADMIN','PRODUCT_OWNER','RELEASE_MANAGER','STUDENT_COLLEGE','STUDENT_SCHOOL','SUPPORT_MANAGER'))) THEN
    RAISE EXCEPTION '163-16: fixed posts / Governing Body Approver must stay out of the standalone college table [RD-G4, RD-G5]';
  END IF;
  -- ... and the existing contexts are untouched.
  IF EXISTS (SELECT 1 FROM ref.role_rolldown_default WHERE context <> 'STANDALONE_COLLEGE' AND note = 'Standalone college ladder (163)') THEN
    RAISE EXCEPTION '163-17: rows of other contexts must not be changed';
  END IF;

  -- 8. The resolver: standalone college -> STANDALONE_COLLEGE rows, university college -> COLLEGE rows.
  IF pg_get_functiondef('app.fn_rolldown_resolve(uuid,text,text)'::regprocedure) NOT LIKE '%STANDALONE_COLLEGE%'
     OR pg_get_functiondef('app.fn_rolldown_resolve(uuid,text,text)'::regprocedure) NOT LIKE '%STANDALONE_SCHOOL%' THEN
    RAISE EXCEPTION '163-18: fn_rolldown_resolve must know both standalone contexts';
  END IF;
  PERFORM set_config('app.tenant_id', t_c::text, true);
  SELECT effective_role || '|' || resolved_via INTO r
    FROM app.fn_rolldown_resolve('00000000-0000-0000-0000-0000000d6322', 'PRINCIPAL_COLLEGE', 'PAYROLL_APPROVE_TOTALS');
  IF r IS DISTINCT FROM 'MANAGEMENT|ROLLDOWN' THEN
    RAISE EXCEPTION '163-19: standalone college without a Principal: decisions must go to Management (got %)', r;
  END IF;
  SELECT effective_role || '|' || resolved_via INTO r
    FROM app.fn_rolldown_resolve('00000000-0000-0000-0000-0000000d6321', 'PRINCIPAL_COLLEGE', 'PAYROLL_APPROVE_TOTALS');
  IF r IS DISTINCT FROM 'PRINCIPAL_COLLEGE|HOLDER' THEN
    RAISE EXCEPTION '163-20: a held post resolves to itself (got %)', r;
  END IF;
  SELECT effective_role INTO r
    FROM app.fn_rolldown_resolve('00000000-0000-0000-0000-0000000d6322', 'MANAGEMENT', 'PAYROLL_APPROVE_TOTALS');
  IF r = 'GOVERNING_BODY_APPROVER' THEN RAISE EXCEPTION '163-21: the Governing Body Approver never stands in [RD-G5]'; END IF;

  PERFORM set_config('app.tenant_id', t_u::text, true);
  IF EXISTS (SELECT 1 FROM ref.role_rolldown_default WHERE context = 'COLLEGE' AND missing_role_code = 'PRINCIPAL_COLLEGE'
              AND permission_kind = 'APPROVE' AND stand_in_role_code = 'VICE_PRINCIPAL_COLLEGE') THEN
    SELECT effective_role || '|' || resolved_via INTO r
      FROM app.fn_rolldown_resolve('00000000-0000-0000-0000-0000000d6323', 'PRINCIPAL_COLLEGE', 'PAYROLL_APPROVE_TOTALS');
    IF r IS DISTINCT FROM 'VICE_PRINCIPAL_COLLEGE|ROLLDOWN' THEN
      RAISE EXCEPTION '163-22: university college must keep the COLLEGE rows (Principal -> Vice Principal), got %', r;
    END IF;
  END IF;

  -- 9. Standalone school unaffected: its Principal's decisions still go to Management via STANDALONE_SCHOOL rows.
  PERFORM set_config('app.tenant_id', t_s::text, true);
  IF EXISTS (SELECT 1 FROM ref.role_rolldown_default WHERE context = 'STANDALONE_SCHOOL' AND missing_role_code = 'SCHOOL_PRINCIPAL'
              AND permission_kind = 'APPROVE' AND stand_in_role_code = 'MANAGEMENT') THEN
    SELECT effective_role || '|' || resolved_via INTO r
      FROM app.fn_rolldown_resolve('00000000-0000-0000-0000-0000000d6324', 'SCHOOL_PRINCIPAL', 'PAYROLL_APPROVE_TOTALS');
    IF r IS DISTINCT FROM 'MANAGEMENT|ROLLDOWN' THEN
      RAISE EXCEPTION '163-23: standalone school roll-down changed (got %)', r;
    END IF;
  END IF;
  -- The standalone school Management still gets its 137 payroll grant (guard relaxation kept for schools).
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t_s
     AND role_definition_id = '00000000-0000-0000-0000-0000000d6336' AND action_code = 'PAYROLL_APPROVE_TOTALS';
  IF n <> 1 THEN RAISE EXCEPTION '163-24: standalone school Management lost PAYROLL_APPROVE_TOTALS (got %)', n; END IF;
END $$;

ROLLBACK;
