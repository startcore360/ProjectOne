-- Rollback C15 migration 105. Admission enquiry and checklist configuration will be removed.
BEGIN;
DO $c15$
BEGIN
 IF EXISTS (SELECT 1 FROM app.certificate_request WHERE withdrawal_applied_at IS NOT NULL) THEN
  RAISE EXCEPTION 'C15 rollback refused: archive completed year-end withdrawals before removing withdrawal audit columns.';
 END IF;
END $c15$;
ALTER TABLE app.certificate_request DROP CONSTRAINT IF EXISTS ck_certificate_request_withdrawal_applied;
ALTER TABLE app.certificate_request DROP COLUMN IF EXISTS withdrawal_applied_at;
ALTER TABLE app.certificate_request DROP COLUMN IF EXISTS withdrawal_applied_by_user_id;
ALTER TABLE app.admission_application DROP CONSTRAINT IF EXISTS fk_admission_application_enquiry;
ALTER TABLE app.admission_application DROP COLUMN IF EXISTS enquiry_id;
DROP TABLE IF EXISTS app.admission_document_checklist;
DROP TABLE IF EXISTS app.admission_enquiry;
COMMIT;
