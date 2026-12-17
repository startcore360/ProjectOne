BEGIN;
-- A half day says how many periods are held (for example the first 4 on a Saturday). Empty = not said.
ALTER TABLE app.weekly_off_rule
  ADD COLUMN IF NOT EXISTS half_day_periods smallint;
ALTER TABLE app.weekly_off_rule DROP CONSTRAINT IF EXISTS ck_weekly_off_rule_half_day_periods;
ALTER TABLE app.weekly_off_rule
  ADD CONSTRAINT ck_weekly_off_rule_half_day_periods
  CHECK (half_day_periods IS NULL OR (day_type = 'HALF_DAY' AND half_day_periods BETWEEN 1 AND 20));
COMMENT ON COLUMN app.weekly_off_rule.half_day_periods IS 'For HALF_DAY rows: how many periods are held that day. The timetable keeps only periods up to this number.';
COMMIT;
