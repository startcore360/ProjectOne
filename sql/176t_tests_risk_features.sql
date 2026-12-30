-- 176: risk thresholds, flag columns and remarks. Leaves no rows.
BEGIN;
DO $t$
DECLARE t uuid := gen_random_uuid(); s uuid := gen_random_uuid(); u uuid := gen_random_uuid(); y uuid := gen_random_uuid();
  c uuid := gen_random_uuid(); sec uuid := gen_random_uuid(); st uuid := gen_random_uuid(); en uuid := gen_random_uuid(); r uuid := gen_random_uuid();
BEGIN
  PERFORM set_config('app.tenant_id', t::text, true), set_config('app.institution_scope', 'ALL', true);
  -- The test database holds only part of the reference data: bring the rows of 05 and 25 that this test needs.
  INSERT INTO ref.action_catalog (action_code, action_no, module_name, phase, description)
  VALUES ('RISK_THRESHOLDS_SET', 170, 'Risk monitoring', 1, 'Change risk thresholds') ON CONFLICT DO NOTHING;
  INSERT INTO ref.setting_definition (setting_key, value_type, default_value, allowed_scope_levels, validation, owner_action_code, is_overridable, source_ref) VALUES
    ('attendance.risk_warning_percent', 'NUMERIC', '75'::jsonb, ARRAY['TENANT','INSTITUTION'], '{"min":0,"max":100}'::jsonb, 'RISK_THRESHOLDS_SET', true, 'Sprint 2 DEC-5'),
    ('attendance.risk_critical_percent', 'NUMERIC', '65'::jsonb, ARRAY['TENANT','INSTITUTION'], '{"min":0,"max":100}'::jsonb, 'RISK_THRESHOLDS_SET', true, 'Sprint 2 DEC-5')
  ON CONFLICT DO NOTHING;
  IF (SELECT count(*) FROM ref.setting_definition WHERE owner_action_code = 'RISK_THRESHOLDS_SET' AND 'INSTITUTION' = ANY (allowed_scope_levels)
       AND (setting_key, default_value) IN (('attendance.risk_warning_percent', '75'::jsonb), ('attendance.risk_critical_percent', '65'::jsonb),
            ('attendance.risk_absent_days', '3'::jsonb), ('attendance.risk_missed_assignments', '2'::jsonb))) <> 4 THEN
    RAISE EXCEPTION '176t-01: the four risk limits must exist with the D1 7.7 defaults';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM ref.notification_template WHERE trigger_code = 'RISK_LEVEL_CHANGED') THEN
    RAISE EXCEPTION '176t-02: RISK_LEVEL_CHANGED must be registered';
  END IF;
  IF has_table_privilege('edu_app', 'app.risk_remark', 'UPDATE') OR has_table_privilege('edu_app', 'app.risk_remark', 'DELETE') THEN
    RAISE EXCEPTION '176t-03: the application may only add remarks';
  END IF;
  INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES (t, 'STANDALONE_SCHOOL');
  INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, email, status, created_by, updated_by)
  VALUES (t, u, 'STAFF', 'Tester', 'risk176@example.test', 'ACTIVE', u, u);
  INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, status, created_by, updated_by)
  VALUES (t, s, 'SCHOOL', 'SCH176', 'School', 'DRAFT', u, u);
  INSERT INTO app.academic_session (tenant_id, academic_session_id, institution_id, session_label, start_date, end_date, academic_year, status, created_by, updated_by)
  VALUES (t, y, s, '2026-27', '2026-06-01', '2027-04-30', 2026, 'PLANNED', u, u);
  INSERT INTO app.school_class (tenant_id, class_id, institution_id, display_order, class_name, created_by, updated_by) VALUES (t, c, s, 8, 'Class 8', u, u);
  INSERT INTO app.section (tenant_id, section_id, institution_id, academic_session_id, class_id, section_name, created_by, updated_by) VALUES (t, sec, s, y, c, 'A', u, u);
  INSERT INTO app.student_profile (tenant_id, student_profile_id, institution_id, student_code, full_name, created_by, updated_by) VALUES (t, st, s, 'S1', 'One', u, u);
  INSERT INTO app.student_enrollment (tenant_id, enrollment_id, student_profile_id, institution_id, academic_session_id, section_id, started_on, created_by, updated_by)
  VALUES (t, en, st, s, y, sec, '2026-06-01', u, u);
  -- A row written the D4 way needs none of the new columns.
  INSERT INTO app.risk_flag (tenant_id, risk_flag_id, institution_id, enrollment_id, attendance_level, created_by, updated_by)
  VALUES (t, gen_random_uuid(), s, en, 'NORMAL', u, u);
  INSERT INTO app.risk_remark (tenant_id, risk_remark_id, institution_id, enrollment_id, remark, created_by, updated_by) VALUES (t, r, s, en, 'Spoke to the student.', u, u);
  IF (SELECT shared_with_family FROM app.risk_remark WHERE tenant_id = t AND risk_remark_id = r) THEN
    RAISE EXCEPTION '176t-04: a remark is private unless the teacher shares it';
  END IF;
  BEGIN
    UPDATE app.risk_remark SET shared_with_family = true WHERE tenant_id = t AND risk_remark_id = r;
    RAISE EXCEPTION '176t-05: a remark can never be changed';
  EXCEPTION WHEN OTHERS THEN IF SQLERRM LIKE '176t-05%' THEN RAISE; END IF;
  END;
  BEGIN
    INSERT INTO app.risk_flag (tenant_id, risk_flag_id, institution_id, enrollment_id, attendance_level, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, en, 'WARNING', u, u);
    RAISE EXCEPTION '176t-06: one flag per enrolment';
  EXCEPTION WHEN unique_violation THEN NULL;
  END;
END;
$t$;
ROLLBACK;
