-- 160. QA RT-22 / FN-10 (decision 23 Dec 2026): a Principal may withdraw a PUBLISHED report card, with a
-- reason, so it can be remade (for example with the grading scheme that was missing at first publish)
-- and published again. The card goes back to DRAFT; who, when and why are kept on the row and in the
-- audit log. Leaving PUBLISHED without a new withdrawal record is refused, so no card is unpublished
-- silently. Additive only: three nullable columns, two checks, one trigger.
BEGIN;

ALTER TABLE app.report_card
 ADD COLUMN IF NOT EXISTS withdrawn_at timestamptz,
 ADD COLUMN IF NOT EXISTS withdrawn_by_user_id uuid,
 ADD COLUMN IF NOT EXISTS withdrawn_reason text;

COMMENT ON COLUMN app.report_card.withdrawn_at IS
 'Last time a published card was withdrawn to DRAFT (migration 160); earlier withdrawals are in the audit log.';

-- Who, when and why are recorded together.
ALTER TABLE app.report_card DROP CONSTRAINT IF EXISTS ck_report_card_withdrawn_fields;
ALTER TABLE app.report_card ADD CONSTRAINT ck_report_card_withdrawn_fields
 CHECK((withdrawn_at IS NULL) = (withdrawn_by_user_id IS NULL)
   AND (withdrawn_at IS NULL) = (withdrawn_reason IS NULL));

ALTER TABLE app.report_card DROP CONSTRAINT IF EXISTS ck_report_card_withdrawn_reason;
ALTER TABLE app.report_card ADD CONSTRAINT ck_report_card_withdrawn_reason
 CHECK(withdrawn_reason IS NULL OR char_length(btrim(withdrawn_reason)) BETWEEN 1 AND 1000);

-- A published card may only leave PUBLISHED together with a fresh withdrawal record.
CREATE OR REPLACE FUNCTION app.fn_report_card_withdraw_guard()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status = 'PUBLISHED' AND NEW.status IS DISTINCT FROM 'PUBLISHED'
       AND (NEW.withdrawn_at IS NULL OR NEW.withdrawn_at IS NOT DISTINCT FROM OLD.withdrawn_at) THEN
        RAISE EXCEPTION 'REPORT_CARD_WITHDRAW_REASON_REQUIRED: a published report card is withdrawn only with a reason [160]'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_report_card_withdraw_guard ON app.report_card;
CREATE TRIGGER trg_report_card_withdraw_guard
    BEFORE UPDATE OF status ON app.report_card
    FOR EACH ROW EXECUTE FUNCTION app.fn_report_card_withdraw_guard();

COMMIT;
