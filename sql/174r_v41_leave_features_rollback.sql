-- Rollback of 174. Refuses to run while the new features hold data, so no confirmation, reason or rule is lost silently.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.leave_request WHERE loss_of_pay_confirm_required OR cancel_reason IS NOT NULL)
     OR EXISTS (SELECT 1 FROM app.staff_leave_rule WHERE count_days_between) THEN
    RAISE EXCEPTION '174r: unpaid leave confirmation, cancel reasons or the off-day rule are in use; remove them first';
  END IF;
END $$;
DROP FUNCTION IF EXISTS app.fn_student_leave_undo_attendance(uuid, uuid, uuid);
DROP TABLE IF EXISTS app.staff_leave_rule;
ALTER TABLE app.leave_request DROP CONSTRAINT IF EXISTS ck_leave_request_cancel_reason;
ALTER TABLE app.leave_request DROP COLUMN IF EXISTS cancel_reason;
DROP INDEX IF EXISTS app.ix_leave_request_unpaid_to_confirm;
ALTER TABLE app.leave_request DROP COLUMN IF EXISTS loss_of_pay_confirm_required;
COMMIT;
