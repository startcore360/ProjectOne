-- 170: homework status link, one published syllabus per subject and year, group members of the same year. Leaves no rows.
BEGIN;
DO $t$
DECLARE t uuid := gen_random_uuid(); s uuid := gen_random_uuid(); u uuid := gen_random_uuid();
  y1 uuid := gen_random_uuid(); y2 uuid := gen_random_uuid(); c uuid := gen_random_uuid(); sub uuid := gen_random_uuid();
  sec1 uuid := gen_random_uuid(); sec2 uuid := gen_random_uuid(); st uuid := gen_random_uuid(); st2 uuid := gen_random_uuid();
  e1 uuid := gen_random_uuid(); e2 uuid := gen_random_uuid(); co uuid := gen_random_uuid(); g uuid := gen_random_uuid();
BEGIN
  PERFORM set_config('app.tenant_id', t::text, true), set_config('app.institution_scope', 'ALL', true);
  INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES (t, 'STANDALONE_SCHOOL');
  INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, email, status, created_by, updated_by)
  VALUES (t, u, 'STAFF', 'Tester', 'learning170@example.test', 'ACTIVE', u, u);
  INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, status, created_by, updated_by)
  VALUES (t, s, 'SCHOOL', 'SCH170', 'School', 'DRAFT', u, u);
  INSERT INTO app.academic_session (tenant_id, academic_session_id, institution_id, session_label, start_date, end_date, academic_year, status, created_by, updated_by)
  VALUES (t, y1, s, '2024-25', '2024-06-01', '2025-04-30', 2024, 'PLANNED', u, u), (t, y2, s, '2025-26', '2025-06-01', '2026-04-30', 2025, 'PLANNED', u, u);
  INSERT INTO app.school_class (tenant_id, class_id, institution_id, display_order, class_name, created_by, updated_by) VALUES (t, c, s, 8, 'Class 8', u, u);
  INSERT INTO app.section (tenant_id, section_id, institution_id, academic_session_id, class_id, section_name, created_by, updated_by)
  VALUES (t, sec1, s, y1, c, 'A', u, u), (t, sec2, s, y2, c, 'A', u, u);
  INSERT INTO app.subject (tenant_id, subject_id, institution_id, subject_code, subject_name, created_by, updated_by) VALUES (t, sub, s, 'MAT', 'Maths', u, u);
  INSERT INTO app.course_offering (tenant_id, course_offering_id, institution_id, academic_session_id, class_id, subject_id, created_by, updated_by) VALUES (t, co, s, y1, c, sub, u, u);
  INSERT INTO app.student_profile (tenant_id, student_profile_id, institution_id, student_code, full_name, created_by, updated_by)
  VALUES (t, st, s, 'S1', 'One', u, u), (t, st2, s, 'S2', 'Two', u, u);
  INSERT INTO app.student_enrollment (tenant_id, enrollment_id, student_profile_id, institution_id, academic_session_id, section_id, started_on, created_by, updated_by)
  VALUES (t, e1, st, s, y1, sec1, '2024-06-01', u, u), (t, e2, st2, s, y2, sec2, '2025-06-01', u, u);

  BEGIN
    INSERT INTO app.homework_status (tenant_id, homework_status_id, institution_id, assignment_id, enrollment_id, status, marked_by, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, gen_random_uuid(), e1, 'COMPLETED', u, u, u);
    RAISE EXCEPTION '170t-01: a homework status without homework must be refused';
  EXCEPTION WHEN foreign_key_violation THEN NULL;
  END;

  INSERT INTO app.syllabus (tenant_id, syllabus_id, institution_id, subject_id, version_no, content_text, status, created_by, updated_by)
  VALUES (t, gen_random_uuid(), s, sub, 1, 'v1', 'PUBLISHED', u, u), (t, gen_random_uuid(), s, sub, 2, 'v2', 'DRAFT', u, u);
  BEGIN
    UPDATE app.syllabus SET status = 'PUBLISHED' WHERE tenant_id = t AND version_no = 2;
    RAISE EXCEPTION '170t-02: a second published syllabus must be refused';
  EXCEPTION WHEN unique_violation THEN NULL;
  END;
  UPDATE app.syllabus SET status = 'SUPERSEDED' WHERE tenant_id = t AND version_no = 1;
  UPDATE app.syllabus SET status = 'PUBLISHED' WHERE tenant_id = t AND version_no = 2;

  INSERT INTO app.subject_group (tenant_id, subject_group_id, institution_id, course_offering_id, group_name, created_by, updated_by) VALUES (t, g, s, co, 'Group', u, u);
  INSERT INTO app.subject_group_member (tenant_id, subject_group_member_id, institution_id, subject_group_id, enrollment_id, created_by, updated_by)
  VALUES (t, gen_random_uuid(), s, g, e1, u, u);
  BEGIN
    INSERT INTO app.subject_group_member (tenant_id, subject_group_member_id, institution_id, subject_group_id, enrollment_id, created_by, updated_by)
    VALUES (t, gen_random_uuid(), s, g, e2, u, u);
    RAISE EXCEPTION '170t-03: a student of another year must be refused';
  EXCEPTION WHEN check_violation THEN
    IF SQLERRM NOT LIKE '%SUBJECT_GROUP_SESSION_MISMATCH%' THEN RAISE; END IF;
  END;
END;
$t$;
ROLLBACK;
