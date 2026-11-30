BEGIN;
DO $guard$
BEGIN
 IF EXISTS(SELECT 1 FROM app.timetable_slot WHERE room_id IS NOT NULL)
    AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='room_number') THEN
  RAISE EXCEPTION 'ROLLBACK_80_REFUSED: timetable slots reference C2 rooms; reassign them before rollback';
 END IF;
 IF EXISTS(SELECT 1 FROM app.room WHERE name IS NOT NULL)
    AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='room_number') THEN
  RAISE EXCEPTION 'ROLLBACK_80_REFUSED: C2 room records exist; export/remove them before rollback';
 END IF;
 IF EXISTS(SELECT 1 FROM app.subject WHERE category='LANGUAGE') THEN
  RAISE EXCEPTION 'ROLLBACK_80_REFUSED: LANGUAGE classifications cannot be reconstructed from is_elective';
 END IF;
END
$guard$;

-- If migration 65 created the legacy room table, it owns that table and
-- timetable_slot.room_id. Remove only C2's additive name/kind fields.
DO $room_rollback$
BEGIN
 IF to_regclass('app.room') IS NOT NULL THEN
  IF EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='room_number') THEN
   DROP TRIGGER IF EXISTS trg_touch ON app.room;
   ALTER TABLE app.room DROP CONSTRAINT IF EXISTS uq_room_name;
   ALTER TABLE app.room DROP CONSTRAINT IF EXISTS ck_room_name;
   ALTER TABLE app.room DROP CONSTRAINT IF EXISTS ck_room_kind;
   ALTER TABLE app.room DROP COLUMN IF EXISTS name;
   ALTER TABLE app.room DROP COLUMN IF EXISTS kind;
  ELSE
   ALTER TABLE app.timetable_slot DROP CONSTRAINT IF EXISTS fk_timetable_slot_room;
   ALTER TABLE app.timetable_slot DROP COLUMN IF EXISTS room_id;
   DROP TABLE app.room;
  END IF;
 END IF;
END
$room_rollback$;

ALTER TABLE app.subject DROP CONSTRAINT IF EXISTS ck_subject_elective_category;
ALTER TABLE app.subject DROP CONSTRAINT IF EXISTS ck_subject_category;
ALTER TABLE app.subject DROP COLUMN IF EXISTS category;
COMMIT;
