BEGIN;
DO $$ DECLARE n integer; BEGIN
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname IN ('payroll_unlock_request','payroll_payslip','payroll_salary_view_audit','payroll_run_decision') AND c.relrowsecurity AND c.relforcerowsecurity;
 IF n<>4 THEN RAISE EXCEPTION 'DB-C6-89-01: approval, payslip, payroll decision and view-audit tables must force RLS'; END IF;
 IF (SELECT count(*) FROM pg_policies WHERE schemaname='app'
      AND tablename IN ('payroll_unlock_request','payroll_payslip','payroll_salary_view_audit','payroll_run_decision')
      AND policyname IN ('p_tenant','p_institution')) <> 8 THEN
   RAISE EXCEPTION 'DB-C6-89-11: approval, payslip and audit tables need tenant and institution policies';
 END IF;
 IF has_table_privilege('edu_report','app.payroll_payslip','SELECT') OR has_table_privilege('edu_report','app.payroll_salary_view_audit','SELECT') THEN RAISE EXCEPTION 'DB-C6-89-17: reporting role must never read payslips or salary-view audit data'; END IF;
 IF has_table_privilege('edu_app','app.payroll_salary_view_audit','UPDATE')
    OR has_table_privilege('edu_app','app.payroll_salary_view_audit','DELETE') OR has_table_privilege('edu_app','app.payroll_run_decision','UPDATE')
    OR has_table_privilege('edu_app','app.payroll_run_decision','DELETE') THEN
   RAISE EXCEPTION 'DB-C6-89-12: application role must not update or delete salary-view audit entries';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_state_guard') THEN RAISE EXCEPTION 'DB-C6-89-02: self approval and locked-month guard required'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_line_lock_guard') OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_adjustment_lock_guard') THEN RAISE EXCEPTION 'DB-C6-89-05: submitted payroll lines and adjustments must be protected'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_unlock_request_guard') THEN RAISE EXCEPTION 'DB-C6-89-10: unlock reasons and decisions must be immutable and single-use'; END IF;
 IF position('PAYROLL_UNLOCK_OWN_SALARY_APPROVAL' in pg_get_functiondef('app.fn_payroll_unlock_request_guard()'::regprocedure))=0 THEN
   RAISE EXCEPTION 'DB-C6-89-32: a staff payee cannot approve an unlock for their own payroll month';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_payroll_unlock_open_run') THEN RAISE EXCEPTION 'DB-C6-89-15: only one open unlock request may exist per payroll month'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_run_decision_immutable') THEN RAISE EXCEPTION 'DB-C6-89-14: payroll approval decision journal must be append-only'; END IF;
 IF position('PAYROLL_UNLOCK_DECISION_IMMUTABLE' in pg_get_functiondef('app.fn_payroll_unlock_request_guard()'::regprocedure))=0
    OR position('PAYROLL_UNLOCK_REASON_IMMUTABLE' in pg_get_functiondef('app.fn_payroll_unlock_request_guard()'::regprocedure))=0 THEN
   RAISE EXCEPTION 'DB-C6-89-18: unlock reason and decision metadata must be immutable';
 END IF;
 IF position('d.approval_request_id=OLD.approval_request_id' in pg_get_functiondef('app.fn_payroll_state_guard()'::regprocedure))=0
    OR position('PAYROLL_INVALID_TRANSITION' in pg_get_functiondef('app.fn_payroll_state_guard()'::regprocedure))=0 THEN
   RAISE EXCEPTION 'DB-C6-89-19: only an exact rejected approval or a single-use unlock may return a run to draft';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_salary_view_audit_immutable') THEN RAISE EXCEPTION 'DB-C6-89-03: salary-view audit must be append-only'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_run_decision_immutable') THEN RAISE EXCEPTION 'DB-C6-89-08: payroll approval decisions must be append-only'; END IF;
 IF position('PAYROLL_OWN_SALARY_APPROVAL' in pg_get_functiondef('app.fn_payroll_state_guard()'::regprocedure))=0 OR position('s.user_account_id=NEW.approved_by' in pg_get_functiondef('app.fn_payroll_state_guard()'::regprocedure))=0 OR position('PAYROLL_RUN_IDENTITY_IMMUTABLE' in pg_get_functiondef('app.fn_payroll_state_guard()'::regprocedure))=0 OR position('PAYROLL_MONTH_LOCKED' in pg_get_functiondef('app.fn_payroll_state_guard()'::regprocedure))=0 THEN RAISE EXCEPTION 'DB-C6-89-06: an approver cannot approve their own salary line'; END IF;
 IF position('SET status=''USED''' in pg_get_functiondef('app.fn_payroll_state_guard()'::regprocedure))=0 THEN RAISE EXCEPTION 'DB-C6-89-07: approved unlock requests must be consumed'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='payroll_run' AND column_name='payment_reference') THEN RAISE EXCEPTION 'DB-C6-89-04: payment reference required'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='payroll_run' AND column_name='approval_request_id') OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='payroll_unlock_request' AND column_name='approval_request_id') THEN RAISE EXCEPTION 'DB-C6-89-13: payroll and unlock flows must reference existing approval requests'; END IF;
 IF (SELECT is_nullable FROM information_schema.columns WHERE table_schema='app' AND table_name='payroll_salary_view_audit' AND column_name='staff_profile_id')<>'YES' THEN RAISE EXCEPTION 'DB-C6-89-16: salary structure views must be auditable without a staff-line subject'; END IF;
 IF position('PAYSLIP' in pg_get_constraintdef((SELECT oid FROM pg_constraint WHERE conrelid='app.file_object'::regclass AND conname='ck_file_object_purpose'))) = 0 THEN RAISE EXCEPTION 'DB-C6-89-09: payslip files must use the protected file purpose'; END IF;
