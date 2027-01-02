-- 172: exam patterns on papers, part marks, university exams, outside marks. Leaves no rows.
BEGIN;
DO $t$
DECLARE t uuid := gen_random_uuid(); s uuid := gen_random_uuid(); u uuid := gen_random_uuid(); y uuid := gen_random_uuid();
  c uuid := gen_random_uuid(); sub uuid := gen_random_uuid(); co uuid := gen_random_uuid(); st uuid := gen_random_uuid();
  gs uuid := gen_random_uuid(); r uuid := gen_random_uuid(); p1 uuid := gen_random_uuid(); p2 uuid := gen_random_uuid();
  k1 uuid := gen_random_uuid(); k2 uuid := gen_random_uuid(); cy uuid := gen_random_uuid(); es uuid := gen_random_uuid(); m uuid := gen_random_uuid();
BEGIN
  PERFORM set_config('app.tenant_id', t::text, true), set_config('app.institution_scope', 'ALL', true);
  IF (SELECT count(*) FROM pg_policies WHERE schemaname='app' AND tablename='exam_mark_component' AND policyname IN ('p_tenant','p_institution')) <> 2 THEN
    RAISE EXCEPTION '172t-01: tenant and institution policies required';
  END IF;
  INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES (t, 'STANDALONE_SCHOOL');
  INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, email, status, created_by, updated_by)
  VALUES (t, u, 'STAFF', 'Tester', 'exam172@example.test', 'ACTIVE', u, u);
  INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, status, created_by, updated_by)
  VALUES (t, s, 'SCHOOL', 'SCH172', 'School', 'DRAFT', u, u);
  INSERT INTO app.academic_session (tenant_id, academic_session_id, institution_id, session_label, start_date, end_date, academic_year, status, created_by, updated_by)
  VALUES (t, y, s, '2024-25', '2024-06-01', '2025-04-30', 2024, 'PLANNED', u, u);
  INSERT INTO app.school_class (tenant_id, class_id, institution_id, display_order, class_name, created_by, updated_by) VALUES (t, c, s, 8, 'Class 8', u, u);
  INSERT INTO app.subject (tenant_id, subject_id, institution_id, subject_code, subject_name, created_by, updated_by) VALUES (t, sub, s, 'MAT', 'Maths', u, u);
  INSERT INTO app.course_offering (tenant_id, course_offering_id, institution_id, academic_session_id, class_id, subject_id, created_by, updated_by) VALUES (t, co, s, y, c, sub, u, u);
  INSERT INTO app.student_profile (tenant_id, student_profile_id, institution_id, student_code, full_name, created_by, updated_by) VALUES (t, st, s, 'S1', 'One', u, u);
  INSERT INTO app.grading_scheme_version (tenant_id, grading_scheme_version_id, institution_id, scheme_name, version_no, effective_from, status, created_by, updated_by)
  VALUES (t, gs, s, 'Scheme', 1, '2024-06-01', 'DRAFT', u, u);
  INSERT INTO app.exam_rule (tenant_id, exam_rule_id, institution_id, rule_name, internal_min_percent, internal_max_percent, grading_scheme_version_id, effective_from, status, created_by, updated_by)
  VALUES (t, r, s, 'Rule', 20, 50, gs, '2024-06-01', 'ACTIVE', u, u);
  INSERT INTO app.exam_pattern (tenant_id, exam_pattern_id, institution_id, exam_rule_id, pattern_name, grading_scheme_version_id, created_by, updated_by)
  VALUES (t, p1, s, r, 'Pattern 1', gs, u, u), (t, p2, s, r, 'Pattern 2', gs, u, u);
  INSERT INTO app.exam_pattern_component (tenant_id, component_id, institution_id, exam_pattern_id, component_name, is_internal, max_marks, pass_marks, created_by, updated_by)
  VALUES (t, k1, s, p1, 'Internal', true, 40, 16, u, u), (t, k2, s, p2, 'Other', true, 40, 16, u, u);
  -- A cycle made before 172 needs nothing new.
  INSERT INTO app.exam_cycle (tenant_id, exam_cycle_id, institution_id, academic_session_id, cycle_name, cycle_type, start_date, end_date, created_by, updated_by)
  VALUES (t, cy, s, y, 'Term 1', 'INTERNAL', '2024-08-01', '2024-08-31', u, u);
  BEGIN
    INSERT INTO app.exam_cycle (tenant_id, exam_cycle_id, institution_id, academic_session_id, cycle_name, cycle_type, start_date, end_date, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, y, 'Uni', 'UNIVERSITY', '2024-08-01', '2024-08-31', u, u);
    RAISE EXCEPTION '172t-02: a university exam without the Controller must be refused';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  INSERT INTO app.exam_schedule (tenant_id, exam_schedule_id, exam_cycle_id, course_offering_id, exam_date, start_time, end_time, max_marks, pass_marks, exam_pattern_id, created_by, updated_by)
  VALUES (t, es, cy, co, '2024-08-05', '10:00', '12:00', 100, 40, p1, u, u);
  INSERT INTO app.exam_mark (tenant_id, exam_mark_id, exam_schedule_id, student_profile_id, marks_obtained, course_teacher_user_id, created_by, updated_by)
  VALUES (t, m, es, st, 30, u, u, u);
  INSERT INTO app.exam_mark_component (tenant_id, exam_mark_component_id, institution_id, exam_mark_id, component_id, marks_obtained, created_by, updated_by)
  VALUES (t, gen_random_uuid(), s, m, k1, 30, u, u);
  BEGIN
    UPDATE app.exam_mark_component SET marks_obtained = 41 WHERE tenant_id = t AND exam_mark_id = m;
    RAISE EXCEPTION '172t-03: marks above the part maximum must be refused';
  EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE '%EXAM_PART_ABOVE_MAXIMUM%' THEN RAISE; END IF;
  END;
  BEGIN
    INSERT INTO app.exam_mark_component (tenant_id, exam_mark_component_id, institution_id, exam_mark_id, component_id, marks_obtained, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, m, k2, 10, u, u);
    RAISE EXCEPTION '172t-04: a part of another pattern must be refused';
  EXCEPTION WHEN check_violation THEN IF SQLERRM NOT LIKE '%EXAM_PART_NOT_IN_PATTERN%' THEN RAISE; END IF;
  END;
END;
$t$;
ROLLBACK;
