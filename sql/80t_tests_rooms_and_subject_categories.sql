BEGIN;
DO $$
DECLARE n integer;
BEGIN
 IF NOT EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname='room') THEN RAISE EXCEPTION 'C2_80_ROOM_TABLE: app.room missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='timetable_slot' AND column_name='room_id') THEN RAISE EXCEPTION 'C2_80_ROOM_LINK: room_id missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='timetable_slot' AND column_name='room_label') THEN RAISE EXCEPTION 'C2_80_LEGACY_LABEL: room_label must remain'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='subject' AND column_name='category') THEN RAISE EXCEPTION 'C2_80_SUBJECT_CATEGORY: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.subject'::regclass AND conname='ck_subject_elective_category') THEN RAISE EXCEPTION 'C2_80_ELECTIVE_COMPATIBILITY: constraint missing'; END IF;
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname='room' AND c.relrowsecurity AND c.relforcerowsecurity;
 IF n<>1 THEN RAISE EXCEPTION 'C2_80_RLS: FORCE RLS missing'; END IF;
END $$;
ROLLBACK;
