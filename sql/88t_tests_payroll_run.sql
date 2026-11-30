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
ROLLBACK;