END $$;

-- Runtime fixture: exercise the run guard, locked-line guard, unlock single-use,
-- immutable salary audit and populated-row tenant/institution RLS boundaries.
DO $fixture$
DECLARE
  t uuid := '44444444-4444-4444-8444-444444444441';
  i uuid := '44444444-4444-4444-8444-444444444442';
  creator uuid := '44444444-4444-4444-8444-444444444443';
  payee uuid := '44444444-4444-4444-8444-444444444444';
  approver uuid := '44444444-4444-4444-8444-444444444456';
  staff uuid := '44444444-4444-4444-8444-444444444445';
  locked_run uuid := '44444444-4444-4444-8444-444444444446';
  locked_line uuid := '44444444-4444-4444-8444-444444444447';
  unlock_id uuid := '44444444-4444-4444-8444-444444444448';
  unlock_approval uuid := '44444444-4444-4444-8444-444444444449';
  submitted_run uuid := '44444444-4444-4444-8444-444444444450';
  submitted_line uuid := '44444444-4444-4444-8444-444444444451';
  payroll_approval uuid := '44444444-4444-4444-8444-444444444452';
  payslip_id uuid := '44444444-4444-4444-8444-444444444453';
  audit_id uuid := '44444444-4444-4444-8444-444444444454';
BEGIN
  PERFORM set_config('app.tenant_id',t::text,true);
  PERFORM set_config('app.institution_scope','LIST',true);
  PERFORM set_config('app.institution_ids',i::text,true);
  INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES(t,'STANDALONE_SCHOOL');
  INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,created_by,updated_by)
    VALUES(t,creator,'STAFF','C6 payroll creator',creator,creator),
          (t,payee,'STAFF','C6 payroll payee',creator,creator),
          (t,approver,'STAFF','C6 payroll approver',creator,creator);
  INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,
    created_by,updated_by) VALUES(t,i,'SCHOOL','C6LOCK','C6 lock fixture',creator,creator);
  INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by)
    VALUES(t,staff,payee,'C6-LOCK-STAFF','C6 lock fixture',creator,creator);
  INSERT INTO app.payroll_run(tenant_id,payroll_run_id,institution_id,payroll_month,status,created_by,locked_at)
    VALUES(t,locked_run,i,DATE '2026-02-01','LOCKED',creator,now());
  -- The runs start past DRAFT, so only this set-up insert bypasses the line guard; the checks below run with it on.
  ALTER TABLE app.payroll_line DISABLE TRIGGER trg_payroll_line_lock_guard;
  INSERT INTO app.payroll_line(tenant_id,payroll_line_id,payroll_run_id,institution_id,staff_profile_id,
    working_days,basic_amount,earnings,deductions,loss_of_pay_amount,gross_amount,net_amount,calculation_note)
    VALUES(t,locked_line,locked_run,i,staff,20,1000,0,0,0,1000,1000,'C6 locked fixture');
  ALTER TABLE app.payroll_line ENABLE TRIGGER trg_payroll_line_lock_guard;
  INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,
    subject_id,requested_by_user_id,requester_active_role,status,created_by,updated_by)
    VALUES(t,unlock_approval,i,'PAYROLL_UNLOCK_SCHOOL','PAYROLL_UNLOCK_REQUEST',unlock_id,
      creator,'SCHOOL_ADMIN','PENDING',creator,creator);
  INSERT INTO app.payroll_unlock_request(tenant_id,payroll_unlock_request_id,payroll_run_id,institution_id,
    approval_request_id,reason,status,requested_by)
    VALUES(t,unlock_id,locked_run,i,unlock_approval,'C6 SQL unlock fixture','PENDING',creator);

  INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,
    subject_id,requested_by_user_id,requester_active_role,status,created_by,updated_by)
    VALUES(t,payroll_approval,i,'PAYROLL_RUN_SCHOOL','PAYROLL_RUN',submitted_run,
      creator,'SCHOOL_ADMIN','PENDING',creator,creator);
  INSERT INTO app.payroll_run(tenant_id,payroll_run_id,institution_id,payroll_month,status,created_by,
    approval_request_id)
    VALUES(t,submitted_run,i,DATE '2026-03-01','SUBMITTED',creator,payroll_approval);
  ALTER TABLE app.payroll_line DISABLE TRIGGER trg_payroll_line_lock_guard;
  INSERT INTO app.payroll_line(tenant_id,payroll_line_id,payroll_run_id,institution_id,staff_profile_id,
    working_days,basic_amount,earnings,deductions,loss_of_pay_amount,gross_amount,net_amount,calculation_note)
    VALUES(t,submitted_line,submitted_run,i,staff,20,1000,0,0,0,1000,1000,'C6 submitted fixture');
  ALTER TABLE app.payroll_line ENABLE TRIGGER trg_payroll_line_lock_guard;
  INSERT INTO app.payroll_run_decision(tenant_id,payroll_run_decision_id,institution_id,
    payroll_run_id,approval_request_id,decision,decision_note,decided_by)
    VALUES(t,'44444444-4444-4444-8444-444444444455',i,submitted_run,payroll_approval,
      'APPROVED','C6 SQL decision fixture',approver);
  INSERT INTO app.payroll_payslip(tenant_id,payroll_payslip_id,payroll_run_id,payroll_line_id,
    institution_id,staff_profile_id,generated_by)
    VALUES(t,payslip_id,locked_run,locked_line,i,staff,creator);
  INSERT INTO app.payroll_salary_view_audit(tenant_id,payroll_salary_view_audit_id,institution_id,
    staff_profile_id,viewer_user_id,view_kind)
    VALUES(t,audit_id,i,staff,creator,'PAYSLIP');

  BEGIN
    UPDATE app.payroll_line SET net_amount=900 WHERE tenant_id=t AND payroll_line_id=locked_line;
    RAISE EXCEPTION 'DB-C6-89-20: a locked payroll line was changed without an unlock';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    UPDATE app.payroll_run SET status='APPROVED',approved_by=payee,approved_at=now(),row_version=row_version+1
     WHERE tenant_id=t AND payroll_run_id=submitted_run;
    RAISE EXCEPTION 'DB-C6-89-21: a staff payee approved their own payroll line';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    UPDATE app.payroll_run_decision SET decision_note='changed'
     WHERE tenant_id=t AND payroll_run_decision_id='44444444-4444-4444-8444-444444444455';
    RAISE EXCEPTION 'DB-C6-89-29: a payroll decision row was changed';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    DELETE FROM app.payroll_run_decision
     WHERE tenant_id=t AND payroll_run_decision_id='44444444-4444-4444-8444-444444444455';
    RAISE EXCEPTION 'DB-C6-89-30: a payroll decision row was deleted';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    UPDATE app.payroll_salary_view_audit SET view_kind='BANK_EXPORT'
     WHERE tenant_id=t AND payroll_salary_view_audit_id=audit_id;
    RAISE EXCEPTION 'DB-C6-89-22: a salary-view audit row was changed';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    DELETE FROM app.payroll_salary_view_audit
     WHERE tenant_id=t AND payroll_salary_view_audit_id=audit_id;
    RAISE EXCEPTION 'DB-C6-89-23: a salary-view audit row was deleted';
  EXCEPTION WHEN check_violation THEN NULL;
  END;

  BEGIN
    UPDATE app.payroll_unlock_request SET status='APPROVED',decided_at=now(),
      decided_by=payee,decision_note='C6 SQL payee approval attempt'
     WHERE tenant_id=t AND payroll_unlock_request_id=unlock_id;
    RAISE EXCEPTION 'DB-C6-89-31: a staff payee approved their own unlock';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  UPDATE app.payroll_unlock_request SET status='APPROVED',decided_at=now(),
    decided_by=approver,decision_note='Independent C6 SQL approval'
   WHERE tenant_id=t AND payroll_unlock_request_id=unlock_id;
  UPDATE app.payroll_run SET status='DRAFT',row_version=row_version+1
   WHERE tenant_id=t AND payroll_run_id=locked_run;
  IF (SELECT status FROM app.payroll_unlock_request
       WHERE tenant_id=t AND payroll_unlock_request_id=unlock_id) <> 'USED' THEN
    RAISE EXCEPTION 'DB-C6-89-24: approved unlock was not consumed exactly once';
  END IF;
  BEGIN
    UPDATE app.payroll_unlock_request SET status='APPROVED'
     WHERE tenant_id=t AND payroll_unlock_request_id=unlock_id;
    RAISE EXCEPTION 'DB-C6-89-25: a used unlock request was reused';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
