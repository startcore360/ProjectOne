-- C19 rollback. Badge rows are append-only by design; dropping the feature explicitly removes C19 data.
BEGIN;
DROP TABLE IF EXISTS app.engagement_class_goal;
DROP TABLE IF EXISTS app.engagement_badge_award;
DROP TABLE IF EXISTS app.engagement_daily_activity;
DELETE FROM ref.setting_definition d
 WHERE d.setting_key='engagement.enabled'
   AND NOT EXISTS (SELECT 1 FROM app.setting_value v WHERE v.setting_key=d.setting_key);
COMMIT;
