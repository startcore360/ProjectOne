BEGIN;
DO $$ DECLARE n integer; BEGIN
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname IN ('payroll_run','payroll_line','payroll_adjustment','payroll_ledger_entry') AND c.relrowsecurity AND c.relforcerowsecurity;
 IF n<>4 THEN RAISE EXCEPTION 'DB-C6-88-01: payroll tables must force RLS'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_payroll_run_institution_month') AND NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.payroll_run'::regclass AND conname LIKE '%institution_id%payroll_month%') THEN
   IF (SELECT count(*) FROM pg_constraint WHERE conrelid='app.payroll_run'::regclass AND contype='u')=0 THEN RAISE EXCEPTION 'DB-C6-88-02: one run per institution/month'; END IF;
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_payroll_ledger_immutable') THEN RAISE EXCEPTION 'DB-C6-88-03: ledger must be append-only'; END IF;
END $$;
ROLLBACK;
