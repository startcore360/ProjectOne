BEGIN;
DO $guard$
BEGIN
 IF EXISTS(SELECT 1 FROM app.period_structure) OR EXISTS(SELECT 1 FROM app.class_group_member) OR EXISTS(SELECT 1 FROM app.class_group) THEN
  RAISE EXCEPTION 'ROLLBACK_79_REFUSED: configured schedules or class-group assignments exist; export/remove them before rollback';
 END IF;
END $guard$;
DROP TRIGGER IF EXISTS trg_class_group_member_session_guard ON app.class_group_member;
DROP FUNCTION IF EXISTS app.fn_class_group_member_session_guard();
DROP TRIGGER IF EXISTS trg_period_structure_session_guard ON app.period_structure;
DROP TRIGGER IF EXISTS trg_class_group_session_guard ON app.class_group;
DROP FUNCTION IF EXISTS app.fn_c2_session_institution_guard();
DROP TRIGGER IF EXISTS trg_period_slot_published_guard ON app.period_slot;
DROP TRIGGER IF EXISTS trg_period_slot_overlap_guard ON app.period_slot;
DROP TRIGGER IF EXISTS trg_period_structure_days_guard ON app.period_structure;
DROP FUNCTION IF EXISTS app.fn_period_slot_published_guard();
DROP FUNCTION IF EXISTS app.fn_period_slot_overlap_guard();
DROP FUNCTION IF EXISTS app.fn_period_structure_days_guard();
DROP TABLE IF EXISTS app.period_slot;
DROP TABLE IF EXISTS app.period_structure;
DROP TABLE IF EXISTS app.class_group_member;
DROP TABLE IF EXISTS app.class_group;
COMMIT;
