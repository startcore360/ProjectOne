-- Rollback of 165: placed certificate designs and the fixed copies are removed. A certificate design that had no HTML
-- is switched off, because without its placed design it would print an empty page.
BEGIN;
DROP TRIGGER IF EXISTS trg_design_snapshot ON app.id_card_issuance;
DROP TRIGGER IF EXISTS trg_design_snapshot ON app.certificate_issuance;
DROP FUNCTION IF EXISTS app.fn_document_design_snapshot();
ALTER TABLE app.id_card_issuance DROP COLUMN IF EXISTS design_snapshot_json;
ALTER TABLE app.certificate_issuance DROP COLUMN IF EXISTS design_snapshot_json;
UPDATE app.certificate_template SET status = 'INACTIVE' WHERE design_json IS NOT NULL;
ALTER TABLE app.certificate_template DROP CONSTRAINT IF EXISTS ck_certificate_template_design_json;
ALTER TABLE app.certificate_template DROP COLUMN IF EXISTS design_json;
COMMIT;
