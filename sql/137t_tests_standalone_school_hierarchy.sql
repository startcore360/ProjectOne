\set ON_ERROR_STOP 1
SET client_min_messages = warning;

-- Seed: one standalone school tenant and one university tenant, the posts we test, and the actions they need.
INSERT INTO app.tenant_local (tenant_id, tenant_type, time_zone) VALUES
  ('00000000-0000-0000-0000-0000000d3701', 'STANDALONE_SCHOOL', 'Asia/Kolkata'),
  ('00000000-0000-0000-0000-0000000d3702', 'UNIVERSITY_GROUP', 'Asia/Kolkata')
ON CONFLICT (tenant_id) DO NOTHING;

INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, email, status, created_by, updated_by) VALUES
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3711', 'STAFF', 'D37 School Admin', 'd37.school@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3713', 'STAFF', 'D37 Management', 'd37.mgmt@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3714', 'STAFF', 'D37 Vice Principal', 'd37.vp@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3702', '00000000-0000-0000-0000-0000000d3712', 'STAFF', 'D37 University Mgmt', 'd37.univ@example.test', 'ACTIVE', '00000000-0000-0000-0000-0000000d3712', '00000000-0000-0000-0000-0000000d3712')
ON CONFLICT DO NOTHING;

INSERT INTO ref.standard_role (role_code, role_name, role_level, introduced_in_version) VALUES
  ('MANAGEMENT', 'Management', 'TENANT', '4.1'),
  ('GOVERNING_BODY_APPROVER', 'Governing Body Approver', 'TENANT', '4.1'),
  ('VICE_PRINCIPAL_SCHOOL', 'Vice Principal (School)', 'SCHOOL', '4.1'),
  ('SCHOOL_PRINCIPAL', 'School Principal', 'SCHOOL', '4.1'),
  ('SCHOOL_ADMIN', 'School Admin', 'SCHOOL', '4.1')
ON CONFLICT (role_code) DO NOTHING;

INSERT INTO ref.action_catalog (action_code, action_no, module_name, phase, description, is_approval_action) VALUES
  ('PAYROLL_APPROVE_TOTALS',      905, 'HR and payroll', 1, 'Approve payroll totals', true),
  ('PROMOTION_APPROVE',           911, 'Academic', 1, 'Approve promotion', true),
  ('NOTICE_PUBLISH_INSTITUTION',  912, 'Communication', 1, 'Publish an institution notice', false),
  ('COMMUNITY_POST_DIRECT',       913, 'Communication', 1, 'Post directly', false)
ON CONFLICT (action_code) DO NOTHING;

INSERT INTO app.role_definition (tenant_id, role_definition_id, role_code, role_name, role_origin, role_level, base_standard_role, custom_scope, status, is_sensitive_role, created_by, updated_by) VALUES
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3731', 'MANAGEMENT', 'Management', 'STANDARD', 'TENANT', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3732', 'VICE_PRINCIPAL_SCHOOL', 'Vice Principal', 'STANDARD', 'SCHOOL', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3733', 'SCHOOL_ADMIN', 'School Admin', 'STANDARD', 'SCHOOL', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3702', '00000000-0000-0000-0000-0000000d3734', 'MANAGEMENT', 'Management', 'STANDARD', 'TENANT', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d3712', '00000000-0000-0000-0000-0000000d3712'),
  ('00000000-0000-0000-0000-0000000d3702', '00000000-0000-0000-0000-0000000d3735', 'VICE_PRINCIPAL_SCHOOL', 'Vice Principal', 'STANDARD', 'SCHOOL', NULL, NULL, 'ACTIVE', false, '00000000-0000-0000-0000-0000000d3712', '00000000-0000-0000-0000-0000000d3712')
ON CONFLICT DO NOTHING;

