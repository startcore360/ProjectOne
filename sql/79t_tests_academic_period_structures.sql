BEGIN;
DO $$
DECLARE n integer;
BEGIN
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace
  WHERE s.nspname='app' AND c.relname IN ('class_group','class_group_member','period_structure','period_slot');
 IF n<>4 THEN RAISE EXCEPTION 'C2_79_TABLES: expected four tables, found %',n; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_class_group_member_class') THEN RAISE EXCEPTION 'C2_79_CLASS_UNIQUENESS: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_period_slot_period_no') THEN RAISE EXCEPTION 'C2_79_PERIOD_UNIQUENESS: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_period_slot_overlap_guard' AND NOT tgisinternal) THEN RAISE EXCEPTION 'C2_79_ORDER_AND_OVERLAP_GUARD: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.period_slot'::regclass AND conname='ck_period_slot_time') THEN RAISE EXCEPTION 'C2_79_TIME_ORDER: end-after-start constraint missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.period_slot'::regclass AND conname='ck_period_slot_period_no') THEN RAISE EXCEPTION 'C2_79_PERIOD_NUMBER_REQUIRED: non-break periods require a number'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.period_structure'::regclass AND conname='ck_period_structure_days') THEN RAISE EXCEPTION 'C2_79_WORKING_DAYS_RANGE: working-day range constraint missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_period_structure_days_guard' AND NOT tgisinternal) THEN RAISE EXCEPTION 'C2_79_WORKING_DAYS_GUARD: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_period_slot_published_guard' AND NOT tgisinternal) THEN RAISE EXCEPTION 'C2_79_PUBLISHED_GUARD: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_class_group_session_guard' AND NOT tgisinternal) OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_period_structure_session_guard' AND NOT tgisinternal) OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_class_group_member_session_guard' AND NOT tgisinternal) THEN RAISE EXCEPTION 'C2_79_SESSION_INSTITUTION_GUARD: missing'; END IF;
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace
  WHERE s.nspname='app' AND c.relname IN ('class_group','class_group_member','period_structure','period_slot') AND c.relrowsecurity AND c.relforcerowsecurity;
 IF n<>4 THEN RAISE EXCEPTION 'C2_79_RLS: expected FORCE RLS on four tables, found %',n; END IF;
END $$;
ROLLBACK;
