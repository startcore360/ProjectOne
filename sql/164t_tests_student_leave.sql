BEGIN;
DO $$
DECLARE v_tenant uuid := gen_random_uuid(); v_inst uuid := gen_random_uuid();
BEGIN
  -- Objects exist.
  IF to_regprocedure('app.fn_student_leave_school_days(uuid,uuid,date,date)') IS NULL
     OR to_regprocedure('app.fn_student_leave_apply_attendance(uuid,uuid,uuid)') IS NULL
     OR to_regprocedure('app.fn_attendance_entry_student_leave()') IS NULL THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_GAP: 164 functions are missing';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_attendance_entry_student_leave'
                  AND tgrelid = 'app.attendance_entry'::regclass) THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_GAP: attendance trigger is missing';
  END IF;
  IF NOT has_function_privilege('edu_app', 'app.fn_student_leave_school_days(uuid,uuid,date,date)', 'EXECUTE')
     OR NOT has_function_privilege('edu_app', 'app.fn_student_leave_apply_attendance(uuid,uuid,uuid)', 'EXECUTE') THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_GAP: edu_app cannot run the student leave functions';
  END IF;
  -- With no weekly-off rule and no holiday every calendar day is a school day; a reversed range is 0.
  IF app.fn_student_leave_school_days(v_tenant, v_inst, DATE '2026-12-01', DATE '2026-12-07') <> 7 THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_DAYS: expected 7 school days for a week with no rules';
  END IF;
  IF app.fn_student_leave_school_days(v_tenant, v_inst, DATE '2026-12-03', DATE '2026-12-03') <> 1 THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_DAYS: one date must count as one day';
  END IF;
  IF app.fn_student_leave_school_days(v_tenant, v_inst, DATE '2026-12-07', DATE '2026-12-01') <> 0 THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_DAYS: a reversed range must count 0';
  END IF;
  -- Nothing to apply for an unknown leave request.
  IF app.fn_student_leave_apply_attendance(v_tenant, gen_random_uuid(), gen_random_uuid()) <> 0 THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_APPLY: an unknown request changed attendance';
  END IF;
  -- Every institution has its default student leave type.
  IF EXISTS (SELECT 1 FROM app.institution i
              WHERE NOT EXISTS (SELECT 1 FROM app.leave_type lt
                                 WHERE lt.tenant_id = i.tenant_id AND lt.institution_id = i.institution_id
                                   AND lt.audience = 'STUDENT' AND lt.leave_code = 'STUDENT_LEAVE')) THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_TYPE_GAP: an institution has no STUDENT_LEAVE type';
  END IF;
  -- Approved leave stays a missed session: the percentage view counts only PRESENT as attended.
  IF pg_get_viewdef('app.v_attendance_percentage'::regclass) NOT LIKE '%''PRESENT''%' THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_PERCENT: attendance view no longer counts PRESENT only';
  END IF;
END$$;
-- Behaviour on a minimal fixture. Fixture rows are written with triggers and FK checks switched off
-- (session_replication_role = replica, this transaction only); the statements under test run normally.
SET LOCAL session_replication_role = replica;
DO $$
DECLARE t uuid := '00000000-0000-0000-0000-000000016400'; i uuid := '00000000-0000-0000-0000-000000016401';
        a uuid := '00000000-0000-0000-0000-000000016499'; sess uuid := '00000000-0000-0000-0000-000000016402';
        cls uuid := '00000000-0000-0000-0000-000000016403'; sec uuid := '00000000-0000-0000-0000-000000016404';
        sp uuid := '00000000-0000-0000-0000-000000016405'; en uuid := '00000000-0000-0000-0000-000000016406';
        lt uuid := '00000000-0000-0000-0000-000000016407'; lr uuid := '00000000-0000-0000-0000-000000016408';
