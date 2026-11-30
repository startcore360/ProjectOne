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
ROLLBACK;
