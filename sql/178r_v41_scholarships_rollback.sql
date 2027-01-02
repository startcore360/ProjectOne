-- Rollback of 178. Refuses to run while a reason or a result is stored, so nothing is lost silently.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.scholarship_award WHERE pick_reason IS NOT NULL OR applied_amount IS NOT NULL) THEN
    RAISE EXCEPTION '178r: scholarship lists are in use; remove them first';
  END IF;
END $$;
DROP TRIGGER IF EXISTS trg_award_guard ON app.scholarship_award;
DROP FUNCTION IF EXISTS app.fn_scholarship_award_guard();
ALTER TABLE app.scholarship_award DROP CONSTRAINT IF EXISTS ck_scholarship_award_unused;
ALTER TABLE app.scholarship_award DROP CONSTRAINT IF EXISTS ck_scholarship_award_unused_reason;
ALTER TABLE app.scholarship_award DROP CONSTRAINT IF EXISTS ck_scholarship_award_applied_amount;
ALTER TABLE app.scholarship_award DROP CONSTRAINT IF EXISTS ck_scholarship_award_pick_reason;
ALTER TABLE app.scholarship_award DROP COLUMN IF EXISTS unused_reason;
ALTER TABLE app.scholarship_award DROP COLUMN IF EXISTS applied_amount;
ALTER TABLE app.scholarship_award DROP COLUMN IF EXISTS pick_reason;
COMMIT;
