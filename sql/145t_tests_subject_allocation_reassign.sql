-- 145 tests: one ACTIVE allocation per teacher, offering and section; an ENDED one no longer blocks re-allocation.
-- Rows are written with foreign-key triggers off (session_replication_role=replica, superuser only, local to this
-- transaction) so the test needs no tenant/staff/offering fixtures; unique indexes and CHECKs still apply.
-- Everything is rolled back.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL session_replication_role = replica;
DO $$
DECLARE
  t uuid := gen_random_uuid(); inst uuid := gen_random_uuid(); offering uuid := gen_random_uuid();
  sec uuid := gen_random_uuid(); teacher uuid := gen_random_uuid(); actor uuid := gen_random_uuid();
  idx text;
BEGIN
  SELECT pg_get_indexdef('app.ux_subject_allocation_1'::regclass) INTO idx;
  IF idx NOT LIKE 'CREATE UNIQUE INDEX%' OR idx NOT LIKE '%NULLS NOT DISTINCT%' OR idx NOT LIKE '%status = ''ACTIVE''%' THEN
    RAISE EXCEPTION '145-01 FAIL index must be unique, NULLS NOT DISTINCT and limited to ACTIVE rows: %', idx;
  END IF;

  INSERT INTO app.subject_allocation (tenant_id, subject_allocation_id, institution_id, course_offering_id, section_id,
    staff_assignment_id, status, created_by, updated_by)
  VALUES (t, gen_random_uuid(), inst, offering, sec, teacher, 'ACTIVE', actor, actor);

  BEGIN
    INSERT INTO app.subject_allocation (tenant_id, subject_allocation_id, institution_id, course_offering_id, section_id,
      staff_assignment_id, status, created_by, updated_by)
    VALUES (t, gen_random_uuid(), inst, offering, sec, teacher, 'ACTIVE', actor, actor);
    RAISE EXCEPTION '145-02 FAIL two ACTIVE allocations of the same teacher, subject and section were accepted';
  EXCEPTION WHEN unique_violation THEN NULL;
  END;

  UPDATE app.subject_allocation SET status = 'ENDED' WHERE tenant_id = t;
  INSERT INTO app.subject_allocation (tenant_id, subject_allocation_id, institution_id, course_offering_id, section_id,
    staff_assignment_id, status, created_by, updated_by)
  VALUES (t, gen_random_uuid(), inst, offering, sec, teacher, 'ACTIVE', actor, actor);  -- 145-03: must succeed

  -- a second ended row for the same teacher is history too
  UPDATE app.subject_allocation SET status = 'ENDED' WHERE tenant_id = t AND status = 'ACTIVE';
  IF (SELECT count(*) FROM app.subject_allocation WHERE tenant_id = t AND status = 'ENDED') <> 2 THEN
    RAISE EXCEPTION '145-04 FAIL two ended allocations of the same teacher must be allowed';
  END IF;

  RAISE NOTICE 'SUMMARY | 145 | 4 checks passed';
END $$;
ROLLBACK;
