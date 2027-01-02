BEGIN;

-- EX-03 / EX-04: a draft exam cycle or paper can be deleted, and an invigilator taken off a paper. The application
-- login had no DELETE right on these three tables. The guards below keep the rule in the database as well: only a
-- draft timetable loses papers. Marks, hall tickets, submissions and results still block a delete (RESTRICT keys).
GRANT DELETE ON app.exam_cycle, app.exam_schedule, app.exam_invigilator TO edu_app;

CREATE OR REPLACE FUNCTION app.fn_exam_draft_delete_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_status text;
BEGIN
    IF current_user <> 'edu_app' THEN
        RETURN OLD;  -- tenant data removal and maintenance run as other roles
    END IF;
    IF TG_TABLE_NAME = 'exam_cycle' THEN
        v_status := OLD.status;
    ELSE
        SELECT status INTO v_status FROM app.exam_cycle
         WHERE tenant_id = OLD.tenant_id AND exam_cycle_id = OLD.exam_cycle_id;
    END IF;
    IF v_status IS DISTINCT FROM 'DRAFT' THEN
        RAISE EXCEPTION 'EXAM_CYCLE_LOCKED: only a draft exam timetable can be deleted' USING ERRCODE = '23514';
    END IF;
    RETURN OLD;
END $$;

DROP TRIGGER IF EXISTS trg_exam_cycle_draft_delete ON app.exam_cycle;
CREATE TRIGGER trg_exam_cycle_draft_delete BEFORE DELETE ON app.exam_cycle
    FOR EACH ROW EXECUTE FUNCTION app.fn_exam_draft_delete_guard();
DROP TRIGGER IF EXISTS trg_exam_schedule_draft_delete ON app.exam_schedule;
CREATE TRIGGER trg_exam_schedule_draft_delete BEFORE DELETE ON app.exam_schedule
    FOR EACH ROW EXECUTE FUNCTION app.fn_exam_draft_delete_guard();

COMMIT;
