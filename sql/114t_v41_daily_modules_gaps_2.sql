-- C14 migration contract checks for sql/114_v41_daily_modules_gaps_2.sql.
-- Run after applying the migration; intentionally not executed by this agent.
BEGIN;

DO $$
DECLARE definition text;
BEGIN
    SELECT pg_get_viewdef('app.v_attendance_percentage'::regclass,true) INTO definition;
    IF definition NOT ILIKE '%attendance_correction%' THEN
        RAISE EXCEPTION 'C14-102: approved correction overlay is missing from attendance percentage view';
    END IF;
    IF definition NOT ILIKE '%applied_at%' OR definition NOT ILIKE '%status%APPROVED%' THEN
        RAISE EXCEPTION 'C14-102: attendance corrections must affect the view only after approval';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid='app.attendance_correction'::regclass
           AND conname='ck_attendance_correction_r1'
    ) THEN
        RAISE EXCEPTION 'C14-102: original/new status difference guard is missing';
    END IF;
END $$;

ROLLBACK;
