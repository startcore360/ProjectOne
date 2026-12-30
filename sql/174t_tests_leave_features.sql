-- 174: unpaid days that wait for HR, cancel reason, staff leave rule, register put back. Leaves no rows.
BEGIN;
DO $$
BEGIN
  IF (SELECT count(*) FROM pg_policies WHERE schemaname = 'app' AND tablename = 'staff_leave_rule' AND policyname IN ('p_tenant', 'p_institution')) <> 2 THEN
    RAISE EXCEPTION '174t-01: tenant and institution policies required';
  END IF;
  IF NOT (SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE oid = 'app.staff_leave_rule'::regclass) THEN
    RAISE EXCEPTION '174t-02: row security must be forced';
  END IF;
  IF NOT has_function_privilege('edu_app', 'app.fn_student_leave_undo_attendance(uuid,uuid,uuid)', 'EXECUTE')
     OR NOT has_table_privilege('edu_app', 'app.staff_leave_rule', 'INSERT') THEN
    RAISE EXCEPTION '174t-03: edu_app needs its grants';
  END IF;
  IF EXISTS (SELECT 1 FROM app.leave_request WHERE loss_of_pay_confirm_required AND created_at < now() AND loss_of_pay_days = 0) THEN
    RAISE EXCEPTION '174t-04: a leave without unpaid days must not wait for HR';
  END IF;
END $$;
-- Fixture rows are written with triggers and FK checks off (this transaction only); the checks run normally.
SET LOCAL session_replication_role = replica;
DO $$
DECLARE t uuid := gen_random_uuid(); i uuid := gen_random_uuid(); a uuid := gen_random_uuid(); y uuid := gen_random_uuid();
        c uuid := gen_random_uuid(); s uuid := gen_random_uuid(); sp uuid := gen_random_uuid(); e uuid := gen_random_uuid();
        lt uuid := gen_random_uuid(); lr uuid := gen_random_uuid();
BEGIN
  INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES (t, 'STANDALONE_SCHOOL');
  INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, created_by, updated_by) VALUES (t, a, 'STAFF', 'Tester', a, a);
  INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, created_by, updated_by)
  VALUES (t, i, 'SCHOOL', 'T174', 'Test School', a, a);
  INSERT INTO app.academic_session (tenant_id, academic_session_id, institution_id, session_label, start_date, end_date, academic_year, created_by, updated_by)
  VALUES (t, y, i, '2026-27', '2026-06-01', '2027-04-30', 2026, a, a);
  INSERT INTO app.school_class (tenant_id, class_id, institution_id, class_name, created_by, updated_by) VALUES (t, c, i, '5', a, a);
  INSERT INTO app.section (tenant_id, section_id, institution_id, academic_session_id, class_id, section_name, created_by, updated_by) VALUES (t, s, i, y, c, 'A', a, a);
  INSERT INTO app.student_profile (tenant_id, student_profile_id, institution_id, student_code, full_name, created_by, updated_by) VALUES (t, sp, i, 'S174', 'Asha', a, a);
  INSERT INTO app.student_enrollment (tenant_id, enrollment_id, student_profile_id, institution_id, academic_session_id, section_id, started_on, created_by, updated_by)
  VALUES (t, e, sp, i, y, s, '2026-06-01', a, a);
  INSERT INTO app.leave_type (tenant_id, leave_type_id, institution_id, audience, leave_code, leave_name, created_by, updated_by)
  VALUES (t, lt, i, 'STUDENT', 'STUDENT_LEAVE', 'Student leave', a, a);
  INSERT INTO app.leave_request (tenant_id, leave_request_id, institution_id, requested_by_user_id, for_enrollment_id, leave_type_id, unit, start_date, end_date,
                                 reason, days_counted, process_code, approval_request_id, status, submitted_at, created_by, updated_by)
  VALUES (t, lr, i, a, e, lt, 'FULL_DAY', '2026-12-01', '2026-12-02', 'Fever', 2, 'STUDENT_LEAVE_SCHOOL', gen_random_uuid(), 'APPROVED', now(), a, a);
  IF (SELECT loss_of_pay_confirm_required FROM app.leave_request WHERE tenant_id = t AND leave_request_id = lr) THEN
    RAISE EXCEPTION '174t-05: a leave must not wait for HR by default';
  END IF;
  BEGIN
    UPDATE app.leave_request SET cancel_reason = 'Not needed' WHERE tenant_id = t AND leave_request_id = lr;
    RAISE EXCEPTION '174t-06: only a cancelled leave has a cancel reason';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    UPDATE app.leave_request SET status = 'CANCELLED', cancel_reason = '  ' WHERE tenant_id = t AND leave_request_id = lr;
    RAISE EXCEPTION '174t-07: a blank cancel reason must be refused';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  IF app.fn_student_leave_undo_attendance(t, lr, a) <> 0 THEN
    RAISE EXCEPTION '174t-08: an approved leave must keep the register as it is';
  END IF;
  UPDATE app.leave_request SET status = 'CANCELLED', cancel_reason = 'Came to school' WHERE tenant_id = t AND leave_request_id = lr;
  IF app.fn_student_leave_undo_attendance(t, lr, a) <> 0 THEN
    RAISE EXCEPTION '174t-09: no register entry exists, so none may change';
  END IF;
  INSERT INTO app.staff_leave_rule (tenant_id, institution_id, created_by, updated_by) VALUES (t, i, a, a);
  IF (SELECT count_days_between FROM app.staff_leave_rule WHERE tenant_id = t AND institution_id = i) THEN
    RAISE EXCEPTION '174t-10: the off-day rule must be off by default';
  END IF;
END $$;
ROLLBACK;
