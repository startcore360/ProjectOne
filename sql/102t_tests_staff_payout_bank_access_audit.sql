BEGIN;
DO $$
DECLARE n integer;
BEGIN
  SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace
   WHERE s.nspname='app' AND c.relname='staff_payout_bank_access_audit'
     AND c.relrowsecurity AND c.relforcerowsecurity;
  IF n<>1 THEN RAISE EXCEPTION 'DB-C6-102-01: payout account access audit must FORCE RLS'; END IF;
  IF (SELECT count(*) FROM pg_policies WHERE schemaname='app'
       AND tablename='staff_payout_bank_access_audit'
       AND policyname IN ('p_tenant','p_institution'))<>2 THEN
    RAISE EXCEPTION 'DB-C6-102-02: payout account access audit requires tenant and institution policies';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_staff_payout_bank_access_audit_immutable') THEN
    RAISE EXCEPTION 'DB-C6-102-03: payout account full-view audit must be append-only';
  END IF;
  IF has_table_privilege('edu_report','app.staff_payout_bank_access_audit','SELECT') THEN
    RAISE EXCEPTION 'DB-C6-102-04: reporting role must not read payout account access audit';
  END IF;
END $$;

DO $fixture$
DECLARE
  t uuid := '10210210-1021-4102-8102-102102102101';
  i uuid := '10210210-1021-4102-8102-102102102102';
  u uuid := '10210210-1021-4102-8102-102102102103';
  s uuid := '10210210-1021-4102-8102-102102102104';
  a uuid := '10210210-1021-4102-8102-102102102105';
BEGIN
  PERFORM set_config('app.tenant_id',t::text,true);
  PERFORM set_config('app.institution_scope','LIST',true);
  PERFORM set_config('app.institution_ids',i::text,true);
  INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES(t,'STANDALONE_SCHOOL');
  INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,created_by,updated_by)
    VALUES(t,u,'STAFF','C6 bank audit fixture',u,u);
  INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,created_by,updated_by)
    VALUES(t,i,'SCHOOL','C6AUD','C6 bank audit fixture',u,u);
  INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by)
    VALUES(t,s,u,'C6-BANK-AUD','C6 bank audit fixture',u,u);
  INSERT INTO app.staff_payout_bank_access_audit(tenant_id,staff_payout_bank_access_audit_id,
    institution_id,staff_profile_id,viewer_user_id,access_kind)
    VALUES(t,a,i,s,u,'STAFF_SELF_VIEW');
END
$fixture$;

SET LOCAL ROLE edu_app;
SELECT set_config('app.tenant_id','10210210-1021-4102-8102-102102102101',true);
SELECT set_config('app.institution_scope','LIST',true);
SELECT set_config('app.institution_ids','10210210-1021-4102-8102-102102102102',true);
DO $runtime$
BEGIN
  BEGIN
    UPDATE app.staff_payout_bank_access_audit SET access_kind='BANK_EXPORT'
     WHERE staff_payout_bank_access_audit_id='10210210-1021-4102-8102-102102102105';
    RAISE EXCEPTION 'DB-C6-102-05: audit UPDATE unexpectedly succeeded';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    DELETE FROM app.staff_payout_bank_access_audit
     WHERE staff_payout_bank_access_audit_id='10210210-1021-4102-8102-102102102105';
    RAISE EXCEPTION 'DB-C6-102-06: audit DELETE unexpectedly succeeded';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  PERFORM set_config('app.tenant_id','20202020-2020-4020-8020-202020202020',true);
  IF EXISTS(SELECT 1 FROM app.staff_payout_bank_access_audit
       WHERE staff_payout_bank_access_audit_id='10210210-1021-4102-8102-102102102105') THEN
    RAISE EXCEPTION 'DB-C6-102-07: another tenant can read payout account access audit';
  END IF;
  PERFORM set_config('app.tenant_id','10210210-1021-4102-8102-102102102101',true);
  PERFORM set_config('app.institution_ids','20202020-2020-4020-8020-202020202021',true);
  IF EXISTS(SELECT 1 FROM app.staff_payout_bank_access_audit
       WHERE staff_payout_bank_access_audit_id='10210210-1021-4102-8102-102102102105') THEN
    RAISE EXCEPTION 'DB-C6-102-08: another institution can read payout account access audit';
  END IF;
END
$runtime$;
RESET ROLE;
ROLLBACK;
