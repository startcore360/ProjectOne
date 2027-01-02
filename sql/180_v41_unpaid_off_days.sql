-- 180: unpaid leave also cuts pay for the off days in between (UD-59, NB-27).
-- WHAT: 1. app.leave_request.off_days_between: the off days that the switch "count the off days in between" (174) covered
--          when the request was made. Dates, not a number, so each off day belongs to one month and payroll can see that a
--          day it treats as a working day is not cut twice.
--       2. app.payroll_line.unpaid_off_days: how many of the loss-of-pay days are such off days. The payslip shows it.
-- SAFE: only additions. Every existing request keeps an empty list and every existing payroll line keeps 0, so leave made
--       before 180 and payroll already prepared keep exactly the same pay.
-- NOTE: the payroll table is changed only where it exists. The SQL test databases remove it; every real database has it (88).
-- Idempotent. Rollback: 180r_v41_unpaid_off_days_rollback.sql.
BEGIN;

ALTER TABLE app.leave_request ADD COLUMN IF NOT EXISTS off_days_between date[] NOT NULL DEFAULT '{}';
ALTER TABLE app.leave_request DROP CONSTRAINT IF EXISTS ck_leave_request_off_days_between;
ALTER TABLE app.leave_request ADD CONSTRAINT ck_leave_request_off_days_between CHECK (
  cardinality(off_days_between) = 0
  OR (for_staff_profile_id IS NOT NULL AND unit = 'FULL_DAY' AND array_position(off_days_between, NULL) IS NULL
      AND start_date < ALL (off_days_between) AND end_date > ALL (off_days_between)
      AND cardinality(off_days_between) <= days_counted));
COMMENT ON COLUMN app.leave_request.off_days_between IS
  'Weekly off days and holidays between two working days of this staff request that the institution''s rule counted when it was made. Payroll cuts pay for the unpaid ones [UD-59].';

DO $$
BEGIN
  IF to_regclass('app.payroll_line') IS NOT NULL THEN
    ALTER TABLE app.payroll_line ADD COLUMN IF NOT EXISTS unpaid_off_days numeric(6,2) NOT NULL DEFAULT 0;
    ALTER TABLE app.payroll_line DROP CONSTRAINT IF EXISTS ck_payroll_line_unpaid_off_days;
    ALTER TABLE app.payroll_line ADD CONSTRAINT ck_payroll_line_unpaid_off_days
      CHECK (unpaid_off_days >= 0 AND unpaid_off_days <= loss_of_pay_days);
    COMMENT ON COLUMN app.payroll_line.unpaid_off_days IS
      'Part of loss_of_pay_days: off days between unpaid leave days [UD-59].';
  END IF;
END $$;

COMMIT;
