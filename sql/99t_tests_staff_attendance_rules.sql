BEGIN;
DO $$
DECLARE n integer;
BEGIN
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace
  WHERE s.nspname='app' AND c.relname IN ('staff_attendance_rule','staff_daily_attendance');
 IF n<>2 THEN RAISE EXCEPTION 'C13_99_TABLES: expected two attendance tables, found %',n; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname='staff_daily_attendance' AND c.relrowsecurity AND c.relforcerowsecurity)
 THEN RAISE EXCEPTION 'C13_99_RLS: daily attendance must FORCE RLS'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_daily_attendance'::regclass AND conname='uq_staff_daily_attendance_day')
 THEN RAISE EXCEPTION 'C13_99_IDEMPOTENCY: one row per tenant staff day is required'; END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='staff_daily_attendance' AND column_name='is_finalized')
 THEN RAISE EXCEPTION 'C13_99_FINALIZATION: finalization marker missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_daily_attendance'::regclass AND conname='ck_staff_daily_attendance_status')
 THEN RAISE EXCEPTION 'C13_99_STATUS: status domain missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_attendance_rule'::regclass AND conname='ck_staff_attendance_rule_minutes')
 THEN RAISE EXCEPTION 'C13_99_BOUNDARIES: configurable minute bounds missing'; END IF;
 IF to_regprocedure('app.fn_staff_attendance_eod(uuid,uuid,uuid,date,timestamptz,timestamptz,boolean,boolean,uuid)') IS NULL
 THEN RAISE EXCEPTION 'C13_99_EOD: idempotent EOD function missing'; END IF;
END $$;
ROLLBACK;
