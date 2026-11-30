BEGIN;
DO $$
DECLARE n integer;
BEGIN
 IF to_regclass('app.subject_weekly_requirement') IS NULL
    OR to_regclass('app.teacher_availability') IS NULL
    OR to_regclass('app.timetable_substitute_suggestion') IS NULL THEN
  RAISE EXCEPTION 'C7_90_TABLES: requirement, availability or substitute suggestion table missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.subject_weekly_requirement'::regclass AND conname='ck_subject_weekly_requirement_room') THEN
  RAISE EXCEPTION 'C7_90_ROOM_KIND: optional required room kind must use the room catalogue';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.subject_weekly_requirement'::regclass AND conname='uq_subject_weekly_requirement_scope') THEN
  RAISE EXCEPTION 'C7_90_REQUIREMENT_UNIQUENESS: one weekly requirement per allocation is required';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.subject_weekly_requirement'::regclass AND conname='fk_subject_weekly_requirement_allocation') THEN
  RAISE EXCEPTION 'C7_90_ALLOCATION_FK: requirements must reference an existing institution allocation';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.teacher_availability'::regclass AND conname='uq_teacher_availability_scope') THEN
  RAISE EXCEPTION 'C7_90_TEACHER_UNIQUENESS: one availability profile per teacher and session is required';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.teacher_availability'::regclass AND conname='ck_teacher_availability_unavailable') THEN
  RAISE EXCEPTION 'C7_90_UNAVAILABLE_SLOTS: unavailable day/period payload must be an array';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_substitute_suggestion'::regclass AND conname='fk_timetable_substitute_suggestion_allocation')
    OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_substitute_suggestion'::regclass AND conname='fk_timetable_substitute_suggestion_staff')
    OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_substitute_suggestion'::regclass AND conname='uq_timetable_substitute_suggestion_batch') THEN
  RAISE EXCEPTION 'C7_90_SUBSTITUTE_RECORDS: each suggestion must be a separate allocation-scoped record';
 END IF;
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace
  WHERE s.nspname='app' AND c.relname IN ('subject_weekly_requirement','teacher_availability','timetable_substitute_suggestion')
    AND c.relrowsecurity AND c.relforcerowsecurity;
 IF n<>3 THEN RAISE EXCEPTION 'C7_90_RLS: all three tables must FORCE RLS';
 END IF;
 IF EXISTS(SELECT 1 FROM (VALUES ('subject_weekly_requirement'),('teacher_availability'),('timetable_substitute_suggestion')) AS t(tablename)
  WHERE NOT EXISTS(SELECT 1 FROM pg_policies p WHERE p.schemaname='app' AND p.tablename=t.tablename AND p.policyname='p_tenant')
     OR NOT EXISTS(SELECT 1 FROM pg_policies p WHERE p.schemaname='app' AND p.tablename=t.tablename AND p.policyname='p_institution')) THEN
  RAISE EXCEPTION 'C7_90_POLICIES: tenant and institution policies are required';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='ix_subject_weekly_requirement_session')
    OR NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='ix_teacher_availability_session')
    OR NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='ix_timetable_substitute_suggestion_date') THEN
  RAISE EXCEPTION 'C7_90_INDEXES: timetable setup or substitute lookup indexes are missing';
 END IF;
END $$;
ROLLBACK;
