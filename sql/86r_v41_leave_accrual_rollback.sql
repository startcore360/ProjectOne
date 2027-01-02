BEGIN;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM app.staff_leave_credit_run
         WHERE status='APPLIED'
    ) THEN
        RAISE EXCEPTION 'Cannot roll back leave accrual after credits were applied. Reverse/reconcile balances and audit history before retrying.';
    END IF;
END $$;

DROP TABLE IF EXISTS app.staff_leave_credit_audit;
DROP TABLE IF EXISTS app.staff_leave_credit_run;

COMMIT;
