-- EDU 360 V4.1 / 112 — reconcile ck_file_object_purpose with api/.../files/FilePurpose.java.
--
-- WHY: several migrations rebuild ck_file_object_purpose by restating the whole list. 63 added
-- ADMISSION_DOCUMENT, but 66 and 72 later restated the list without it, so after a full build an
-- admission upload (FilePurpose.ADMISSION_DOCUMENT) is refused by the database. 63, 66 and 72 are
-- applied history and are not edited.
--
-- HOW: every value the API enum can write is added to whatever list is current (the same
-- append-to-current-list style 76 uses), never by restating the list. The values this migration
-- actually added are recorded in the constraint's comment ("EDU360_77_ADDED:<v1>,<v2>") so that
-- 77r removes exactly those values and nothing else. Companion content-type / size checks belong
-- to the migrations that own each purpose (63, 66, 72, 76) and are not created here.
-- Guarded: a second apply finds nothing missing and changes nothing.
--
-- Keep v_required in step with FilePurpose.java whenever a value is added there.
BEGIN;

DO $purpose$
DECLARE
    v_required text[] := ARRAY[
        'STUDY_MATERIAL', 'ASSIGNMENT_SUBMISSION', 'SYLLABUS', 'STAFF_DOCUMENT', 'ATTENDANCE_UPLOAD',
        'ATTENDANCE_MEDICAL_EXEMPTION', 'ADMISSION_DOCUMENT', 'GRIEVANCE_EVIDENCE',
        'DISCIPLINARY_EVIDENCE', 'STAFF_ATTENDANCE_SELFIE'];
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
        -- Keep values recorded by an earlier apply that are still in the list (the comment
        -- survives as long as the constraint is not rebuilt by another migration).
        IF v_comment LIKE 'EDU360_77_ADDED:%' THEN
            v_recorded := string_to_array(substr(v_comment, length('EDU360_77_ADDED:') + 1), ',');
        END IF;
        ALTER TABLE app.file_object DROP CONSTRAINT ck_file_object_purpose;
        EXECUTE 'ALTER TABLE app.file_object ADD CONSTRAINT ck_file_object_purpose ' || v_new_def;
        EXECUTE format('COMMENT ON CONSTRAINT ck_file_object_purpose ON app.file_object IS %L',
                       'EDU360_77_ADDED:' || array_to_string(
                           ARRAY(SELECT DISTINCT unnest(v_recorded || v_added) ORDER BY 1), ','));
    END IF;
END $purpose$;

COMMIT;
