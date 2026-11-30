BEGIN;
DO $$ DECLARE n integer; BEGIN
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname IN ('payroll_unlock_request','payroll_payslip','payroll_salary_view_audit') AND c.relrowsecurity AND c.relforcerowsecurity;
 IF n<>3 THEN RAISE EXCEPTION 'DB-C6-89-01: approval, payslip and view-audit tables must force RLS'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_state_guard') THEN RAISE EXCEPTION 'DB-C6-89-02: self approval and locked-month guard required'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_line_lock_guard') OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_adjustment_lock_guard') THEN RAISE EXCEPTION 'DB-C6-89-05: submitted payroll lines and adjustments must be protected'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_salary_view_audit_immutable') THEN RAISE EXCEPTION 'DB-C6-89-03: salary-view audit must be append-only'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='payroll_run' AND column_name='payment_reference') THEN RAISE EXCEPTION 'DB-C6-89-04: payment reference required'; END IF;
END $$;
ROLLBACK;
