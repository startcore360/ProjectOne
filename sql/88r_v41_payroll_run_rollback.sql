BEGIN;
DO $$ BEGIN
 IF EXISTS (SELECT 1 FROM app.payroll_ledger_entry) THEN RAISE EXCEPTION 'Rollback refused: payroll ledger history exists.'; END IF;
 IF EXISTS (SELECT 1 FROM app.payroll_run) THEN RAISE EXCEPTION 'Rollback refused: payroll runs exist.'; END IF;
END $$;
DROP TABLE app.payroll_ledger_entry; DROP TABLE app.payroll_adjustment; DROP TABLE app.payroll_line; DROP TABLE app.payroll_run;
DROP FUNCTION app.fn_payroll_ledger_immutable();
COMMIT;
