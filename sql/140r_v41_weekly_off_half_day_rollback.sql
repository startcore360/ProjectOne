BEGIN;
DELETE FROM app.weekly_off_rule WHERE day_type = 'HALF_DAY';
ALTER TABLE app.weekly_off_rule DROP CONSTRAINT IF EXISTS ck_weekly_off_rule_day_type;
ALTER TABLE app.weekly_off_rule DROP COLUMN IF EXISTS day_type;
COMMIT;
