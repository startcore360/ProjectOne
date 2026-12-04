BEGIN;
-- Minimal fixture, rolled back at the end.
INSERT INTO app.tenant_local (tenant_id, tenant_type)
VALUES ('00000000-0000-0000-0000-000000012800', 'UNIVERSITY_GROUP');
INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, created_by, updated_by) VALUES
 ('00000000-0000-0000-0000-000000012800', '00000000-0000-0000-0000-000000012801', 'SCHOOL', 'T128S', 'Test School', '00000000-0000-0000-0000-000000012899', '00000000-0000-0000-0000-000000012899'),
 ('00000000-0000-0000-0000-000000012800', '00000000-0000-0000-0000-000000012802', 'COLLEGE', 'T128C', 'Test College', '00000000-0000-0000-0000-000000012899', '00000000-0000-0000-0000-000000012899');
INSERT INTO app.academic_session (tenant_id, academic_session_id, institution_id, session_label, start_date, end_date, academic_year, created_by, updated_by) VALUES
 ('00000000-0000-0000-0000-000000012800', '00000000-0000-0000-0000-000000012811', '00000000-0000-0000-0000-000000012801', '2027-28', '2027-06-01', '2028-04-30', 2027, '00000000-0000-0000-0000-000000012899', '00000000-0000-0000-0000-000000012899'),
 ('00000000-0000-0000-0000-000000012800', '00000000-0000-0000-0000-000000012812', '00000000-0000-0000-0000-000000012802', '2027-28', '2027-06-01', '2028-04-30', 2027, '00000000-0000-0000-0000-000000012899', '00000000-0000-0000-0000-000000012899');
INSERT INTO app.school_class (tenant_id, class_id, institution_id, class_name, created_by, updated_by) VALUES
 ('00000000-0000-0000-0000-000000012800', '00000000-0000-0000-0000-000000012821', '00000000-0000-0000-0000-000000012801', '5', '00000000-0000-0000-0000-000000012899', '00000000-0000-0000-0000-000000012899');
INSERT INTO app.department (tenant_id, department_id, institution_id, department_code, department_name, created_by, updated_by) VALUES
 ('00000000-0000-0000-0000-000000012800', '00000000-0000-0000-0000-000000012831', '00000000-0000-0000-0000-000000012802', 'SCI', 'Science', '00000000-0000-0000-0000-000000012899', '00000000-0000-0000-0000-000000012899');
INSERT INTO app.program (tenant_id, program_id, institution_id, department_id, program_code, program_name, duration_years, created_by, updated_by) VALUES
 ('00000000-0000-0000-0000-000000012800', '00000000-0000-0000-0000-000000012841', '00000000-0000-0000-0000-000000012802', '00000000-0000-0000-0000-000000012831', 'BSC', 'Bachelor of Science', 3, '00000000-0000-0000-0000-000000012899', '00000000-0000-0000-0000-000000012899');

DO $$
DECLARE
    t       constant uuid := '00000000-0000-0000-0000-000000012800';
    school  constant uuid := '00000000-0000-0000-0000-000000012801';
    college constant uuid := '00000000-0000-0000-0000-000000012802';
    s_sess  constant uuid := '00000000-0000-0000-0000-000000012811';
    c_sess  constant uuid := '00000000-0000-0000-0000-000000012812';
    cls     constant uuid := '00000000-0000-0000-0000-000000012821';
    prg     constant uuid := '00000000-0000-0000-0000-000000012841';
    ins     constant text := 'INSERT INTO app.admission_cycle(tenant_id,id,institution_id,academic_year_id,program_id,class_id,cycle_name,start_date,end_date,total_seats,created_by,updated_by) VALUES($1,gen_random_uuid(),$2,$3,$4,$5,''Intake'',DATE ''2027-01-01'',DATE ''2027-02-01'',10,$1,$1)';
BEGIN
    EXECUTE ins USING t, school, s_sess, NULL::uuid, cls;      -- school by class
    EXECUTE ins USING t, college, c_sess, prg, NULL::uuid;     -- college by program

    BEGIN
        EXECUTE ins USING t, school, s_sess, NULL::uuid, NULL::uuid;
        RAISE EXCEPTION 'ADM_CLASS-01: a cycle with neither program nor class was accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        EXECUTE ins USING t, school, s_sess, prg, cls;
        RAISE EXCEPTION 'ADM_CLASS-02: a cycle with both program and class was accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        EXECUTE ins USING t, college, c_sess, NULL::uuid, cls;
        RAISE EXCEPTION 'ADM_CLASS-03: a college cycle accepted a school class';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        EXECUTE ins USING t, school, s_sess, prg, NULL::uuid;
        RAISE EXCEPTION 'ADM_CLASS-04: a school cycle accepted a college program';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;

    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='admission_cycle' AND policyname='p_institution') THEN
        RAISE EXCEPTION 'ADM_CLASS-05: institution scope policy is missing';
    END IF;
END $$;
ROLLBACK;
