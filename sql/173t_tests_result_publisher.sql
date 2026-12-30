-- 173: who publishes results per college, and the standalone college grants. Leaves no rows.
BEGIN;
-- The small test database holds only part of the action list; these two are needed below (undone at the end).
INSERT INTO ref.action_catalog VALUES ('MARKS_APPROVE_PRINCIPAL',70,'Exams',1,'Approve or reject results',true,NULL,NULL) ON CONFLICT DO NOTHING;
INSERT INTO ref.action_catalog VALUES ('RESULT_WITHDRAW_APPROVE',76,'Results',1,'Approve a College Admin''s result withdrawal',true,NULL,NULL) ON CONFLICT DO NOTHING;
DO $t$
DECLARE uni uuid := gen_random_uuid(); solo uuid := gen_random_uuid(); u uuid := gen_random_uuid(); m uuid := gen_random_uuid();
  col uuid := gen_random_uuid(); ext uuid := gen_random_uuid(); sch uuid := gen_random_uuid(); t uuid; r uuid; code text; n int;
  inst uuid; basis text; allowed text; got text;
  y uuid; d uuid; pr uuid; py uuid; se uuid; su uuid; co uuid; cy uuid; es uuid; st uuid;
BEGIN
  PERFORM set_config('app.institution_scope', 'ALL', true);
  INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES (uni, 'UNIVERSITY_GROUP'), (solo, 'STANDALONE_COLLEGE');
  FOREACH t IN ARRAY ARRAY[uni, solo] LOOP
    PERFORM set_config('app.tenant_id', t::text, true);
    INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, email, status, created_by, updated_by)
    VALUES (t, u, 'STAFF', 'Tester', 'pub173@example.test', 'ACTIVE', u, u), (t, m, 'STAFF', 'Owner', 'own173@example.test', 'ACTIVE', u, u);
  END LOOP;

  -- 1. The choice: College Admin unless chosen otherwise; staff leave's mark no longer decides it.
  PERFORM set_config('app.tenant_id', uni::text, true);
  INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, external_university_mode, under_university, status, created_by, updated_by)
  VALUES (uni, col, 'COLLEGE', 'COL173', 'College', false, true, 'DRAFT', u, u), (uni, ext, 'COLLEGE', 'EXT173', 'Outside college', true, false, 'DRAFT', u, u),
         (uni, sch, 'SCHOOL', 'SCH173', 'School', false, false, 'DRAFT', u, u);
  IF (SELECT count(*) FROM app.institution WHERE tenant_id = uni AND result_publisher = 'COLLEGE_ADMIN') <> 3 THEN
    RAISE EXCEPTION '173t-01: the College Admin must be the default';
  END IF;
  BEGIN
    UPDATE app.institution SET result_publisher = 'CONTROLLER' WHERE tenant_id = uni AND institution_id = sch;
    RAISE EXCEPTION '173t-02: a school cannot choose the Controller';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    UPDATE app.institution SET result_publisher = 'REGISTRAR' WHERE tenant_id = uni AND institution_id = col;
    RAISE EXCEPTION '173t-03: an unknown publisher must be refused';
  EXCEPTION WHEN check_violation THEN NULL;
  END;

  -- 2. The gate, on an exam with one approved mark: (college, choice) -> the only basis allowed.
  FOR inst, code, allowed IN SELECT * FROM (VALUES (col, 'COLLEGE_ADMIN', 'COLLEGE_ADMIN'), (col, 'CONTROLLER', 'CONTROLLER'),
                                                   (ext, 'CONTROLLER', 'COLLEGE_ADMIN')) v(a, b, c) LOOP
    UPDATE app.institution SET result_publisher = code WHERE tenant_id = uni AND institution_id = inst;
    SELECT exam_cycle_id INTO cy FROM app.exam_cycle WHERE tenant_id = uni AND institution_id = inst;
    IF cy IS NULL THEN
      y := gen_random_uuid(); d := gen_random_uuid(); pr := gen_random_uuid(); py := gen_random_uuid(); se := gen_random_uuid();
      su := gen_random_uuid(); co := gen_random_uuid(); cy := gen_random_uuid(); es := gen_random_uuid(); st := gen_random_uuid();
      INSERT INTO app.academic_session (tenant_id, academic_session_id, institution_id, session_label, start_date, end_date, academic_year, status, created_by, updated_by)
      VALUES (uni, y, inst, '2024-25', '2024-06-01', '2025-04-30', 2024, 'PLANNED', u, u);
      INSERT INTO app.department (tenant_id, department_id, institution_id, department_code, department_name, created_by, updated_by) VALUES (uni, d, inst, 'PHY', 'Physics', u, u);
      INSERT INTO app.program (tenant_id, program_id, institution_id, department_id, program_code, program_name, duration_years, created_by, updated_by) VALUES (uni, pr, inst, d, 'BSC', 'BSc', 3, u, u);
      INSERT INTO app.program_year (tenant_id, program_year_id, institution_id, program_id, year_number, label, created_by, updated_by) VALUES (uni, py, inst, pr, 1, 'Year 1', u, u);
      INSERT INTO app.semester (tenant_id, semester_id, institution_id, program_year_id, semester_number, label, created_by, updated_by) VALUES (uni, se, inst, py, 1, 'Semester 1', u, u);
      INSERT INTO app.subject (tenant_id, subject_id, institution_id, subject_code, subject_name, created_by, updated_by) VALUES (uni, su, inst, 'OPT', 'Optics', u, u);
      INSERT INTO app.course_offering (tenant_id, course_offering_id, institution_id, academic_session_id, semester_id, subject_id, created_by, updated_by) VALUES (uni, co, inst, y, se, su, u, u);
      INSERT INTO app.exam_cycle (tenant_id, exam_cycle_id, institution_id, academic_session_id, semester_id, cycle_name, cycle_type, start_date, end_date, created_by, updated_by)
      VALUES (uni, cy, inst, y, se, 'Mid term', 'MID_TERM', '2024-08-01', '2024-08-31', u, u);
      INSERT INTO app.exam_schedule (tenant_id, exam_schedule_id, exam_cycle_id, course_offering_id, exam_date, start_time, end_time, max_marks, pass_marks, created_by, updated_by)
      VALUES (uni, es, cy, co, '2024-08-05', '10:00', '12:00', 100, 35, u, u);
      INSERT INTO app.student_profile (tenant_id, student_profile_id, institution_id, student_code, full_name, created_by, updated_by) VALUES (uni, st, inst, left(inst::text, 8), 'One', u, u);
      INSERT INTO app.exam_mark (tenant_id, exam_mark_id, exam_schedule_id, student_profile_id, marks_obtained, course_teacher_user_id, status, created_by, updated_by)
      VALUES (uni, gen_random_uuid(), es, st, 60, u, 'APPROVED', u, u);
    END IF;
    FOREACH basis IN ARRAY ARRAY['COLLEGE_ADMIN', 'CONTROLLER'] LOOP
      BEGIN
        INSERT INTO app.result_publication (tenant_id, result_publication_id, institution_id, exam_cycle_id, published_by_user_id, published_active_role, publisher_basis, created_by, updated_by)
        VALUES (uni, gen_random_uuid(), inst, cy, u, basis, basis, u, u);
        RAISE EXCEPTION 'PUBLISHED_173'; -- undoes the row, so the next one is not a duplicate
      EXCEPTION WHEN OTHERS THEN
        got := CASE WHEN SQLERRM = 'PUBLISHED_173' THEN 'OK' WHEN SQLERRM LIKE 'WRONG_PUBLISHER_FOR_MODE%' THEN 'REFUSED' ELSE SQLERRM END;
      END;
      IF got <> (CASE WHEN basis = allowed THEN 'OK' ELSE 'REFUSED' END) THEN
        RAISE EXCEPTION '173t-04: choice % published as % gave: %', code, basis, got;
      END IF;
    END LOOP;
  END LOOP;

  -- 3. Standalone college: both posts get both rights on assignment; a university's Management gets neither.
  FOREACH t IN ARRAY ARRAY[uni, solo] LOOP
    PERFORM set_config('app.tenant_id', t::text, true);
    FOREACH code IN ARRAY ARRAY['MANAGEMENT', 'GOVERNING_BODY_APPROVER'] LOOP
      r := gen_random_uuid();
      INSERT INTO app.role_definition (tenant_id, role_definition_id, role_code, role_name, role_origin, role_level, status, created_by, updated_by)
      VALUES (t, r, code, code, 'STANDARD', 'TENANT', 'ACTIVE', u, u);
      INSERT INTO app.user_role_assignment (tenant_id, user_role_assignment_id, user_account_id, role_definition_id, scope_type, status, created_by, updated_by)
      VALUES (t, gen_random_uuid(), CASE code WHEN 'MANAGEMENT' THEN u ELSE m END, r, 'TENANT', 'ACTIVE', u, u);
      SELECT count(*) INTO n FROM app.role_action WHERE tenant_id = t AND role_definition_id = r
         AND action_code IN ('MARKS_APPROVE_PRINCIPAL', 'RESULT_WITHDRAW_APPROVE');
      IF n <> (CASE WHEN t = solo THEN 2 ELSE 0 END) THEN RAISE EXCEPTION '173t-05: % of a % tenant holds % of the two rights', code, CASE WHEN t = solo THEN 'college' ELSE 'university' END, n; END IF;
    END LOOP;
  END LOOP;
END;
$t$;
ROLLBACK;
