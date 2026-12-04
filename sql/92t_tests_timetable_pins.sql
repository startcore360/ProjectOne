BEGIN;
DO $$
DECLARE v_forced boolean;
BEGIN
 IF to_regclass('app.timetable_pin') IS NULL THEN RAISE EXCEPTION 'C7_92_PIN_TABLE: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.timetable_pin'::regclass AND conname='ck_timetable_pin_target') THEN
  RAISE EXCEPTION 'C7_92_PIN_TARGET: exactly one class/group target is required';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.timetable_pin'::regclass AND tgname='trg_timetable_pin_scope_guard' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C7_92_PIN_ALLOCATION_GUARD: active allocation scope must be validated';
 END IF;
 IF position('TIMETABLE_PIN_TARGET_SESSION' IN pg_get_functiondef('app.fn_timetable_pin_scope_guard()'::regprocedure))=0 THEN
  RAISE EXCEPTION 'C7_92_PIN_SESSION_GUARD: pin target must belong to the selected academic session';
 END IF;
 IF position('NEW.status' IN pg_get_functiondef('app.fn_timetable_pin_scope_guard()'::regprocedure))=0 THEN
  RAISE EXCEPTION 'C7_92_PIN_DEACTIVATION: inactive pins must remain deactivatable after allocation changes';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_timetable_pin_section_period')
    OR NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_timetable_pin_group_period')
    OR NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_timetable_pin_room_period') THEN
  RAISE EXCEPTION 'C7_92_PIN_UNIQUENESS: class/group/room pins must not collide';
 END IF;
 SELECT relrowsecurity AND relforcerowsecurity INTO v_forced FROM pg_class WHERE oid='app.timetable_pin'::regclass;
 IF v_forced IS DISTINCT FROM true THEN RAISE EXCEPTION 'C7_92_RLS: pins must FORCE RLS'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='timetable_pin' AND policyname='p_tenant')
    OR NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='timetable_pin' AND policyname='p_institution') THEN
  RAISE EXCEPTION 'C7_92_POLICIES: tenant and institution policies are required';
 END IF;
END $$;
ROLLBACK;
