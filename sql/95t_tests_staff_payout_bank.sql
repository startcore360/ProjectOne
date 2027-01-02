BEGIN;
DO $$
DECLARE n integer;
BEGIN
  SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace
   WHERE s.nspname='app' AND c.relname IN ('staff_payout_bank_revision','staff_payout_bank_decision')
     AND c.relrowsecurity AND c.relforcerowsecurity;
  IF n<>2 THEN RAISE EXCEPTION 'DB-C6-95-01: payout bank revision and decision tables must FORCE RLS'; END IF;
  IF (SELECT count(*) FROM pg_policies WHERE schemaname='app'
       AND tablename IN ('staff_payout_bank_revision','staff_payout_bank_decision')
       AND policyname IN ('p_tenant','p_institution'))<>4 THEN
    RAISE EXCEPTION 'DB-C6-95-02: payout bank tables require tenant and institution policies';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_staff_payout_bank_revision_immutable')
     OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_staff_payout_bank_decision_immutable') THEN
    RAISE EXCEPTION 'DB-C6-95-03: payout account revisions and approval decisions must be append-only';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_staff_payout_bank_decision_guard')
     OR position('STAFF_PAYOUT_BANK_SELF_APPROVAL' in pg_get_functiondef('app.fn_staff_payout_bank_decision_guard()'::regprocedure))=0 THEN
    RAISE EXCEPTION 'DB-C6-95-11: the bank decision must require an independent shared-inbox approver';
  END IF;
  IF has_table_privilege('edu_report','app.staff_payout_bank_revision','SELECT')
     OR has_table_privilege('edu_report','app.staff_payout_bank_decision','SELECT') THEN
    RAISE EXCEPTION 'DB-C6-95-04: reporting role must not read payout account data';
  END IF;
END $$;

DO $fixture$
DECLARE
  t uuid := '95959595-9595-4959-8959-959595959501';
  i uuid := '95959595-9595-4959-8959-959595959502';
  u uuid := '95959595-9595-4959-8959-959595959503';
  reviewer uuid := '95959595-9595-4959-8959-959595959508';
  s uuid := '95959595-9595-4959-8959-959595959504';
  a uuid := '95959595-9595-4959-8959-959595959505';
  r uuid := '95959595-9595-4959-8959-959595959506';
  d uuid := '95959595-9595-4959-8959-959595959507';
  a2 uuid := '95959595-9595-4959-8959-959595959509';
  r2 uuid := '95959595-9595-4959-8959-959595959510';
BEGIN
  PERFORM set_config('app.tenant_id',t::text,true);
  PERFORM set_config('app.institution_scope','LIST',true);
  PERFORM set_config('app.institution_ids',i::text,true);
  INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES(t,'STANDALONE_SCHOOL');
  INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,created_by,updated_by)
    VALUES(t,u,'STAFF','C6 bank fixture',u,u),
          (t,reviewer,'STAFF','C6 bank reviewer fixture',u,u);
  INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,created_by,updated_by)
    VALUES(t,i,'SCHOOL','C6BANK','C6 bank fixture',u,u);
  INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by)
    VALUES(t,s,u,'C6-BANK','C6 bank fixture',u,u);
  INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,
    subject_id,requested_by_user_id,requester_active_role,status,final_decided_at,created_by,updated_by)
    VALUES(t,a,i,'STAFF_BANK_CHANGE','STAFF_BANK_ACCOUNT_CHANGE',r,u,'STAFF','APPROVED',now(),u,u);
  INSERT INTO app.staff_payout_bank_revision(tenant_id,staff_payout_bank_revision_id,institution_id,
    staff_profile_id,revision_no,account_holder_name,bank_name,account_number,ifsc_code,effective_from,
    approval_request_id,created_by)
    VALUES(t,r,i,s,1,'C6 Bank Fixture','Fixture Bank','123456789012','ABCD0123456',
      DATE '2026-01-01',a,u);
  INSERT INTO app.staff_payout_bank_decision(tenant_id,staff_payout_bank_decision_id,institution_id,
    staff_payout_bank_revision_id,approval_request_id,decision,decision_note,decided_by)
    VALUES(t,d,i,r,a,'APPROVED','C6 fixture approval',reviewer);
  INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,
    subject_id,requested_by_user_id,requester_active_role,status,final_decided_at,created_by,updated_by)
    VALUES(t,a2,i,'STAFF_BANK_CHANGE','STAFF_BANK_ACCOUNT_CHANGE',r2,u,'STAFF','APPROVED',now(),u,u);
  INSERT INTO app.staff_payout_bank_revision(tenant_id,staff_payout_bank_revision_id,institution_id,
    staff_profile_id,revision_no,account_holder_name,bank_name,account_number,ifsc_code,effective_from,
    approval_request_id,created_by)
    VALUES(t,r2,i,s,2,'C6 Bank Fixture','Fixture Bank','123456789013','ABCD0123456',
      DATE '2026-02-01',a2,u);
  BEGIN
    INSERT INTO app.staff_payout_bank_decision(tenant_id,staff_payout_bank_decision_id,institution_id,
      staff_payout_bank_revision_id,approval_request_id,decision,decision_note,decided_by)
      VALUES(t,'95959595-9595-4959-8959-959595959511',i,r2,a2,'APPROVED','Self approval attempt',u);
    RAISE EXCEPTION 'DB-C6-95-12: requester unexpectedly approved their own payout account change';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
