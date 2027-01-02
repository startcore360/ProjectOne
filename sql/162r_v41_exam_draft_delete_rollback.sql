BEGIN;
DROP TRIGGER IF EXISTS trg_exam_schedule_draft_delete ON app.exam_schedule;
DROP TRIGGER IF EXISTS trg_exam_cycle_draft_delete ON app.exam_cycle;
DROP FUNCTION IF EXISTS app.fn_exam_draft_delete_guard();
REVOKE DELETE ON app.exam_cycle, app.exam_schedule, app.exam_invigilator FROM edu_app;
COMMIT;