-- The School Admin of a standalone school can publish directly before the change (copied from the register).
INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by) VALUES
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3741', '00000000-0000-0000-0000-0000000d3733', 'NOTICE_PUBLISH_INSTITUTION', '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3742', '00000000-0000-0000-0000-0000000d3733', 'COMMUNITY_POST_DIRECT', '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711')
ON CONFLICT DO NOTHING;

-- Assign each post: the trigger gives the standalone school its extra rights.
INSERT INTO app.user_role_assignment (tenant_id, user_role_assignment_id, user_account_id, role_definition_id, scope_type, status, created_by, updated_by) VALUES
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3751', '00000000-0000-0000-0000-0000000d3713', '00000000-0000-0000-0000-0000000d3731', 'TENANT', 'ACTIVE', '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3752', '00000000-0000-0000-0000-0000000d3714', '00000000-0000-0000-0000-0000000d3732', 'TENANT', 'ACTIVE', '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3701', '00000000-0000-0000-0000-0000000d3753', '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3733', 'TENANT', 'ACTIVE', '00000000-0000-0000-0000-0000000d3711', '00000000-0000-0000-0000-0000000d3711'),
  ('00000000-0000-0000-0000-0000000d3702', '00000000-0000-0000-0000-0000000d3754', '00000000-0000-0000-0000-0000000d3712', '00000000-0000-0000-0000-0000000d3734', 'TENANT', 'ACTIVE', '00000000-0000-0000-0000-0000000d3712', '00000000-0000-0000-0000-0000000d3712'),
  ('00000000-0000-0000-0000-0000000d3702', '00000000-0000-0000-0000-0000000d3755', '00000000-0000-0000-0000-0000000d3712', '00000000-0000-0000-0000-0000000d3735', 'TENANT', 'ACTIVE', '00000000-0000-0000-0000-0000000d3712', '00000000-0000-0000-0000-0000000d3712')
ON CONFLICT DO NOTHING;

