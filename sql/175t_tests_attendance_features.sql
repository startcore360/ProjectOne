-- 175: percentage, dated minimums, marking pattern, substitutes. Leaves no rows.
BEGIN;
DO $t$
DECLARE t uuid := gen_random_uuid(); s uuid := gen_random_uuid(); y uuid := gen_random_uuid(); c uuid := gen_random_uuid(); sec uuid := gen_random_uuid();
  sub uuid := gen_random_uuid(); co uuid := gen_random_uuid(); st uuid := gen_random_uuid(); en uuid := gen_random_uuid(); al uuid := gen_random_uuid();
  u1 uuid := gen_random_uuid(); u2 uuid := gen_random_uuid(); p1 uuid := gen_random_uuid(); p2 uuid := gen_random_uuid();
  a1 uuid := gen_random_uuid(); a2 uuid := gen_random_uuid(); cov uuid := gen_random_uuid(); cov2 uuid := gen_random_uuid();
  reg uuid := gen_random_uuid(); y0 date := CURRENT_DATE - 60; r record; n integer;
BEGIN
  PERFORM set_config('app.tenant_id', t::text, true), set_config('app.institution_scope', 'ALL', true);
  INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES (t, 'STANDALONE_SCHOOL');
  INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, email, status, created_by, updated_by)
  VALUES (t, u1, 'STAFF', 'Class Teacher', 'a175@example.test', 'ACTIVE', u1, u1), (t, u2, 'STAFF', 'Other Teacher', 'b175@example.test', 'ACTIVE', u1, u1);
  INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, status, created_by, updated_by)
  VALUES (t, s, 'SCHOOL', 'SCH175', 'School', 'DRAFT', u1, u1);
  INSERT INTO app.staff_profile (tenant_id, staff_profile_id, user_account_id, staff_code, full_name, employment_status, created_by, updated_by)
  VALUES (t, p1, u1, 'T1', 'Class Teacher', 'ACTIVE', u1, u1), (t, p2, u2, 'T2', 'Other Teacher', 'ACTIVE', u1, u1);
  INSERT INTO app.staff_assignment (tenant_id, staff_assignment_id, staff_profile_id, institution_id, designation, effective_from, status, created_by, updated_by)
  VALUES (t, a1, p1, s, 'Teacher', y0, 'ACTIVE', u1, u1), (t, a2, p2, s, 'Teacher', y0, 'ACTIVE', u1, u1);
  INSERT INTO app.academic_session (tenant_id, academic_session_id, institution_id, session_label, start_date, end_date, academic_year, status, created_by, updated_by)
  VALUES (t, y, s, 'Year 175', y0, y0 + 300, extract(year FROM y0)::smallint, 'PLANNED', u1, u1);
  INSERT INTO app.school_class (tenant_id, class_id, institution_id, display_order, class_name, created_by, updated_by) VALUES (t, c, s, 8, 'Class 8', u1, u1);
  INSERT INTO app.section (tenant_id, section_id, institution_id, academic_session_id, class_id, section_name, class_teacher_user_id, status, created_by, updated_by)
  VALUES (t, sec, s, y, c, 'A', u1, 'ACTIVE', u1, u1);
  INSERT INTO app.subject (tenant_id, subject_id, institution_id, subject_code, subject_name, created_by, updated_by) VALUES (t, sub, s, 'MAT', 'Maths', u1, u1);
  INSERT INTO app.course_offering (tenant_id, course_offering_id, institution_id, academic_session_id, class_id, subject_id, created_by, updated_by) VALUES (t, co, s, y, c, sub, u1, u1);
  INSERT INTO app.subject_allocation (tenant_id, subject_allocation_id, institution_id, course_offering_id, section_id, staff_assignment_id, created_by, updated_by)
  VALUES (t, al, s, co, sec, a1, u1, u1);
  INSERT INTO app.student_profile (tenant_id, student_profile_id, institution_id, student_code, full_name, created_by, updated_by) VALUES (t, st, s, 'S1', 'One', u1, u1);
  INSERT INTO app.student_enrollment (tenant_id, enrollment_id, institution_id, student_profile_id, academic_session_id, section_id, started_on, outcome, created_by, updated_by)
  VALUES (t, en, s, st, y, sec, CURRENT_DATE - 10, 'IN_PROGRESS', u1, u1);

  -- Percentage: nothing held yet is unknown, not 0, and is no shortage.
  SELECT * INTO r FROM app.fn_attendance_exam_eligibility(t, s, en);
  IF r.enrollment_id IS NULL OR r.attendance_percentage IS NOT NULL OR r.eligible IS NOT TRUE THEN RAISE EXCEPTION '175t-01: no attendance yet must be NULL and eligible'; END IF;
  -- A register before the student joined, and one not sent, do not count.
  INSERT INTO app.attendance_session (tenant_id, attendance_session_id, institution_id, section_id, session_kind, attendance_date, academic_year, marked_by_user_id, marked_as, held_status, submitted_at, created_by, updated_by)
  VALUES (t, gen_random_uuid(), s, sec, 'DAILY', CURRENT_DATE - 20, extract(year FROM y0)::smallint, u1, 'ASSIGNED', 'HELD', now(), u1, u1),
         (t, gen_random_uuid(), s, sec, 'DAILY', CURRENT_DATE - 5, extract(year FROM y0)::smallint, u1, 'ASSIGNED', 'HELD', NULL, u1, u1);
  SELECT total_valid_sessions INTO n FROM app.v_attendance_percentage WHERE tenant_id = t AND enrollment_id = en;
  IF n <> 0 THEN RAISE EXCEPTION '175t-02: counted % registers that must not count', n; END IF;
  UPDATE app.attendance_session SET submitted_at = now() WHERE tenant_id = t AND attendance_date = CURRENT_DATE - 5;
  SELECT * INTO r FROM app.fn_attendance_exam_eligibility(t, s, en);
  IF r.attendance_percentage IS DISTINCT FROM 0 OR r.eligible THEN RAISE EXCEPTION '175t-03: a held register with no present mark is 0 and short'; END IF;

  -- A later minimum may stand next to today's.
  INSERT INTO app.attendance_threshold_policy (tenant_id, attendance_threshold_policy_id, institution_id, minimum_attendance_percentage, effective_from, is_active, created_by, updated_by)
  VALUES (t, gen_random_uuid(), s, 80, CURRENT_DATE + 10, true, u1, u1);
  SELECT threshold_percentage INTO n FROM app.fn_attendance_exam_eligibility(t, s, en);
  IF n <> 75 THEN RAISE EXCEPTION '175t-04: the later minimum must not count today'; END IF;
  BEGIN
    INSERT INTO app.attendance_threshold_policy (tenant_id, attendance_threshold_policy_id, institution_id, minimum_attendance_percentage, effective_from, is_active, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, 81, CURRENT_DATE + 10, true, u1, u1);
    RAISE EXCEPTION '175t-05: two minimums from one day must be refused';
  EXCEPTION WHEN unique_violation THEN NULL;
  END;
  IF EXISTS (SELECT 1 FROM ref.setting_definition WHERE setting_key IN ('attendance.minimum_overall_percent','attendance.minimum_subject_percent','attendance.formula') AND is_overridable) THEN
    RAISE EXCEPTION '175t-06: the unused minimum settings must stay closed';
  END IF;

  -- Substitutes.
  BEGIN
    INSERT INTO app.substitute_assignment (tenant_id, substitute_assignment_id, institution_id, subject_allocation_id, substitute_staff_assignment_id, start_date, end_date, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, al, a1, CURRENT_DATE, CURRENT_DATE, u1, u1);
    RAISE EXCEPTION '175t-07: the original teacher must be refused';
  EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE '%SUBSTITUTE_IS_ORIGINAL_TEACHER%' THEN RAISE; END IF;
  END;
  BEGIN
    INSERT INTO app.substitute_assignment (tenant_id, substitute_assignment_id, institution_id, subject_allocation_id, section_id, substitute_staff_assignment_id, start_date, end_date, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, al, sec, a2, CURRENT_DATE, CURRENT_DATE, u1, u1);
    RAISE EXCEPTION '175t-08: a cover is for a subject or a register, not both';
  EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE '%ck_substitute_assignment_target%' THEN RAISE; END IF;
  END;
  INSERT INTO app.substitute_assignment (tenant_id, substitute_assignment_id, institution_id, subject_allocation_id, substitute_staff_assignment_id, start_date, end_date, created_by, updated_by)
  VALUES (t, cov, s, al, a2, CURRENT_DATE, CURRENT_DATE + 2, u1, u1);
  INSERT INTO app.substitute_assignment (tenant_id, substitute_assignment_id, institution_id, section_id, substitute_staff_assignment_id, start_date, end_date, created_by, updated_by)
  VALUES (t, cov2, s, sec, a2, CURRENT_DATE - 1, CURRENT_DATE + 2, u1, u1);
  BEGIN
    INSERT INTO app.substitute_assignment (tenant_id, substitute_assignment_id, institution_id, subject_allocation_id, substitute_staff_assignment_id, start_date, end_date, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, al, a2, CURRENT_DATE + 2, CURRENT_DATE + 3, u1, u1);
    RAISE EXCEPTION '175t-09: two covers on one day must be refused';
  EXCEPTION WHEN exclusion_violation THEN NULL;
  END;

  -- The register: the substitute may mark the class teacher's daily register on covered days only.
  INSERT INTO app.attendance_session (tenant_id, attendance_session_id, institution_id, section_id, session_kind, attendance_date, academic_year, marked_by_user_id, marked_as, substitute_assignment_id, held_status, created_by, updated_by)
  VALUES (t, reg, s, sec, 'DAILY', CURRENT_DATE, extract(year FROM y0)::smallint, u2, 'SUBSTITUTE', cov2, 'HELD', u2, u2);
  BEGIN
    INSERT INTO app.attendance_session (tenant_id, attendance_session_id, institution_id, section_id, session_kind, attendance_date, academic_year, marked_by_user_id, marked_as, substitute_assignment_id, held_status, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, sec, 'DAILY', CURRENT_DATE - 3, extract(year FROM y0)::smallint, u2, 'SUBSTITUTE', cov2, 'HELD', u2, u2);
    RAISE EXCEPTION '175t-10: a day outside the cover must be refused';
  EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE '%ATTENDANCE_SCHOOL_HALF_SCOPE_INVALID%' THEN RAISE; END IF;
  END;
  UPDATE app.substitute_assignment SET ended_at = now(), ended_by = u1 WHERE tenant_id = t AND substitute_assignment_id = cov2;
  -- What was opened can still be sent; nothing new can be opened.
  UPDATE app.attendance_session SET submitted_at = now() WHERE tenant_id = t AND attendance_session_id = reg;
  BEGIN
    INSERT INTO app.attendance_session (tenant_id, attendance_session_id, institution_id, section_id, session_kind, attendance_date, academic_year, marked_by_user_id, marked_as, substitute_assignment_id, held_status, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, sec, 'DAILY', CURRENT_DATE - 1, extract(year FROM y0)::smallint, u2, 'SUBSTITUTE', cov2, 'HELD', u2, u2);
    RAISE EXCEPTION '175t-11: an ended cover must be refused';
  EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE '%ATTENDANCE_SCHOOL_HALF_SCOPE_INVALID%' THEN RAISE; END IF;
  END;
  BEGIN
    UPDATE app.substitute_assignment SET ended_at = NULL, ended_by = NULL WHERE tenant_id = t AND substitute_assignment_id = cov2;
    RAISE EXCEPTION '175t-12: an ended cover must stay ended';
  EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE '%SUBSTITUTE_ALREADY_ENDED%' THEN RAISE; END IF;
  END;
END;
$t$;
ROLLBACK;
