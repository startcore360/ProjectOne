-- EDU 360 V4.1 / 112r — undo 112: remove from ck_file_object_purpose exactly the values 77 added,
-- as recorded in the constraint comment ("EDU360_77_ADDED:<v1>,<v2>"). With no record (77 never
-- added anything, or a later migration rebuilt the constraint) this is a no-op.
-- Refuses rather than orphan rows: files stored under a value being removed must be dealt with
-- (exported / removed) first.
BEGIN;

DO $purpose$
DECLARE
    v_def      text;
    v_comment  text;
    v_restored text;
    v_values   text[];
    v_value    text;
BEGIN
    SELECT pg_get_constraintdef(c.oid), obj_description(c.oid, 'pg_constraint')
      INTO v_def, v_comment
      FROM pg_constraint c
     WHERE c.conrelid = 'app.file_object'::regclass AND c.conname = 'ck_file_object_purpose';
    IF v_def IS NULL OR v_comment IS NULL OR v_comment NOT LIKE 'EDU360_77_ADDED:%' THEN
        RETURN;
    END IF;
    v_values := string_to_array(substr(v_comment, length('EDU360_77_ADDED:') + 1), ',');

    IF EXISTS (SELECT 1 FROM app.file_object WHERE purpose = ANY (v_values)) THEN
        RAISE EXCEPTION 'ROLLBACK_112_REFUSED: app.file_object rows exist with purpose in %', v_values;
    END IF;

    v_restored := v_def;
    FOREACH v_value IN ARRAY v_values LOOP
        v_restored := replace(replace(v_restored, '''' || v_value || '''::text, ', ''),
                              ', ''' || v_value || '''::text', '');
        IF position('''' || v_value || '''' IN v_restored) > 0 THEN
            RAISE EXCEPTION 'CK_FILE_OBJECT_PURPOSE_UNEXPECTED: %', v_def;
        END IF;
    END LOOP;

    ALTER TABLE app.file_object DROP CONSTRAINT ck_file_object_purpose;
    EXECUTE 'ALTER TABLE app.file_object ADD CONSTRAINT ck_file_object_purpose ' || v_restored;
END $purpose$;

COMMIT;
