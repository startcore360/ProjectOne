BEGIN;
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['app.exam_cycle','app.exam_schedule','app.exam_invigilator'] LOOP
        IF NOT has_table_privilege('edu_app', t, 'DELETE') THEN
            RAISE EXCEPTION 'EXAM_DELETE_GAP: edu_app cannot delete from %', t;
        END IF;
    END LOOP;
    IF has_table_privilege('edu_app', 'app.exam_mark', 'DELETE') THEN
        RAISE EXCEPTION 'EXAM_DELETE_LEAK: edu_app must never delete marks';
    END IF;
    IF (SELECT count(*) FROM pg_trigger WHERE tgname IN ('trg_exam_cycle_draft_delete','trg_exam_schedule_draft_delete')) <> 2 THEN
        RAISE EXCEPTION 'EXAM_DELETE_GUARD_GAP: the draft-only guards are missing';
    END IF;
END$$;
ROLLBACK;
