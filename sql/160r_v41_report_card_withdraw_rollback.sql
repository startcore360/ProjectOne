-- Rollback for 160. The withdrawal record on the row is dropped; the audit log keeps the history.
BEGIN;
DROP TRIGGER IF EXISTS trg_report_card_withdraw_guard ON app.report_card;
DROP FUNCTION IF EXISTS app.fn_report_card_withdraw_guard();
ALTER TABLE app.report_card DROP CONSTRAINT IF EXISTS ck_report_card_withdrawn_reason;
ALTER TABLE app.report_card DROP CONSTRAINT IF EXISTS ck_report_card_withdrawn_fields;
ALTER TABLE app.report_card
 DROP COLUMN IF EXISTS withdrawn_reason,
 DROP COLUMN IF EXISTS withdrawn_by_user_id,
 DROP COLUMN IF EXISTS withdrawn_at;
COMMIT;