DO $$
DECLARE n int;
BEGIN
  -- 1. The helper tells the two tenant kinds apart.
  IF NOT app.fn_is_standalone_school('00000000-0000-0000-0000-0000000d3701') THEN RAISE EXCEPTION '137-01: standalone school not recognised'; END IF;
  IF app.fn_is_standalone_school('00000000-0000-0000-0000-0000000d3702') THEN RAISE EXCEPTION '137-02: university tenant wrongly recognised'; END IF;
  IF app.fn_is_standalone_school(NULL) OR app.fn_is_standalone_school(gen_random_uuid()) THEN RAISE EXCEPTION '137-03: unknown tenant must not be a standalone school'; END IF;

  -- 2. Standalone school Management may approve payroll (Decision D relaxed for this tenant kind only).
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = '00000000-0000-0000-0000-0000000d3701'
     AND role_definition_id = '00000000-0000-0000-0000-0000000d3731' AND action_code = 'PAYROLL_APPROVE_TOTALS';
  IF n <> 1 THEN RAISE EXCEPTION '137-04: standalone Management should hold PAYROLL_APPROVE_TOTALS (got %)', n; END IF;

  -- 3. The Vice Principal of a standalone school gets promotion approval; a university's does not.
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = '00000000-0000-0000-0000-0000000d3701'
     AND role_definition_id = '00000000-0000-0000-0000-0000000d3732' AND action_code = 'PROMOTION_APPROVE';
  IF n <> 1 THEN RAISE EXCEPTION '137-05: standalone Vice Principal should hold PROMOTION_APPROVE'; END IF;
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = '00000000-0000-0000-0000-0000000d3702'
     AND role_definition_id IN ('00000000-0000-0000-0000-0000000d3734', '00000000-0000-0000-0000-0000000d3735');
  IF n <> 0 THEN RAISE EXCEPTION '137-06: university tenant roles must get no extra rights (got %)', n; END IF;

  -- 4. The School Admin of a standalone school can no longer publish directly.
  SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = '00000000-0000-0000-0000-0000000d3701'
     AND role_definition_id = '00000000-0000-0000-0000-0000000d3733'
     AND action_code IN ('NOTICE_PUBLISH_INSTITUTION', 'COMMUNITY_POST_DIRECT');
  IF n <> 0 THEN RAISE EXCEPTION '137-07: standalone School Admin must lose direct publish (got %)', n; END IF;

  -- 5. The guard still refuses the locked action in a university tenant (only where the guard of migration 20 is installed).
  IF EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_never_allowed' AND tgrelid = 'app.role_action'::regclass) THEN
  BEGIN
    INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
    VALUES ('00000000-0000-0000-0000-0000000d3702', gen_random_uuid(), '00000000-0000-0000-0000-0000000d3734', 'PAYROLL_APPROVE_TOTALS',
            '00000000-0000-0000-0000-0000000d3712', '00000000-0000-0000-0000-0000000d3712');
    RAISE EXCEPTION '137-08: university Management must NOT be allowed PAYROLL_APPROVE_TOTALS';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  END IF;

  -- 6. Fallback table: its own context, one row per missing post and kind, nothing for posts that never roll down.
  SELECT count(DISTINCT missing_role_code) INTO n FROM ref.role_rolldown_default WHERE context = 'STANDALONE_SCHOOL';
  IF n > 0 THEN
    IF EXISTS (SELECT 1 FROM ref.role_rolldown_default WHERE context = 'STANDALONE_SCHOOL'
                AND (missing_role_code = 'GOVERNING_BODY_APPROVER' OR stand_in_role_code = 'GOVERNING_BODY_APPROVER'
                     OR missing_role_code IN ('SUBJECT_TEACHER', 'TRANSPORT_STAFF', 'HOSTEL_STAFF', 'SECURITY_STAFF'))) THEN
      RAISE EXCEPTION '137-09: fixed posts must stay out of the standalone fallback table';
    END IF;
    IF (SELECT stand_in_role_code FROM ref.role_rolldown_default
         WHERE context = 'STANDALONE_SCHOOL' AND missing_role_code = 'VICE_PRINCIPAL_SCHOOL' AND permission_kind = 'OTHER') <> 'SCHOOL_PRINCIPAL' THEN
      RAISE EXCEPTION '137-10: Vice Principal daily work must go to the Principal';
    END IF;
    IF (SELECT stand_in_role_code FROM ref.role_rolldown_default
         WHERE context = 'STANDALONE_SCHOOL' AND missing_role_code = 'SCHOOL_PRINCIPAL' AND permission_kind = 'APPROVE') <> 'MANAGEMENT' THEN
      RAISE EXCEPTION '137-11: Principal decisions must go to Management';
    END IF;
  END IF;
  -- The existing contexts are untouched.
  IF EXISTS (SELECT 1 FROM ref.role_rolldown_default WHERE context = 'SCHOOL' AND note = 'TPA-16 standalone school fallback') THEN
    RAISE EXCEPTION '137-12: existing SCHOOL context rows must not be changed';
  END IF;

  -- 7. The new Office / Admin Manager post exists and holds no approval action.
  IF NOT EXISTS (SELECT 1 FROM ref.standard_role WHERE role_code = 'OFFICE_ADMIN_MANAGER') THEN
    RAISE EXCEPTION '137-13: OFFICE_ADMIN_MANAGER missing';
  END IF;
  IF EXISTS (SELECT 1 FROM ref.standard_role_action s JOIN ref.action_catalog c ON c.action_code = s.action_code
              WHERE s.role_code = 'OFFICE_ADMIN_MANAGER' AND c.is_approval_action) THEN
    RAISE EXCEPTION '137-14: OFFICE_ADMIN_MANAGER must hold no approval action';
  END IF;

  -- 8. The roll-down function knows the standalone context.
  IF pg_get_functiondef('app.fn_rolldown_resolve(uuid,text,text)'::regprocedure) NOT LIKE '%STANDALONE_SCHOOL%' THEN
    RAISE EXCEPTION '137-15: fn_rolldown_resolve must pick the standalone context';
  END IF;
END $$;
