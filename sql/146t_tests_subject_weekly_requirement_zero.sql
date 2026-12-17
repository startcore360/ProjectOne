-- 146 tests: 0 periods is accepted (teacher left out), 41 and -1 are still refused.
-- Foreign-key triggers are off for this transaction (session_replication_role=replica, superuser only) so no
-- tenant/allocation fixtures are needed; CHECK constraints still apply. Everything is rolled back.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL session_replication_role = replica;
DO $$
DECLARE
  t uuid := gen_random_uuid(); inst uuid := gen_random_uuid(); sess uuid := gen_random_uuid(); actor uuid := gen_random_uuid();
BEGIN
  INSERT INTO app.subject_weekly_requirement (tenant_id, requirement_id, institution_id, academic_session_id,
    subject_allocation_id, periods_per_week, created_by, updated_by)
  VALUES (t, gen_random_uuid(), inst, sess, gen_random_uuid(), 0, actor, actor);  -- 146-01: 0 must be accepted

  BEGIN
    INSERT INTO app.subject_weekly_requirement (tenant_id, requirement_id, institution_id, academic_session_id,
      subject_allocation_id, periods_per_week, created_by, updated_by)
    VALUES (t, gen_random_uuid(), inst, sess, gen_random_uuid(), 41, actor, actor);
    RAISE EXCEPTION '146-02 FAIL 41 periods a week was accepted';
  EXCEPTION WHEN check_violation THEN NULL;
  END;

  BEGIN
    INSERT INTO app.subject_weekly_requirement (tenant_id, requirement_id, institution_id, academic_session_id,
      subject_allocation_id, periods_per_week, created_by, updated_by)
    VALUES (t, gen_random_uuid(), inst, sess, gen_random_uuid(), -1, actor, actor);
    RAISE EXCEPTION '146-03 FAIL a negative number of periods was accepted';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  RAISE NOTICE '146 tests passed';
END $$;
ROLLBACK;
