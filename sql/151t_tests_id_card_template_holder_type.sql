-- 151 tests: a design defaults to STUDENT, STAFF is accepted, anything else is refused.
-- Foreign-key triggers are off for this transaction (session_replication_role=replica, superuser only) so no
-- tenant/institution fixtures are needed; CHECK constraints still apply. Everything is rolled back.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL session_replication_role = replica;
DO $$
DECLARE
  t uuid := gen_random_uuid(); inst uuid := gen_random_uuid(); actor uuid := gen_random_uuid();
  plain uuid := gen_random_uuid(); kind text;
BEGIN
  INSERT INTO app.id_card_template (tenant_id, id_card_template_id, institution_id, name, layout, created_by, updated_by)
  VALUES (t, plain, inst, 'Student card', 'PORTRAIT', actor, actor);
  SELECT holder_type INTO kind FROM app.id_card_template WHERE tenant_id = t AND id_card_template_id = plain;
  IF kind IS DISTINCT FROM 'STUDENT' THEN RAISE EXCEPTION '151-01 FAIL default holder_type is %', kind; END IF;

  INSERT INTO app.id_card_template (tenant_id, id_card_template_id, institution_id, name, layout, holder_type, created_by, updated_by)
  VALUES (t, gen_random_uuid(), inst, 'Staff card', 'LANDSCAPE', 'STAFF', actor, actor);  -- 151-02: STAFF accepted

  BEGIN
    INSERT INTO app.id_card_template (tenant_id, id_card_template_id, institution_id, name, layout, holder_type, created_by, updated_by)
    VALUES (t, gen_random_uuid(), inst, 'Other card', 'PORTRAIT', 'VISITOR', actor, actor);
    RAISE EXCEPTION '151-03 FAIL an unknown holder_type was accepted';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  RAISE NOTICE '151 tests passed';
END $$;
ROLLBACK;
