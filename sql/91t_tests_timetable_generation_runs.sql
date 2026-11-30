BEGIN;
DO $$
DECLARE v_teacher text; v_room text; v_forced boolean;
BEGIN
 IF to_regclass('app.timetable_generation_run') IS NULL THEN RAISE EXCEPTION 'C7_91_RUN_TABLE: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='timetable_generation_run' AND column_name='department_id')
    OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_generation_run'::regclass AND conname='fk_timetable_generation_run_department') THEN
  RAISE EXCEPTION 'C7_91_DEPARTMENT_SCOPE: department-scoped generation runs must retain their authority scope';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_generation_run'::regclass
                AND conname='ck_timetable_generation_run_scope'
                AND pg_get_constraintdef(oid) LIKE '%DEPARTMENT%') THEN
  RAISE EXCEPTION 'C7_91_DEPARTMENT_SCOPE_CHECK: department regeneration scope must be valid';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_generation_run'::regclass
                AND conname='ck_timetable_generation_run_status'
                AND pg_get_constraintdef(oid) LIKE '%SUPERSEDED%') THEN
  RAISE EXCEPTION 'C7_91_RUN_HISTORY: superseded generation runs must be represented';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='timetable_generation_run' AND column_name='valid_from')
    OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_generation_run'::regclass AND conname='ck_timetable_generation_run_dates') THEN
  RAISE EXCEPTION 'C7_91_VALIDITY: generation validity window must be retained for publication revalidation';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='timetable_slot' AND column_name='generation_run_id') THEN
  RAISE EXCEPTION 'C7_91_SLOT_LINK: generation_run_id missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_slot'::regclass AND conname='fk_timetable_slot_generation_run') THEN
  RAISE EXCEPTION 'C7_91_SLOT_FK: generation run link missing';
 END IF;
 SELECT pg_get_constraintdef(oid) INTO v_teacher FROM pg_constraint
  WHERE conrelid='app.timetable_slot'::regclass AND conname='ex_timetable_teacher_no_overlap';
 SELECT pg_get_constraintdef(oid) INTO v_room FROM pg_constraint
  WHERE conrelid='app.timetable_slot'::regclass AND conname='ex_timetable_room_no_overlap';
 IF v_teacher IS NULL OR v_teacher NOT LIKE '%generation_run_id IS NULL%' OR v_teacher NOT LIKE '%PUBLISHED%' THEN
  RAISE EXCEPTION 'C7_91_TEACHER_DRAFT_POLICY: generated drafts must be reviewable while manual drafts and published slots remain protected';
 END IF;
 IF v_room IS NULL OR v_room NOT LIKE '%generation_run_id IS NULL%' OR v_room NOT LIKE '%PUBLISHED%' THEN
  RAISE EXCEPTION 'C7_91_ROOM_DRAFT_POLICY: generated drafts must be reviewable while manual drafts and published slots remain protected';
 END IF;
 SELECT relrowsecurity AND relforcerowsecurity INTO v_forced
  FROM pg_class WHERE oid='app.timetable_generation_run'::regclass;
 IF v_forced IS DISTINCT FROM true THEN RAISE EXCEPTION 'C7_91_RLS: generation runs must FORCE RLS'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='timetable_generation_run' AND policyname='p_tenant')
    OR NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='timetable_generation_run' AND policyname='p_institution') THEN
  RAISE EXCEPTION 'C7_91_POLICIES: tenant and institution policies are required';
 END IF;
END $$;
ROLLBACK;