BEGIN
  INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES (t, 'STANDALONE_SCHOOL');
  INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, created_by, updated_by)
       VALUES (t, a, 'STAFF', 'Teacher', a, a);
  INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, created_by, updated_by)
       VALUES (t, i, 'SCHOOL', 'T164', 'Test School', a, a);
  INSERT INTO app.academic_session (tenant_id, academic_session_id, institution_id, session_label, start_date, end_date, academic_year, created_by, updated_by)
       VALUES (t, sess, i, '2026-27', DATE '2026-06-01', DATE '2027-04-30', 2026, a, a);
  INSERT INTO app.school_class (tenant_id, class_id, institution_id, class_name, created_by, updated_by) VALUES (t, cls, i, '5', a, a);
  INSERT INTO app.section (tenant_id, section_id, institution_id, academic_session_id, class_id, section_name, created_by, updated_by)
       VALUES (t, sec, i, sess, cls, 'A', a, a);
  INSERT INTO app.student_profile (tenant_id, student_profile_id, institution_id, student_code, full_name, status, created_by, updated_by)
       VALUES (t, sp, i, 'S164', 'Asha', 'ACTIVE', a, a);
  INSERT INTO app.student_enrollment (tenant_id, enrollment_id, student_profile_id, institution_id, academic_session_id, section_id, outcome, started_on, created_by, updated_by)
       VALUES (t, en, sp, i, sess, sec, 'IN_PROGRESS', DATE '2026-06-01', a, a);
  INSERT INTO app.weekly_off_rule (tenant_id, weekly_off_rule_id, institution_id, day_of_week, occurrence, day_type, effective_from, created_by, updated_by)
       VALUES (t, gen_random_uuid(), i, 7, 'ALL', 'OFF', DATE '2026-01-01', a, a),
              (t, gen_random_uuid(), i, 6, 'ODD', 'OFF', DATE '2026-01-01', a, a);
  INSERT INTO app.academic_calendar_event (tenant_id, academic_calendar_event_id, institution_id, academic_session_id, source_level, event_type, title, start_date, end_date, created_by, updated_by)
       VALUES (t, gen_random_uuid(), i, sess, 'INSTITUTION', 'LOCAL_HOLIDAY', 'Holiday', DATE '2026-12-17', DATE '2026-12-17', a, a);
  INSERT INTO app.leave_type (tenant_id, leave_type_id, institution_id, audience, leave_code, leave_name, created_by, updated_by)
       VALUES (t, lt, i, 'STUDENT', 'STUDENT_LEAVE', 'Student leave', a, a) ON CONFLICT DO NOTHING;
  INSERT INTO app.leave_request (tenant_id, leave_request_id, institution_id, requested_by_user_id, for_enrollment_id, leave_type_id, unit,
                                 start_date, end_date, reason, days_counted, process_code, approval_request_id, status, submitted_at, created_by, updated_by)
       VALUES (t, lr, i, a, en, lt, 'FULL_DAY', DATE '2026-12-14', DATE '2026-12-18', 'Fever', 3, 'STUDENT_LEAVE_SCHOOL', gen_random_uuid(), 'APPROVED', now(), a, a);
  INSERT INTO app.attendance_session (tenant_id, attendance_session_id, institution_id, section_id, session_kind, attendance_date, academic_year, held_status, marked_by_user_id, marked_as, created_by, updated_by)
       VALUES (t, '00000000-0000-0000-0000-000000016411', i, sec, 'SCHOOL_FIRST_HALF', DATE '2026-12-14', 2026, 'HELD', a, 'ASSIGNED', a, a),
              (t, '00000000-0000-0000-0000-000000016412', i, sec, 'SCHOOL_FIRST_HALF', DATE '2026-12-15', 2026, 'HELD', a, 'ASSIGNED', a, a),
              (t, '00000000-0000-0000-0000-000000016413', i, sec, 'SCHOOL_FIRST_HALF', DATE '2026-12-16', 2026, 'HELD', a, 'ASSIGNED', a, a),
              (t, '00000000-0000-0000-0000-000000016414', i, sec, 'SCHOOL_FIRST_HALF', DATE '2026-12-18', 2026, 'HELD', a, 'ASSIGNED', a, a);
  INSERT INTO app.attendance_entry (tenant_id, attendance_entry_id, institution_id, attendance_session_id, enrollment_id, academic_year, status, recorded_by_user_id, created_by, updated_by)
       VALUES (t, '00000000-0000-0000-0000-000000016421', i, '00000000-0000-0000-0000-000000016411', en, 2026, 'ABSENT', a, a, a),
              (t, '00000000-0000-0000-0000-000000016422', i, '00000000-0000-0000-0000-000000016412', en, 2026, 'PRESENT', a, a, a);
