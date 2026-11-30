BEGIN;
DO $$
BEGIN
 IF to_regclass('app.staff_attendance_correction_request') IS NULL OR to_regclass('app.staff_attendance_correction_decision') IS NULL
 THEN RAISE EXCEPTION 'C13_100_TABLES: correction ledger tables missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_staff_attendance_correction_request_immutable' AND NOT tgisinternal)
 THEN RAISE EXCEPTION 'C13_100_REQUEST_APPEND_ONLY: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_staff_attendance_correction_decision_immutable' AND NOT tgisinternal)
 THEN RAISE EXCEPTION 'C13_100_DECISION_APPEND_ONLY: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_staff_attendance_correction_no_self_approval' AND NOT tgisinternal)
 THEN RAISE EXCEPTION 'C13_100_NO_SELF_APPROVAL: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_staff_attendance_correction_one_decision')
 THEN RAISE EXCEPTION 'C13_100_SINGLE_DECISION: missing'; END IF;
 IF to_regclass('app.staff_daily_attendance_revision') IS NULL THEN
  RAISE EXCEPTION 'C13_100_REVISION_LEDGER: missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname='staff_attendance_correction_decision' AND c.relrowsecurity AND c.relforcerowsecurity)
 THEN RAISE EXCEPTION 'C13_100_DECISION_RLS: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname='staff_daily_attendance_revision' AND c.relrowsecurity AND c.relforcerowsecurity)
 THEN RAISE EXCEPTION 'C13_100_REVISION_RLS: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_staff_daily_attendance_revision_scope_guard' AND NOT tgisinternal)
 THEN RAISE EXCEPTION 'C13_100_REVISION_SCOPE: missing'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgname='trg_staff_daily_attendance_revision_immutable' AND NOT tgisinternal)
 THEN RAISE EXCEPTION 'C13_100_REVISION_IMMUTABLE: missing'; END IF;
 IF has_table_privilege('edu_app','app.staff_daily_attendance_revision','UPDATE')
    OR has_table_privilege('edu_app','app.staff_daily_attendance_revision','DELETE') THEN
  RAISE EXCEPTION 'C13_100_REVISION_NO_MUTATION: application role must not mutate approved revisions'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_daily_attendance_revision'::regclass
   AND confrelid='app.staff_daily_attendance'::regclass AND contype='f')
 THEN RAISE EXCEPTION 'C13_100_REVISION_ORIGINAL_LINK: revision must reference the original daily row'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_staff_daily_attendance_revision_request')
 THEN RAISE EXCEPTION 'C13_100_REVISION_APPEND: one revision per correction request required'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace WHERE s.nspname='app' AND c.relname='staff_attendance_correction_request' AND c.relrowsecurity AND c.relforcerowsecurity)
 THEN RAISE EXCEPTION 'C13_100_RLS: correction request must FORCE RLS'; END IF;
END $$;
ROLLBACK;
