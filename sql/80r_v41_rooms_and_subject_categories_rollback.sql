BEGIN;
DO $guard$
BEGIN
 IF EXISTS(SELECT 1 FROM app.timetable_slot WHERE room_id IS NOT NULL) THEN
  RAISE EXCEPTION 'ROLLBACK_80_REFUSED: timetable slots reference named rooms; reassign them before rollback';
 END IF;
 IF EXISTS(SELECT 1 FROM app.room) THEN RAISE EXCEPTION 'ROLLBACK_80_REFUSED: named rooms exist; export/remove them before rollback'; END IF;
 IF EXISTS(SELECT 1 FROM app.subject WHERE category='LANGUAGE') THEN
  RAISE EXCEPTION 'ROLLBACK_80_REFUSED: LANGUAGE classifications cannot be reconstructed from is_elective';
 END IF;
END $guard$;
ALTER TABLE app.timetable_slot DROP CONSTRAINT IF EXISTS fk_timetable_slot_room;
ALTER TABLE app.timetable_slot DROP COLUMN IF EXISTS room_id;
ALTER TABLE app.subject DROP CONSTRAINT IF EXISTS ck_subject_elective_category;
ALTER TABLE app.subject DROP CONSTRAINT IF EXISTS ck_subject_category;
ALTER TABLE app.subject DROP COLUMN IF EXISTS category;
DROP TABLE IF EXISTS app.room;
COMMIT;
