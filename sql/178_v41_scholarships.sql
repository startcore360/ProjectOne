-- 178: scholarships (batch 4, UD-60, UD-61, UD-62).
-- WHAT: 1. app.scholarship_award.pick_reason: why the Accountant picked this student.
--       2. app.scholarship_award.applied_amount and unused_reason: what the approval really took off the fees, and why
--          a part could not be used.
--       3. app.fn_scholarship_award_guard: the students of a list are fixed once the list is sent for approval.
-- WHY:  UD-62: students are picked by hand, so the reason has to be kept. UD-61: the amount that cannot be used is shown.
--       An approver must get exactly the list that was sent, so the database also refuses a later change.
-- SAFE: only additions. Lists made before 178 keep NULL in the new columns.
-- Idempotent. Rollback: 178r_v41_scholarships_rollback.sql.
BEGIN;

ALTER TABLE app.scholarship_award ADD COLUMN IF NOT EXISTS pick_reason text;
ALTER TABLE app.scholarship_award ADD COLUMN IF NOT EXISTS applied_amount numeric(14,2);
ALTER TABLE app.scholarship_award ADD COLUMN IF NOT EXISTS unused_reason text;

ALTER TABLE app.scholarship_award DROP CONSTRAINT IF EXISTS ck_scholarship_award_pick_reason;
ALTER TABLE app.scholarship_award ADD CONSTRAINT ck_scholarship_award_pick_reason
  CHECK (pick_reason IS NULL OR char_length(btrim(pick_reason)) BETWEEN 3 AND 300);
ALTER TABLE app.scholarship_award DROP CONSTRAINT IF EXISTS ck_scholarship_award_applied_amount;
ALTER TABLE app.scholarship_award ADD CONSTRAINT ck_scholarship_award_applied_amount
  CHECK (applied_amount IS NULL OR applied_amount BETWEEN 0 AND computed_amount);
ALTER TABLE app.scholarship_award DROP CONSTRAINT IF EXISTS ck_scholarship_award_unused_reason;
ALTER TABLE app.scholarship_award ADD CONSTRAINT ck_scholarship_award_unused_reason
  CHECK (unused_reason IS NULL OR unused_reason IN
    ('STUDENT_LEFT', 'ACCOUNT_CLOSED', 'NO_FEES', 'ALL_PAID', 'ONLINE_PAYMENT_OPEN', 'DUES_TOO_SMALL'));
-- The reason is there exactly when an approved award has an unused part.
ALTER TABLE app.scholarship_award DROP CONSTRAINT IF EXISTS ck_scholarship_award_unused;
ALTER TABLE app.scholarship_award ADD CONSTRAINT ck_scholarship_award_unused
  CHECK ((unused_reason IS NOT NULL) = (applied_amount IS NOT NULL AND applied_amount < computed_amount));

COMMENT ON COLUMN app.scholarship_award.pick_reason IS 'Why the Accountant picked this student by hand [UD-62].';
COMMENT ON COLUMN app.scholarship_award.applied_amount IS
  'Amount taken off the unpaid instalments at the final approval; equals the SCHOLARSHIP ledger entries of this award. NULL before approval [UD-61].';
COMMENT ON COLUMN app.scholarship_award.unused_reason IS 'Why applied_amount is lower than computed_amount [UD-61].';

CREATE OR REPLACE FUNCTION app.fn_scholarship_award_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_status text; r app.scholarship_award;
BEGIN
  IF TG_OP = 'DELETE' THEN r := OLD; ELSE r := NEW; END IF;
  IF TG_OP = 'UPDATE' AND (NEW.list_id, NEW.tenant_id, NEW.enrollment_id) IS DISTINCT FROM (OLD.list_id, OLD.tenant_id, OLD.enrollment_id) THEN
    RAISE EXCEPTION 'SCHOLARSHIP_LIST_FIXED: an award cannot move to another list or student' USING ERRCODE = '55000';
  END IF;
  SELECT status INTO v_status FROM app.scholarship_award_list WHERE tenant_id = r.tenant_id AND list_id = r.list_id;
  IF v_status IN ('DRAFT', 'REJECTED') THEN RETURN r; END IF;
  -- The final approval writes the result once, before the list itself becomes APPROVED.
  IF TG_OP = 'UPDATE' AND v_status = 'PENDING_APPROVAL' AND OLD.applied_amount IS NULL
     AND NEW.computed_amount = OLD.computed_amount AND NEW.pick_reason IS NOT DISTINCT FROM OLD.pick_reason THEN
    RETURN r;
  END IF;
  RAISE EXCEPTION 'SCHOLARSHIP_LIST_FIXED: the students of a list cannot change after it was sent for approval' USING ERRCODE = '55000';
END$$;
DROP TRIGGER IF EXISTS trg_award_guard ON app.scholarship_award;
CREATE TRIGGER trg_award_guard BEFORE INSERT OR UPDATE OR DELETE ON app.scholarship_award
  FOR EACH ROW EXECUTE FUNCTION app.fn_scholarship_award_guard();

COMMIT;
