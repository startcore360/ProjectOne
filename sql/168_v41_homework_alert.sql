-- EDU 360 V4.1 - alert parents about new homework (TPA-29).
-- app.notification.trigger_code points to ref.notification_template, so the new alert needs its code there.
-- Reference data only, safe to run twice. Rollback: 168r_v41_homework_alert_rollback.sql.
BEGIN;
INSERT INTO ref.notification_template (trigger_code, title_template, default_channels, priority_class, is_optional) VALUES
  ('HOMEWORK_PUBLISHED', 'New homework', ARRAY['IN_APP'], 'NORMAL', true)
ON CONFLICT (trigger_code) DO NOTHING;
COMMIT;
