BEGIN;
ALTER TABLE app.weekly_off_rule DROP CONSTRAINT IF EXISTS ck_weekly_off_rule_half_day_periods;
ALTER TABLE app.weekly_off_rule DROP COLUMN IF EXISTS half_day_periods;
COMMIT;
