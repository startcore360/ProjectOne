-- EDU 360 V4.1 / 159 — put back every upload type the API can write into ck_file_object_purpose.
--
-- WHY: on dev databases, docker/postgres/provision-edu-app.ps1 re-ran 63 on every start. 63 drops
-- ck_file_object_purpose and restates its own old list, so it silently removed what 66, 72, 76, 89
-- and 112 had added (those are recorded as applied and never run again). Check-in selfies, payslips,
-- grievance / disciplinary evidence and medical exemption files were then refused with HTTP 422.
-- The provisioning script now skips 63 once its tables exist; this migration repairs databases that
-- were already reset. 112's list also left out PAYSLIP (added by 89), so 112 alone could not repair it.
--
-- HOW: same append-to-current-list method as 76, 89 and 112, never restating the list. The values this
-- migration actually added are recorded in the constraint comment ("EDU360_159_ADDED:<v1>,<v2>") so
-- 159r removes exactly those. On a clean build nothing is missing and nothing changes (the constraint
-- and 112's comment are left untouched). Companion content-type / size checks stay with the migrations
-- that own each purpose. Guarded: a second apply changes nothing.
--
-- Keep v_required in step with api/src/main/java/com/edu360/api/files/FilePurpose.java.
BEGIN;

DO $purpose$
DECLARE
    v_required text[] := ARRAY[
        'STUDY_MATERIAL', 'ASSIGNMENT_SUBMISSION', 'SYLLABUS', 'STAFF_DOCUMENT', 'PAYSLIP', 'LEAVE_DOCUMENT',
        'ATTENDANCE_UPLOAD', 'ATTENDANCE_MEDICAL_EXEMPTION', 'ADMISSION_DOCUMENT', 'GRIEVANCE_EVIDENCE',
        'DISCIPLINARY_EVIDENCE', 'STAFF_ATTENDANCE_SELFIE', 'COMMUNITY_MEDIA'];
    v_def      text;
    v_new_def  text;
    v_comment  text;
    v_recorded text[] := ARRAY[]::text[];
    v_added    text[] := ARRAY[]::text[];
    v_value    text;
BEGIN
    SELECT pg_get_constraintdef(c.oid), obj_description(c.oid, 'pg_constraint')
      INTO v_def, v_comment
      FROM pg_constraint c
     WHERE c.conrelid = 'app.file_object'::regclass AND c.conname = 'ck_file_object_purpose';
    IF v_def IS NULL OR position('ARRAY[' IN v_def) = 0 THEN
        RAISE EXCEPTION 'CK_FILE_OBJECT_PURPOSE_UNEXPECTED: %', coalesce(v_def, '<missing>');
    END IF;

    v_new_def := v_def;
    FOREACH v_value IN ARRAY v_required LOOP
        IF position('''' || v_value || '''' IN v_new_def) = 0 THEN
            v_new_def := replace(v_new_def, 'ARRAY[', 'ARRAY[''' || v_value || '''::text, ');
            v_added := v_added || v_value;
        END IF;
    END LOOP;

    IF cardinality(v_added) > 0 THEN
        IF v_comment LIKE 'EDU360_159_ADDED:%' THEN
            v_recorded := string_to_array(substr(v_comment, length('EDU360_159_ADDED:') + 1), ',');
        END IF;
        ALTER TABLE app.file_object DROP CONSTRAINT ck_file_object_purpose;
        EXECUTE 'ALTER TABLE app.file_object ADD CONSTRAINT ck_file_object_purpose ' || v_new_def;
        EXECUTE format('COMMENT ON CONSTRAINT ck_file_object_purpose ON app.file_object IS %L',
                       'EDU360_159_ADDED:' || array_to_string(
                           ARRAY(SELECT DISTINCT unnest(v_recorded || v_added) ORDER BY 1), ','));
    END IF;
END $purpose$;

COMMIT;
