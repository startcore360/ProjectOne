-- Rollback C15 migration 105. Admission enquiry and checklist configuration will be removed.
BEGIN;
ALTER TABLE app.admission_application DROP CONSTRAINT IF EXISTS fk_admission_application_enquiry;
ALTER TABLE app.admission_application DROP COLUMN IF EXISTS enquiry_id;
ALTER TABLE app.admission_cycle DROP CONSTRAINT IF EXISTS ck_admission_cycle_required_documents;
ALTER TABLE app.admission_cycle DROP COLUMN IF EXISTS required_documents_json;
DROP TABLE IF EXISTS app.admission_enquiry;
COMMIT;
