-- Rollback for 82_v41_student_documents.sql.
BEGIN;
DROP TABLE IF EXISTS app.student_document;
DROP TABLE IF EXISTS app.student_document_type;
-- Remove document metadata before restoring the purpose CHECK. Physical blobs require the
-- configured storage operator's retention/cleanup procedure; SQL cannot delete object bytes.
DELETE FROM app.file_object WHERE purpose = 'STUDENT_DOCUMENT';
-- Remove only the purpose introduced by migration 82; preserve values from every other migration.
DO $purpose$
DECLARE v_def text; v_restored text;
BEGIN
  SELECT pg_get_constraintdef(oid) INTO v_def
    FROM pg_constraint
   WHERE conrelid = 'app.file_object'::regclass AND conname = 'ck_file_object_purpose';
  IF v_def IS NULL THEN
    RAISE EXCEPTION 'CK_FILE_OBJECT_PURPOSE_UNEXPECTED: <missing>';
  END IF;
  IF position('''STUDENT_DOCUMENT''' IN v_def) > 0 THEN
    v_restored := replace(replace(v_def, '''STUDENT_DOCUMENT''::text, ', ''),
                          ', ''STUDENT_DOCUMENT''::text', '');
    IF position('''STUDENT_DOCUMENT''' IN v_restored) > 0 THEN
      RAISE EXCEPTION 'CK_FILE_OBJECT_PURPOSE_UNEXPECTED: %', v_def;
    END IF;
    ALTER TABLE app.file_object DROP CONSTRAINT ck_file_object_purpose;
    EXECUTE 'ALTER TABLE app.file_object ADD CONSTRAINT ck_file_object_purpose ' || v_restored;
  END IF;
END $purpose$;
COMMIT;