END
$fixture$;

SET LOCAL ROLE edu_app;
SELECT set_config('app.tenant_id','95959595-9595-4959-8959-959595959501',true);
SELECT set_config('app.institution_scope','LIST',true);
SELECT set_config('app.institution_ids','95959595-9595-4959-8959-959595959502',true);
DO $runtime$
DECLARE n integer;
BEGIN
  BEGIN
    UPDATE app.staff_payout_bank_revision SET account_number='000000000000'
     WHERE staff_payout_bank_revision_id='95959595-9595-4959-8959-959595959506';
    RAISE EXCEPTION 'DB-C6-95-05: payout account revision UPDATE unexpectedly succeeded';
  EXCEPTION WHEN check_violation OR insufficient_privilege THEN NULL;  -- 98 also revokes the grant
  END;
  BEGIN
    DELETE FROM app.staff_payout_bank_revision
     WHERE staff_payout_bank_revision_id='95959595-9595-4959-8959-959595959506';
    RAISE EXCEPTION 'DB-C6-95-06: payout account revision DELETE unexpectedly succeeded';
  EXCEPTION WHEN check_violation OR insufficient_privilege THEN NULL;  -- 98 also revokes the grant
  END;
  BEGIN
    UPDATE app.staff_payout_bank_decision SET decision_note='changed'
     WHERE staff_payout_bank_decision_id='95959595-9595-4959-8959-959595959507';
    RAISE EXCEPTION 'DB-C6-95-07: payout account decision UPDATE unexpectedly succeeded';
  -- After 98 the shared guard also refuses this, but with "no field account_number" instead of its own message.
  EXCEPTION WHEN check_violation OR undefined_column THEN NULL;
  END;
  BEGIN
    DELETE FROM app.staff_payout_bank_decision
     WHERE staff_payout_bank_decision_id='95959595-9595-4959-8959-959595959507';
    RAISE EXCEPTION 'DB-C6-95-08: payout account decision DELETE unexpectedly succeeded';
  EXCEPTION WHEN check_violation OR undefined_column THEN NULL;
  END;
  PERFORM set_config('app.tenant_id','95959595-9595-4959-8959-959595959599',true);
  SELECT count(*) INTO n FROM app.staff_payout_bank_revision
   WHERE staff_payout_bank_revision_id='95959595-9595-4959-8959-959595959506';
  IF n<>0 THEN RAISE EXCEPTION 'DB-C6-95-09: another tenant can read payout account data'; END IF;
  PERFORM set_config('app.tenant_id','95959595-9595-4959-8959-959595959501',true);
  PERFORM set_config('app.institution_ids','95959595-9595-4959-8959-959595959598',true);
  SELECT count(*) INTO n FROM app.staff_payout_bank_revision
   WHERE staff_payout_bank_revision_id='95959595-9595-4959-8959-959595959506';
  IF n<>0 THEN RAISE EXCEPTION 'DB-C6-95-10: another institution can read payout account data'; END IF;
END
$runtime$;
RESET ROLE;
ROLLBACK;
