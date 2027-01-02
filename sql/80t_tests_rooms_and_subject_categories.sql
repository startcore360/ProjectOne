BEGIN;
DO $$
DECLARE
 v_forced boolean;
 v_capacity_definition text;
BEGIN
 IF to_regclass('app.room') IS NULL THEN RAISE EXCEPTION 'C2_80_ROOM_TABLE: app.room missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='name') THEN RAISE EXCEPTION 'C2_80_ROOM_NAME: required name column missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='kind') THEN RAISE EXCEPTION 'C2_80_ROOM_KIND: required kind column missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='timetable_slot' AND column_name='room_id') THEN RAISE EXCEPTION 'C2_80_ROOM_LINK: room_id missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='timetable_slot' AND column_name='room_label') THEN RAISE EXCEPTION 'C2_80_LEGACY_LABEL: room_label must remain'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='subject' AND column_name='category' AND is_nullable='NO') THEN RAISE EXCEPTION 'C2_80_SUBJECT_CATEGORY: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.subject'::regclass AND conname='ck_subject_elective_category') THEN RAISE EXCEPTION 'C2_80_ELECTIVE_COMPATIBILITY: constraint missing'; END IF;
 IF EXISTS(SELECT 1 FROM app.subject WHERE is_elective IS DISTINCT FROM (category='OPTIONAL')) THEN RAISE EXCEPTION 'C2_80_SUBJECT_BACKFILL: legacy elective/category values are inconsistent'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.room'::regclass AND conname='ck_room_name')
    OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.room'::regclass AND conname='ck_room_kind')
    OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.room'::regclass AND conname='uq_room_name') THEN
  RAISE EXCEPTION 'C2_80_ROOM_CONSTRAINTS: name/kind constraints missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.room'::regclass AND conname='fk_room_tenant')
    OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.room'::regclass AND conname='ck_room_updated') THEN
  RAISE EXCEPTION 'C2_80_ROOM_AUDIT: tenant foreign key or audit timestamp check missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_slot'::regclass AND conname='fk_timetable_slot_room') THEN RAISE EXCEPTION 'C2_80_ROOM_FK: institution-scoped room link missing'; END IF;
 SELECT relrowsecurity AND relforcerowsecurity INTO v_forced FROM pg_class WHERE oid='app.room'::regclass;
 IF v_forced IS DISTINCT FROM true THEN RAISE EXCEPTION 'C2_80_RLS: FORCE RLS missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='room' AND policyname='p_tenant')
    OR NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='room' AND policyname='p_institution') THEN
  RAISE EXCEPTION 'C2_80_RLS_POLICIES: tenant or institution policy missing';
 END IF;

 -- When 65 ran first, its schema must remain intact alongside the C2 columns.
 IF EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='room_number') THEN
  IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='room_number')
     OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='building')
     OR NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='room_type') THEN
   RAISE EXCEPTION 'C2_80_65_COMPAT: legacy room_number/building/room_type columns were not preserved';
  END IF;
  -- 118 later makes the legacy room columns optional together; until then capacity must stay mandatory.
  IF EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='room_number' AND is_nullable='NO')
     AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='room' AND column_name='capacity' AND is_nullable='NO') THEN
   RAISE EXCEPTION 'C2_80_65_COMPAT: migration 65 positive mandatory capacity semantics were changed';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.room'::regclass AND conname='uq_room_number') THEN
   RAISE EXCEPTION 'C2_80_65_COMPAT: legacy room-number uniqueness was lost';
  END IF;
  SELECT pg_get_constraintdef(oid) INTO v_capacity_definition
    FROM pg_constraint WHERE conrelid='app.room'::regclass AND conname='ck_room_capacity';
  IF v_capacity_definition IS NULL OR v_capacity_definition NOT LIKE '%capacity >= 1%' OR v_capacity_definition NOT LIKE '%capacity <= 10000%' THEN
   RAISE EXCEPTION 'C2_80_65_COMPAT: migration 65 capacity rule was changed';
  END IF;
 END IF;
END $$;
ROLLBACK;
