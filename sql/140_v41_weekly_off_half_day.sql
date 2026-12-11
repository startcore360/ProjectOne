BEGIN;
-- A weekly pattern can now mean a half working day (for example a Saturday that runs only a few periods),
-- not only a full day off. Every existing row stays a full day off, so nothing changes for current schools.
ALTER TABLE app.weekly_off_rule
  ADD COLUMN IF NOT EXISTS day_type text NOT NULL DEFAULT 'OFF';
ALTER TABLE app.weekly_off_rule DROP CONSTRAINT IF EXISTS ck_weekly_off_rule_day_type;
ALTER TABLE app.weekly_off_rule
  ADD CONSTRAINT ck_weekly_off_rule_day_type CHECK (day_type IN ('OFF', 'HALF_DAY'));
COMMENT ON COLUMN app.weekly_off_rule.day_type IS 'OFF = the day is not worked. HALF_DAY = the day is worked, with a shorter schedule.';
COMMIT;
