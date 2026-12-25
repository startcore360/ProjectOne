-- EDU 360 V4.1 / 159t — ck_file_object_purpose accepts every FilePurpose value (PAYSLIP and
-- STAFF_ATTENDANCE_SELFIE included), lists nothing twice, still refuses unknown values, and the
-- selfie / payslip-era companion checks still apply. Run with ON_ERROR_STOP; all rolled back.
BEGIN;

INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES
    ('c1590000-0000-0000-0000-00000000a000', 'STANDALONE_COLLEGE');
INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, created_by, updated_by) VALUES
    ('c1590000-0000-0000-0000-00000000a000', 'c1590000-0000-0000-0000-00000000a101', 'STAFF', 'Purpose Tester 159',
     '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');

DO $$
DECLARE
    -- Mirror of api/src/main/java/com/edu360/api/files/FilePurpose.java.
    v_enum  text[] := ARRAY[
        'STUDY_MATERIAL', 'ASSIGNMENT_SUBMISSION', 'SYLLABUS', 'STAFF_DOCUMENT', 'PAYSLIP', 'LEAVE_DOCUMENT',
        'ATTENDANCE_UPLOAD', 'ATTENDANCE_MEDICAL_EXEMPTION', 'ADMISSION_DOCUMENT', 'GRIEVANCE_EVIDENCE',
        'DISCIPLINARY_EVIDENCE', 'STAFF_ATTENDANCE_SELFIE', 'COMMUNITY_MEDIA'];
    v_def   text;
    v_value text;
    v_items text[];
BEGIN
    SELECT pg_get_constraintdef(oid) INTO v_def FROM pg_constraint
     WHERE conrelid = 'app.file_object'::regclass AND conname = 'ck_file_object_purpose';

    -- T159-01: every API purpose is allowed by the database.
    FOREACH v_value IN ARRAY v_enum LOOP
        IF position('''' || v_value || '''' IN v_def) = 0 THEN
            RAISE EXCEPTION 'T159-01 ck_file_object_purpose is missing FilePurpose.%: %', v_value, v_def;
        END IF;
    END LOOP;

    -- T159-02: no value is listed twice.
    SELECT array_agg(m[1]) INTO v_items FROM regexp_matches(v_def, '''([A-Z_]+)''', 'g') AS m;
    IF cardinality(v_items) <> (SELECT count(DISTINCT x) FROM unnest(v_items) x) THEN
        RAISE EXCEPTION 'T159-02 ck_file_object_purpose lists a value twice: %', v_def;
    END IF;
END $$;

-- T159-03: the regression itself: a JPEG check-in selfie row is accepted.
INSERT INTO app.file_object (tenant_id, file_id, purpose, storage_key, original_filename, content_type, size_bytes, sha256, uploaded_by, created_by, updated_by) VALUES
    ('c1590000-0000-0000-0000-00000000a000', 'c1590000-0000-0000-0000-00000000a301', 'STAFF_ATTENDANCE_SELFIE',
     'checkin/a301.jpg', 'a301.jpg', 'image/jpeg', 2048, repeat('0', 64),
     'c1590000-0000-0000-0000-00000000a101', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');

DO $$
BEGIN
    -- T159-04: an unknown purpose is still refused.
    BEGIN
        INSERT INTO app.file_object (tenant_id, file_id, purpose, storage_key, original_filename, content_type, size_bytes, sha256, uploaded_by, created_by, updated_by) VALUES
            ('c1590000-0000-0000-0000-00000000a000', 'c1590000-0000-0000-0000-00000000a302', 'NOT_A_PURPOSE',
             'x/a302.pdf', 'a302.pdf', 'application/pdf', 2048, repeat('0', 64),
             'c1590000-0000-0000-0000-00000000a101', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');
        RAISE EXCEPTION 'T159-04 unknown purpose NOT_A_PURPOSE was accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;

    -- T159-05: 76's selfie companion check still applies (a PDF selfie is refused).
    BEGIN
        INSERT INTO app.file_object (tenant_id, file_id, purpose, storage_key, original_filename, content_type, size_bytes, sha256, uploaded_by, created_by, updated_by) VALUES
            ('c1590000-0000-0000-0000-00000000a000', 'c1590000-0000-0000-0000-00000000a303', 'STAFF_ATTENDANCE_SELFIE',
             'checkin/a303.pdf', 'a303.pdf', 'application/pdf', 2048, repeat('0', 64),
             'c1590000-0000-0000-0000-00000000a101', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');
        RAISE EXCEPTION 'T159-05 STAFF_ATTENDANCE_SELFIE accepted a PDF';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
END $$;

ROLLBACK;
