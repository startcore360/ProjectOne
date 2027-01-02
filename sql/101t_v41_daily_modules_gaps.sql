-- C14 migration contract checks for sql/101_v41_daily_modules_gaps.sql.
-- Run by the reviewer after applying the migration; this file is intentionally not executed here.
BEGIN;

DO $$
BEGIN
    IF to_regclass('app.hall_ticket_check_policy') IS NULL THEN
        RAISE EXCEPTION 'C14-101: hall_ticket_check_policy table is missing';
    END IF;
    IF to_regclass('app.hall_ticket_override') IS NULL THEN
        RAISE EXCEPTION 'C14-101: hall_ticket_override table is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid='app.hall_ticket_check_policy'::regclass
           AND conname='ck_hall_ticket_check_policy_version'
    ) THEN
        RAISE EXCEPTION 'C14-101: policy row-version guard is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid='app.hall_ticket_override'::regclass
           AND conname='ck_hall_ticket_override_reason'
    ) THEN
        RAISE EXCEPTION 'C14-101: override reason guard is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
         WHERE n.nspname='app' AND c.relname='hall_ticket_override' AND c.relrowsecurity
    ) THEN
        RAISE EXCEPTION 'C14-101: override table RLS is not enabled';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_trigger
         WHERE tgrelid='app.hall_ticket_override'::regclass
           AND tgname='trg_hall_ticket_override_immutable' AND NOT tgisinternal
    ) THEN
        RAISE EXCEPTION 'C14-101: override audit immutability trigger is missing';
    END IF;
END $$;

ROLLBACK;
