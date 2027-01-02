-- 178: reason, result and fixed list of a scholarship. Leaves no rows.
BEGIN;
-- Fixture rows are written with triggers and FK checks off; the guard is then tested as an ALWAYS trigger (undone by the ROLLBACK).
SET LOCAL session_replication_role = replica;
CREATE TEMP TABLE t178 ON COMMIT DROP AS
  SELECT gen_random_uuid() AS t, gen_random_uuid() AS i, gen_random_uuid() AS a, gen_random_uuid() AS list, gen_random_uuid() AS award, gen_random_uuid() AS e;
INSERT INTO app.scholarship_award_list (tenant_id, list_id, institution_id, scholarship_scheme_id, created_by, updated_by)
  SELECT t, list, i, gen_random_uuid(), a, a FROM t178;
INSERT INTO app.scholarship_award (tenant_id, scholarship_award_id, institution_id, list_id, enrollment_id, computed_amount, pick_reason, created_by, updated_by)
  SELECT t, award, i, list, e, 100, 'Good marks', a, a FROM t178;
DO $$
DECLARE x record;
BEGIN
  SELECT * INTO x FROM t178;
  BEGIN
    UPDATE app.scholarship_award SET pick_reason = '  ' WHERE tenant_id = x.t;
    RAISE EXCEPTION '178t-01: a blank reason must be refused';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    UPDATE app.scholarship_award SET applied_amount = 100.01 WHERE tenant_id = x.t;
    RAISE EXCEPTION '178t-02: more than the award must be refused';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    UPDATE app.scholarship_award SET applied_amount = 60 WHERE tenant_id = x.t;
    RAISE EXCEPTION '178t-03: an unused part needs a reason';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
END $$;
ALTER TABLE app.scholarship_award ENABLE ALWAYS TRIGGER trg_award_guard;
DO $$
DECLARE x record; n integer;
BEGIN
  SELECT * INTO x FROM t178;
  UPDATE app.scholarship_award SET pick_reason = 'Sports' WHERE tenant_id = x.t;
  GET DIAGNOSTICS n = ROW_COUNT;
  IF n <> 1 THEN RAISE EXCEPTION '178t-04: a draft list can be changed'; END IF;
  UPDATE app.scholarship_award_list SET status = 'PENDING_APPROVAL', approval_request_id = gen_random_uuid() WHERE tenant_id = x.t;
  BEGIN
    UPDATE app.scholarship_award SET computed_amount = 900 WHERE tenant_id = x.t;
    RAISE EXCEPTION '178t-05: a sent list must be fixed';
  EXCEPTION WHEN object_not_in_prerequisite_state THEN NULL;
  END;
  BEGIN
    DELETE FROM app.scholarship_award WHERE tenant_id = x.t;
    RAISE EXCEPTION '178t-06: a student of a sent list must stay';
  EXCEPTION WHEN object_not_in_prerequisite_state THEN NULL;
  END;
  UPDATE app.scholarship_award SET applied_amount = 60, unused_reason = 'ALL_PAID' WHERE tenant_id = x.t;
  BEGIN
    UPDATE app.scholarship_award SET applied_amount = 100, unused_reason = NULL WHERE tenant_id = x.t;
    RAISE EXCEPTION '178t-07: the result is written once';
  EXCEPTION WHEN object_not_in_prerequisite_state THEN NULL;
  END;
END $$;
ROLLBACK;
