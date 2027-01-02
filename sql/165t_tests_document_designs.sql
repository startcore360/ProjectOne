-- 165 tests: an issued card or certificate copies its design, ignores a design sent by the caller, does not follow
-- later edits, and refuses a change of the copy. Foreign keys are off for this transaction (superuser only), so the
-- design trigger is set to fire ALWAYS here. Everything is rolled back.
\set ON_ERROR_STOP on
BEGIN;
ALTER TABLE app.id_card_issuance ENABLE ALWAYS TRIGGER trg_design_snapshot;
ALTER TABLE app.certificate_issuance ENABLE ALWAYS TRIGGER trg_design_snapshot;
SET LOCAL session_replication_role = replica;
DO $$
DECLARE
  t uuid := gen_random_uuid(); inst uuid := gen_random_uuid(); actor uuid := gen_random_uuid(); student uuid := gen_random_uuid();
  tpl uuid := gen_random_uuid(); card uuid := gen_random_uuid(); ctpl uuid := gen_random_uuid(); req uuid := gen_random_uuid();
  cert uuid := gen_random_uuid(); got jsonb;
BEGIN
  INSERT INTO app.id_card_template (tenant_id,id_card_template_id,institution_id,name,layout,fields_config_json,created_by,updated_by)
  VALUES (t,tpl,inst,'Card','LANDSCAPE','{"headerColor":"#111111","ownKey":7}',actor,actor);
  INSERT INTO app.id_card_issuance (tenant_id,id_card_issuance_id,institution_id,student_profile_id,template_id,card_number,
    issue_date,qr_hash,status,created_by,updated_by,design_snapshot_json)
  VALUES (t,card,inst,student,tpl,'EDU-165',current_date,repeat('a',64),'ACTIVE',actor,actor,'{"design":{"forged":true}}');
  SELECT design_snapshot_json INTO got FROM app.id_card_issuance WHERE tenant_id=t AND id_card_issuance_id=card;
  IF got <> '{"layout":"LANDSCAPE","design":{"headerColor":"#111111","ownKey":7}}'::jsonb THEN
    RAISE EXCEPTION '165-01 FAIL card copy is %', got; END IF;

  UPDATE app.id_card_template SET fields_config_json='{"headerColor":"#222222"}' WHERE tenant_id=t AND id_card_template_id=tpl;
  UPDATE app.id_card_issuance SET status='REVOKED' WHERE tenant_id=t AND id_card_issuance_id=card;
  SELECT design_snapshot_json INTO got FROM app.id_card_issuance WHERE tenant_id=t AND id_card_issuance_id=card;
  IF got->'design'->>'headerColor' <> '#111111' THEN RAISE EXCEPTION '165-02 FAIL issued card followed the edit'; END IF;

  BEGIN
    UPDATE app.id_card_issuance SET design_snapshot_json='{}' WHERE tenant_id=t AND id_card_issuance_id=card;
    RAISE EXCEPTION '165-03 FAIL the copy could be changed';
  EXCEPTION WHEN insufficient_privilege THEN NULL;
  END;

  INSERT INTO app.certificate_template (tenant_id,certificate_template_id,institution_id,type,name,template_html,design_json,created_by,updated_by)
  VALUES (t,ctpl,inst,'BONAFIDE','Cert','<!-- placed design -->','{"version":2}',actor,actor);
  INSERT INTO app.certificate_request (tenant_id,certificate_request_id,institution_id,student_id,template_id,reason,status,created_by,updated_by)
  VALUES (t,req,inst,student,ctpl,'Bank','APPROVED',actor,actor);
  INSERT INTO app.certificate_issuance (tenant_id,certificate_issuance_id,institution_id,certificate_request_id,certificate_number,
    verification_code_hash,issued_by_user_id,created_by)
  VALUES (t,cert,inst,req,'CERT-165',repeat('b',64),actor,actor);
  UPDATE app.certificate_template SET design_json='{"version":2,"changed":true}' WHERE tenant_id=t AND certificate_template_id=ctpl;
  SELECT design_snapshot_json INTO got FROM app.certificate_issuance WHERE tenant_id=t AND certificate_issuance_id=cert;
  IF got->'design' <> '{"version":2}'::jsonb THEN RAISE EXCEPTION '165-04 FAIL certificate copy is %', got; END IF;

  BEGIN
    UPDATE app.certificate_template SET design_json='[]' WHERE tenant_id=t AND certificate_template_id=ctpl;
    RAISE EXCEPTION '165-05 FAIL a design that is not an object was accepted';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  RAISE NOTICE '165 tests passed';
END $$;
ROLLBACK;
