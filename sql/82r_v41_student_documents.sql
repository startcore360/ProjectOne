-- Rollback for 82_v41_student_documents.sql.
BEGIN;
DROP TABLE IF EXISTS app.student_document;
DROP TABLE IF EXISTS app.student_document_type;
-- Remove document metadata before restoring the purpose CHECK. Physical blobs require the
-- configured storage operator's retention/cleanup procedure; SQL cannot delete object bytes.
DELETE FROM app.file_object WHERE purpose = 'STUDENT_DOCUMENT';
ALTER TABLE app.file_object DROP CONSTRAINT IF EXISTS ck_file_object_purpose;
ALTER TABLE app.file_object ADD CONSTRAINT ck_file_object_purpose CHECK (purpose IN (
  'MESSAGE_ATTACHMENT', 'ASSIGNMENT_SUBMISSION', 'STUDY_MATERIAL', 'STAFF_DOCUMENT',
  'POLICY', 'DEPARTMENT_DOCUMENT', 'ACCREDITATION', 'COMPLIANCE', 'LEAVE_DOCUMENT',
  'HALL_TICKET', 'COMMUNITY_MEDIA', 'IMPORT_SOURCE', 'EXPORT', 'PROFILE_PHOTO',
  'BRANDING', 'ATTENDANCE_UPLOAD', 'MARKS_SOURCE', 'SYLLABUS', 'CERTIFICATE',
  'CONSENT_FORM', 'SERVICE_RECORD'
));
COMMIT;