END
$fixture$;

SET LOCAL ROLE edu_app;
SELECT set_config('app.tenant_id','55555555-5555-4555-8555-555555555555',true);
SELECT set_config('app.institution_scope','LIST',true);
SELECT set_config('app.institution_ids','44444444-4444-4444-8444-444444444442',true);
DO $runtime$
DECLARE n integer;
BEGIN
  SELECT count(*) INTO n FROM app.payroll_payslip
   WHERE payroll_payslip_id='44444444-4444-4444-8444-444444444453';
  IF n<>0 THEN RAISE EXCEPTION 'DB-C6-89-26: another tenant can read a payslip'; END IF;
  SELECT count(*) INTO n FROM app.payroll_salary_view_audit
   WHERE payroll_salary_view_audit_id='44444444-4444-4444-8444-444444444454';
  IF n<>0 THEN RAISE EXCEPTION 'DB-C6-89-27: another tenant can read salary access audit rows'; END IF;
  PERFORM set_config('app.tenant_id','44444444-4444-4444-8444-444444444441',true);
  PERFORM set_config('app.institution_ids','66666666-6666-4666-8666-666666666666',true);
  SELECT count(*) INTO n FROM app.payroll_payslip
   WHERE payroll_payslip_id='44444444-4444-4444-8444-444444444453';
  IF n<>0 THEN RAISE EXCEPTION 'DB-C6-89-28: another institution can read a payslip'; END IF;
END
$runtime$;
RESET ROLE;
ROLLBACK;