END$$;
SET LOCAL session_replication_role = origin;
-- The term-lock check fails closed without the tenant GUC the application sets on every connection.
SELECT set_config('app.tenant_id', '00000000-0000-0000-0000-000000016400', true);
DO $$
DECLARE t uuid := '00000000-0000-0000-0000-000000016400'; i uuid := '00000000-0000-0000-0000-000000016401';
        a uuid := '00000000-0000-0000-0000-000000016499'; en uuid := '00000000-0000-0000-0000-000000016406';
        lr uuid := '00000000-0000-0000-0000-000000016408'; v_status text; v_via text; v_pct numeric;
BEGIN
  -- 14-20 Dec 2026: Sunday 20 (weekly off), Saturday 19 (3rd Saturday, ODD rule) and the 17th (holiday) are not counted.
  IF app.fn_student_leave_school_days(t, i, DATE '2026-12-14', DATE '2026-12-20') <> 4 THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_DAYS: expected 4 school days, got %', app.fn_student_leave_school_days(t, i, DATE '2026-12-14', DATE '2026-12-20');
  END IF;
  -- 12 Dec is the 2nd Saturday: the ODD rule does not make it a weekly off.
  IF app.fn_student_leave_school_days(t, i, DATE '2026-12-12', DATE '2026-12-12') <> 1 THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_DAYS: an EVEN Saturday must count under an ODD rule';
  END IF;
  -- Existing ABSENT entry on a leave date becomes ON_APPROVED_LEAVE; PRESENT is left alone.
  IF app.fn_student_leave_apply_attendance(t, lr, a) <> 1 THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_APPLY: expected exactly one ABSENT entry to change';
  END IF;
  SELECT status, recorded_via INTO v_status, v_via FROM app.attendance_entry WHERE tenant_id = t AND attendance_entry_id = '00000000-0000-0000-0000-000000016421';
  IF v_status <> 'ON_APPROVED_LEAVE' OR v_via <> 'LEAVE_ADJUSTMENT' THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_APPLY: entry is % / %', v_status, v_via;
  END IF;
  IF (SELECT status FROM app.attendance_entry WHERE tenant_id = t AND attendance_entry_id = '00000000-0000-0000-0000-000000016422') <> 'PRESENT' THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_APPLY: a PRESENT entry was changed';
  END IF;
  -- An ABSENT entry written later on a leave date is stored as ON_APPROVED_LEAVE ...
  INSERT INTO app.attendance_entry (tenant_id, attendance_entry_id, institution_id, attendance_session_id, enrollment_id, academic_year, status, recorded_via, recorded_by_user_id, created_by, updated_by)
       VALUES (t, '00000000-0000-0000-0000-000000016423', i, '00000000-0000-0000-0000-000000016414', en, 2026, 'ABSENT', 'MANUAL', a, a, a);
  SELECT status INTO v_status FROM app.attendance_entry WHERE tenant_id = t AND attendance_entry_id = '00000000-0000-0000-0000-000000016423';
  IF v_status <> 'ON_APPROVED_LEAVE' THEN RAISE EXCEPTION 'STUDENT_LEAVE_TRIGGER: later ABSENT entry stayed %', v_status; END IF;
  -- ... but a correction to ABSENT is kept as the corrector wrote it.
  INSERT INTO app.attendance_entry (tenant_id, attendance_entry_id, institution_id, attendance_session_id, enrollment_id, academic_year, status, recorded_via, recorded_by_user_id, created_by, updated_by)
       VALUES (t, '00000000-0000-0000-0000-000000016424', i, '00000000-0000-0000-0000-000000016413', en, 2026, 'ABSENT', 'CORRECTION', a, a, a);
  SELECT status INTO v_status FROM app.attendance_entry WHERE tenant_id = t AND attendance_entry_id = '00000000-0000-0000-0000-000000016424';
  IF v_status <> 'ABSENT' THEN RAISE EXCEPTION 'STUDENT_LEAVE_TRIGGER: a correction was overwritten (%)', v_status; END IF;
  -- Decision 25 Dec 2026: approved leave still counts as absent - 1 present out of 4 held sessions = 25%.
  SELECT standard_percentage INTO v_pct FROM app.v_attendance_percentage WHERE tenant_id = t AND enrollment_id = en;
  IF v_pct <> 25.00 THEN RAISE EXCEPTION 'STUDENT_LEAVE_PERCENT: expected 25.00, got %', v_pct; END IF;
  -- A draft re-saved from PRESENT to ABSENT on a leave date, with the same upsert the API uses, keeps the leave link.
  INSERT INTO app.attendance_entry (tenant_id, attendance_entry_id, institution_id, attendance_session_id, enrollment_id, academic_year, status, recorded_via, recorded_by_user_id, created_by, updated_by)
       VALUES (t, gen_random_uuid(), i, '00000000-0000-0000-0000-000000016412', en, 2026, 'ABSENT', 'MANUAL', a, a, a)
  ON CONFLICT (tenant_id, institution_id, attendance_session_id, enrollment_id, academic_year)
  DO UPDATE SET status=EXCLUDED.status, recorded_via=EXCLUDED.recorded_via, leave_request_id=EXCLUDED.leave_request_id,
                status_before_leave_adjustment=EXCLUDED.status_before_leave_adjustment,
                recorded_by_user_id=EXCLUDED.recorded_by_user_id, updated_by=EXCLUDED.updated_by;
  SELECT status, recorded_via INTO v_status, v_via FROM app.attendance_entry WHERE tenant_id = t AND attendance_entry_id = '00000000-0000-0000-0000-000000016422';
  IF v_status <> 'ON_APPROVED_LEAVE' OR v_via <> 'LEAVE_ADJUSTMENT'
     OR (SELECT leave_request_id FROM app.attendance_entry WHERE tenant_id = t AND attendance_entry_id = '00000000-0000-0000-0000-000000016422') IS DISTINCT FROM lr THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_RESAVE: re-saved entry is % / % without the leave link', v_status, v_via;
  END IF;
  -- Re-saved back to PRESENT: the leave link is cleared.
  INSERT INTO app.attendance_entry (tenant_id, attendance_entry_id, institution_id, attendance_session_id, enrollment_id, academic_year, status, recorded_via, recorded_by_user_id, created_by, updated_by)
       VALUES (t, gen_random_uuid(), i, '00000000-0000-0000-0000-000000016412', en, 2026, 'PRESENT', 'MANUAL', a, a, a)
  ON CONFLICT (tenant_id, institution_id, attendance_session_id, enrollment_id, academic_year)
  DO UPDATE SET status=EXCLUDED.status, recorded_via=EXCLUDED.recorded_via, leave_request_id=EXCLUDED.leave_request_id,
                status_before_leave_adjustment=EXCLUDED.status_before_leave_adjustment,
                recorded_by_user_id=EXCLUDED.recorded_by_user_id, updated_by=EXCLUDED.updated_by;
  IF (SELECT leave_request_id FROM app.attendance_entry WHERE tenant_id = t AND attendance_entry_id = '00000000-0000-0000-0000-000000016422') IS NOT NULL THEN
    RAISE EXCEPTION 'STUDENT_LEAVE_RESAVE: PRESENT entry kept a leave link';
  END IF;
END$$;
ROLLBACK;
