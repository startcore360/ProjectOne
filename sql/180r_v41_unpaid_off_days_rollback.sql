-- Rollback of 180. Refuses to run while a request or a payroll line uses it, so no pay can change silently.
BEGIN;
DO $$
DECLARE v_used boolean := false;
BEGIN
  IF to_regclass('app.payroll_line') IS NOT NULL THEN
    EXECUTE 'SELECT EXISTS (SELECT 1 FROM app.payroll_line WHERE unpaid_off_days > 0)' INTO v_used;
  END IF;
  IF v_used OR EXISTS (SELECT 1 FROM app.leave_request WHERE cardinality(off_days_between) > 0) THEN
    RAISE EXCEPTION '180r: off days between leave days are in use by leave requests or payroll; the rollback would change pay';
  END IF;
END $$;
ALTER TABLE IF EXISTS app.payroll_line DROP CONSTRAINT IF EXISTS ck_payroll_line_unpaid_off_days;
ALTER TABLE IF EXISTS app.payroll_line DROP COLUMN IF EXISTS unpaid_off_days;
ALTER TABLE app.leave_request DROP CONSTRAINT IF EXISTS ck_leave_request_off_days_between;
ALTER TABLE app.leave_request DROP COLUMN IF EXISTS off_days_between;
COMMIT;
