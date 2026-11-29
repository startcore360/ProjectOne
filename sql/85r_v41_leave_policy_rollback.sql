BEGIN;

DROP TRIGGER IF EXISTS trg_staff_leave_balance_policy_guard ON app.leave_balance;
DROP FUNCTION IF EXISTS app.fn_staff_leave_balance_policy_guard();

-- Restore the original invariant. Rollback intentionally fails if any balance is
-- currently negative; reconcile those balances before rolling this policy migration back.
ALTER TABLE app.leave_balance
    ADD CONSTRAINT ck_leave_balance_r1 CHECK (used_days <= credited_days);

DROP INDEX IF EXISTS app.uq_leave_balance_staff_type_year;
DROP TABLE IF EXISTS app.staff_leave_policy;

-- Default leave types are retained as reference data; they may have been used by requests/balances.

COMMIT;
