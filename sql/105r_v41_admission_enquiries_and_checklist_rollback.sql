-- Rollback C15 migration 105. Admission enquiry and checklist configuration will be removed.
BEGIN;
ALTER TABLE app.admission_application DROP CONSTRAINT IF EXISTS fk_admission_application_enquiry;
ALTER TABLE app.admission_application DROP COLUMN IF EXISTS enquiry_id;
DROP TABLE IF EXISTS app.admission_document_checklist;
DROP TABLE IF EXISTS app.admission_enquiry;
COMMIT;
