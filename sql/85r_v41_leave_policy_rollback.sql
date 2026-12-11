BEGIN;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM app.leave_balance_duplicate_report)
       OR EXISTS (SELECT 1 FROM app.leave_balance WHERE balance_state <> 'ACTIVE') THEN
        RAISE EXCEPTION 'Cannot roll back leave balance reconciliation while duplicate snapshots or merged/review-required rows exist. Reconcile and export the report before retrying.';
    END IF;
END $$;

DROP TRIGGER IF EXISTS trg_staff_leave_balance_policy_guard ON app.leave_balance;
DROP FUNCTION IF EXISTS app.fn_staff_leave_balance_policy_guard();

-- Restore the original invariant. Rollback intentionally fails if any balance is
-- currently negative; reconcile those balances before rolling this policy migration back.
ALTER TABLE app.leave_balance
    ADD CONSTRAINT ck_leave_balance_r1 CHECK (used_days <= credited_days);

DROP INDEX IF EXISTS app.uq_leave_balance_staff_type_year_active;
DROP FUNCTION IF EXISTS app.fn_reconcile_leave_balance_duplicates();
DROP TABLE IF EXISTS app.leave_balance_duplicate_report;
ALTER TABLE app.leave_balance DROP CONSTRAINT IF EXISTS ck_leave_balance_state;
ALTER TABLE app.leave_balance DROP COLUMN IF EXISTS balance_state;
DROP TABLE IF EXISTS app.staff_leave_policy;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM app.staff_profile WHERE staff_category IS NOT NULL) THEN
        RAISE EXCEPTION 'Cannot roll back explicit staff categories after Admins have set values. Export and reconcile category data before retrying.';
    END IF;
END $$;
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_staff_category;
ALTER TABLE app.staff_profile DROP COLUMN IF EXISTS staff_category;

-- Default leave types are retained as reference data; they may have been used by requests/balances.

COMMIT;
