BEGIN;
DO $$ DECLARE n integer; BEGIN
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname IN ('payroll_run','payroll_line','payroll_adjustment','payroll_ledger_entry') AND c.relrowsecurity AND c.relforcerowsecurity;
 IF n<>4 THEN RAISE EXCEPTION 'DB-C6-88-01: payroll tables must force RLS'; END IF;
 IF has_table_privilege('edu_report','app.payroll_line','SELECT') OR has_table_privilege('edu_report','app.payroll_ledger_entry','SELECT') THEN RAISE EXCEPTION 'DB-C6-88-06: reporting role must never read payroll amounts'; END IF;
 IF (SELECT count(*) FROM pg_policies WHERE schemaname='app'
      AND tablename IN ('payroll_run','payroll_line','payroll_adjustment','payroll_ledger_entry')
      AND policyname IN ('p_tenant','p_institution')) <> 8 THEN
   RAISE EXCEPTION 'DB-C6-88-04: every payroll table needs tenant and institution policies';
 END IF;
 IF has_table_privilege('edu_app','app.payroll_ledger_entry','UPDATE')
    OR has_table_privilege('edu_app','app.payroll_ledger_entry','DELETE') THEN
   RAISE EXCEPTION 'DB-C6-88-05: application role must not update or delete payroll ledger entries';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_payroll_run_institution_month') AND NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.payroll_run'::regclass AND conname LIKE '%institution_id%payroll_month%') THEN
   IF (SELECT count(*) FROM pg_constraint WHERE conrelid='app.payroll_run'::regclass AND contype='u')=0 THEN RAISE EXCEPTION 'DB-C6-88-02: one run per institution/month'; END IF;
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_ledger_immutable') THEN RAISE EXCEPTION 'DB-C6-88-03: ledger must be append-only'; END IF;
END $$;

-- Runtime fixture: verify the institution/month idempotency key, immutable ledger
-- privileges, and tenant/institution isolation against populated payroll rows.
DO $fixture$
DECLARE
  t uuid := '22222222-2222-4222-8222-222222222221';
  i uuid := '22222222-2222-4222-8222-222222222222';
  u uuid := '22222222-2222-4222-8222-222222222223';
  s uuid := '22222222-2222-4222-8222-222222222224';
  r uuid := '22222222-2222-4222-8222-222222222225';
  l uuid := '22222222-2222-4222-8222-222222222226';
BEGIN
  PERFORM set_config('app.tenant_id',t::text,true);
  PERFORM set_config('app.institution_scope','LIST',true);
  PERFORM set_config('app.institution_ids',i::text,true);
  INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES(t,'STANDALONE_SCHOOL');
  INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,created_by,updated_by)
    VALUES(t,u,'STAFF','C6 payroll SQL fixture',u,u);
  INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,
    created_by,updated_by) VALUES(t,i,'SCHOOL','C6PAY','C6 payroll SQL fixture',u,u);
  INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by)
    VALUES(t,s,u,'C6-PAY-STAFF','C6 payroll SQL fixture',u,u);
  INSERT INTO app.payroll_run(tenant_id,payroll_run_id,institution_id,payroll_month,created_by)
    VALUES(t,r,i,DATE '2026-01-01',u);
  INSERT INTO app.payroll_line(tenant_id,payroll_line_id,payroll_run_id,institution_id,staff_profile_id,
    working_days,basic_amount,earnings,deductions,loss_of_pay_amount,gross_amount,net_amount,calculation_note)
    VALUES(t,l,r,i,s,22,1000,0,0,0,1000,1000,'C6 payroll SQL fixture');
  INSERT INTO app.payroll_ledger_entry(tenant_id,payroll_ledger_entry_id,payroll_run_id,payroll_line_id,
    institution_id,staff_profile_id,entry_kind,amount,entry_reference,recorded_by)
    VALUES(t,'22222222-2222-4222-8222-222222222227',r,l,i,s,'NET_PAYABLE',1000,'C6 SQL fixture',u);
  BEGIN
    INSERT INTO app.payroll_run(tenant_id,payroll_run_id,institution_id,payroll_month,created_by)
      VALUES(t,'22222222-2222-4222-8222-222222222228',i,DATE '2026-01-01',u);
    RAISE EXCEPTION 'DB-C6-88-07: a second run for the same institution/month was accepted';
  EXCEPTION WHEN unique_violation THEN NULL;
  END;
END
$fixture$;

SET LOCAL ROLE edu_app;
SELECT set_config('app.tenant_id','22222222-2222-4222-8222-222222222221',true);
SELECT set_config('app.institution_scope','LIST',true);
SELECT set_config('app.institution_ids','22222222-2222-4222-8222-222222222222',true);
DO $runtime$
DECLARE n integer;
BEGIN
  BEGIN
    UPDATE app.payroll_ledger_entry SET amount=1
     WHERE payroll_ledger_entry_id='22222222-2222-4222-8222-222222222227';
    RAISE EXCEPTION 'DB-C6-88-08: application role unexpectedly updated the immutable payroll ledger';
  EXCEPTION WHEN insufficient_privilege THEN NULL;
  END;
  BEGIN
    DELETE FROM app.payroll_ledger_entry
     WHERE payroll_ledger_entry_id='22222222-2222-4222-8222-222222222227';
    RAISE EXCEPTION 'DB-C6-88-09: application role unexpectedly deleted the immutable payroll ledger';
  EXCEPTION WHEN insufficient_privilege THEN NULL;
  END;
  PERFORM set_config('app.tenant_id','33333333-3333-4333-8333-333333333331',true);
  SELECT count(*) INTO n FROM app.payroll_line
   WHERE payroll_line_id='22222222-2222-4222-8222-222222222226';
  IF n<>0 THEN RAISE EXCEPTION 'DB-C6-88-10: another tenant can read payroll lines'; END IF;
  PERFORM set_config('app.tenant_id','22222222-2222-4222-8222-222222222221',true);
  PERFORM set_config('app.institution_ids','33333333-3333-4333-8333-333333333332',true);
  SELECT count(*) INTO n FROM app.payroll_line
   WHERE payroll_line_id='22222222-2222-4222-8222-222222222226';
  IF n<>0 THEN RAISE EXCEPTION 'DB-C6-88-11: another institution can read payroll lines'; END IF;
END
$runtime$;
RESET ROLE;
ROLLBACK;
