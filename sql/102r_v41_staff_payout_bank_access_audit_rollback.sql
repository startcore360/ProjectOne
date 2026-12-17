BEGIN;
DO $$
BEGIN
  IF EXISTS(SELECT 1 FROM app.staff_payout_bank_access_audit) THEN
    RAISE EXCEPTION 'Rollback refused: staff payout account full-view audit history exists; preserve access evidence.';
  END IF;
END $$;
DROP TRIGGER trg_staff_payout_bank_access_audit_immutable ON app.staff_payout_bank_access_audit;
DROP TABLE app.staff_payout_bank_access_audit;
DROP FUNCTION app.fn_staff_payout_bank_access_audit_immutable();
COMMIT;
