-- EDU 360 V4.1 / 77t — ck_file_object_purpose accepts every FilePurpose value the API can write,
-- still refuses unknown values, and keeps the per-purpose companion checks. Run with
-- ON_ERROR_STOP; everything is rolled back at the end.
BEGIN;

INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES
    ('c7700000-0000-0000-0000-00000000a000', 'STANDALONE_COLLEGE');
INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, created_by, updated_by) VALUES
    ('c7700000-0000-0000-0000-00000000a000', 'c7700000-0000-0000-0000-00000000a101', 'STAFF', 'Purpose Tester',
     '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');

DO $$
DECLARE
    -- Mirror of api/src/main/java/com/edu360/api/files/FilePurpose.java.
    v_enum  text[] := ARRAY[
        'STUDY_MATERIAL', 'ASSIGNMENT_SUBMISSION', 'SYLLABUS', 'STAFF_DOCUMENT', 'ATTENDANCE_UPLOAD',
        'ATTENDANCE_MEDICAL_EXEMPTION', 'ADMISSION_DOCUMENT', 'GRIEVANCE_EVIDENCE',
        'DISCIPLINARY_EVIDENCE', 'STAFF_ATTENDANCE_SELFIE'];
    v_def   text;
    v_value text;
    v_items text[];
BEGIN
    SELECT pg_get_constraintdef(oid) INTO v_def FROM pg_constraint
     WHERE conrelid = 'app.file_object'::regclass AND conname = 'ck_file_object_purpose';

    -- T77-01: every API purpose is allowed by the database.
    FOREACH v_value IN ARRAY v_enum LOOP
        IF position('''' || v_value || '''' IN v_def) = 0 THEN
            RAISE EXCEPTION 'T77-01 ck_file_object_purpose is missing FilePurpose.%: %', v_value, v_def;
        END IF;
    END LOOP;

    -- T77-02: no value is listed twice (append-only edits must not duplicate).
    SELECT array_agg(m[1]) INTO v_items FROM regexp_matches(v_def, '''([A-Z_]+)''', 'g') AS m;
    IF cardinality(v_items) <> (SELECT count(DISTINCT x) FROM unnest(v_items) x) THEN
        RAISE EXCEPTION 'T77-02 ck_file_object_purpose lists a value twice: %', v_def;
    END IF;

    -- T77-03: the original 01_schema values are all still present (nothing was dropped).
    FOREACH v_value IN ARRAY ARRAY['MESSAGE_ATTACHMENT', 'POLICY', 'DEPARTMENT_DOCUMENT', 'ACCREDITATION',
        'COMPLIANCE', 'LEAVE_DOCUMENT', 'HALL_TICKET', 'COMMUNITY_MEDIA', 'IMPORT_SOURCE', 'EXPORT',
        'PROFILE_PHOTO', 'BRANDING', 'MARKS_SOURCE', 'CERTIFICATE', 'CONSENT_FORM', 'SERVICE_RECORD'] LOOP
        IF position('''' || v_value || '''' IN v_def) = 0 THEN
            RAISE EXCEPTION 'T77-03 ck_file_object_purpose lost base value %', v_value;
        END IF;
    END LOOP;
END $$;

-- T77-04: the regression itself: an admission document row is accepted.
INSERT INTO app.file_object (tenant_id, file_id, purpose, storage_key, original_filename, content_type, size_bytes, sha256, uploaded_by, created_by, updated_by) VALUES
    ('c7700000-0000-0000-0000-00000000a000', 'c7700000-0000-0000-0000-00000000a301', 'ADMISSION_DOCUMENT',
     'admission/a301.pdf', 'a301.pdf', 'application/pdf', 2048, repeat('0', 64),
     'c7700000-0000-0000-0000-00000000a101', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');

DO $$
BEGIN
    -- T77-05: an unknown purpose is still refused.
    BEGIN
        INSERT INTO app.file_object (tenant_id, file_id, purpose, storage_key, original_filename, content_type, size_bytes, sha256, uploaded_by, created_by, updated_by) VALUES
            ('c7700000-0000-0000-0000-00000000a000', 'c7700000-0000-0000-0000-00000000a302', 'NOT_A_PURPOSE',
             'x/a302.pdf', 'a302.pdf', 'application/pdf', 2048, repeat('0', 64),
             'c7700000-0000-0000-0000-00000000a101', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');
        RAISE EXCEPTION 'T77-05 unknown purpose NOT_A_PURPOSE was accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;

    -- T77-06: 63's admission companion check still applies (content type / 5 MiB).
    BEGIN
        INSERT INTO app.file_object (tenant_id, file_id, purpose, storage_key, original_filename, content_type, size_bytes, sha256, uploaded_by, created_by, updated_by) VALUES
            ('c7700000-0000-0000-0000-00000000a000', 'c7700000-0000-0000-0000-00000000a303', 'ADMISSION_DOCUMENT',
             'admission/a303.txt', 'a303.txt', 'text/plain', 2048, repeat('0', 64),
             'c7700000-0000-0000-0000-00000000a101', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');
        RAISE EXCEPTION 'T77-06 ADMISSION_DOCUMENT accepted a text/plain file';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
END $$;

ROLLBACK;
