-- Reviewer SQL checks for 82_v41_student_documents.sql. Intentionally not executed here.
DO $$
DECLARE v_table text; v_purpose_def text;
BEGIN
  FOREACH v_table IN ARRAY ARRAY['student_document_type','student_document'] LOOP
    IF NOT EXISTS (
      SELECT 1 FROM pg_class t JOIN pg_namespace n ON n.oid=t.relnamespace
       WHERE n.nspname='app' AND t.relname=v_table
         AND t.relrowsecurity AND t.relforcerowsecurity
    ) THEN
      RAISE EXCEPTION 'C3-82 % must have ENABLE and FORCE ROW LEVEL SECURITY', v_table;
    END IF;
    IF NOT EXISTS (
      SELECT 1 FROM pg_policies
       WHERE schemaname='app' AND tablename=v_table AND policyname='p_tenant'
    ) THEN
      RAISE EXCEPTION 'C3-82 % missing tenant policy', v_table;
    END IF;
  END LOOP;
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
     WHERE table_schema='app' AND table_name='student_document'
       AND column_name='scan_status' AND column_default LIKE '%PENDING%'
  ) THEN
    RAISE EXCEPTION 'C3-82 student document scan_status must default to PENDING';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conname='uq_student_document_student_type'
  ) THEN
    RAISE EXCEPTION 'C3-82 a student may have only one row per document checklist type';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conname='ck_student_document_verified_gate'
       AND pg_get_constraintdef(oid) LIKE '%CLEAN%'
       AND pg_get_constraintdef(oid) LIKE '%file_id IS NULL%'
  ) THEN
    RAISE EXCEPTION 'C3-82 VERIFIED must require CLEAN scan or in-person sighting';
  END IF;
  SELECT pg_get_constraintdef(oid) INTO v_purpose_def
    FROM pg_constraint
   WHERE conrelid='app.file_object'::regclass AND conname='ck_file_object_purpose';
  IF v_purpose_def IS NULL OR position('STUDENT_DOCUMENT' IN v_purpose_def)=0 THEN
    RAISE EXCEPTION 'C3-82 file purpose must allow STUDENT_DOCUMENT';
  END IF;
  IF position('STAFF_ATTENDANCE_SELFIE' IN v_purpose_def)=0 THEN
    RAISE EXCEPTION 'C3-82 must preserve the file purpose from migration 76: %', v_purpose_def;
  END IF;
  IF to_regclass('app.grievance_evidence') IS NOT NULL
     AND (position('GRIEVANCE_EVIDENCE' IN v_purpose_def)=0
       OR position('DISCIPLINARY_EVIDENCE' IN v_purpose_def)=0) THEN
    RAISE EXCEPTION 'C3-82 must preserve file purposes from migration 72: %', v_purpose_def;
  END IF;
END $$;
