BEGIN;
DO $$
BEGIN
  IF EXISTS(SELECT 1 FROM app.staff_payout_bank_revision)
     OR EXISTS(SELECT 1 FROM app.staff_payout_bank_decision) THEN
    RAISE EXCEPTION 'Rollback refused: staff payout account revision or approval history exists; preserve bank details and decisions.';
  END IF;
END $$;
DROP TRIGGER trg_staff_payout_bank_decision_immutable ON app.staff_payout_bank_decision;
DROP TRIGGER trg_staff_payout_bank_revision_immutable ON app.staff_payout_bank_revision;
DROP TRIGGER trg_staff_payout_bank_decision_guard ON app.staff_payout_bank_decision;
DROP TABLE app.staff_payout_bank_decision;
DROP TABLE app.staff_payout_bank_revision;
DROP FUNCTION app.fn_staff_payout_bank_decision_guard();
DROP FUNCTION app.fn_staff_payout_bank_immutable();
COMMIT;
