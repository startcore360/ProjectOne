-- Rollback C15 migration 105. Admission enquiry and checklist configuration will be removed.
BEGIN;
DO $c15$
BEGIN
 IF EXISTS (SELECT 1 FROM app.certificate_request WHERE requester_kind='INSTITUTION_ADMIN') THEN
  RAISE EXCEPTION 'C15 rollback refused: archive institution-admin year-end certificate requests before restoring the requester-kind constraint.';
 END IF;
 IF EXISTS (SELECT 1 FROM app.certificate_request WHERE withdrawal_applied_at IS NOT NULL) THEN
  RAISE EXCEPTION 'C15 rollback refused: archive completed year-end withdrawals before removing withdrawal audit columns.';
 END IF;
END $c15$;
ALTER TABLE app.certificate_request DROP CONSTRAINT IF EXISTS ck_certificate_request_withdrawal_applied;
ALTER TABLE app.certificate_request DROP COLUMN IF EXISTS withdrawal_applied_at;
ALTER TABLE app.certificate_request DROP COLUMN IF EXISTS withdrawal_applied_by_user_id;
ALTER TABLE app.certificate_request DROP CONSTRAINT IF EXISTS ck_certificate_request_requester_kind;
ALTER TABLE app.certificate_request ADD CONSTRAINT ck_certificate_request_requester_kind CHECK (requester_kind IN ('STUDENT_SELF','SCHOOL_PARENT'));
ALTER TABLE app.admission_application DROP CONSTRAINT IF EXISTS fk_admission_application_enquiry;
ALTER TABLE app.admission_application DROP COLUMN IF EXISTS enquiry_id;
DROP TABLE IF EXISTS app.admission_document_checklist;
DROP TABLE IF EXISTS app.admission_enquiry;
COMMIT;
