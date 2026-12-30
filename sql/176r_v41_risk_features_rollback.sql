-- Rollback of 176. Refuses to run while a remark is shared with a family or an institution changed its thresholds,
-- so nothing a person entered is lost silently. Flags are calculated data and stay in the D4 columns.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.risk_remark WHERE shared_with_family)
     OR EXISTS (SELECT 1 FROM app.setting_value WHERE setting_key IN ('attendance.risk_absent_days', 'attendance.risk_missed_assignments')) THEN
    RAISE EXCEPTION '176r: shared remarks or changed risk limits are in use; remove them first';
  END IF;
END $$;
DELETE FROM app.notification WHERE trigger_code = 'RISK_LEVEL_CHANGED';
DELETE FROM ref.notification_template WHERE trigger_code = 'RISK_LEVEL_CHANGED';
DELETE FROM ref.setting_definition WHERE setting_key IN ('attendance.risk_absent_days', 'attendance.risk_missed_assignments');
UPDATE ref.setting_definition SET owner_action_code = 'ATTENDANCE_RULES_SET'
 WHERE setting_key IN ('attendance.risk_warning_percent', 'attendance.risk_critical_percent')
   AND EXISTS (SELECT 1 FROM ref.action_catalog WHERE action_code = 'ATTENDANCE_RULES_SET');
DROP INDEX IF EXISTS app.ix_assignment_submission_changed;
DROP INDEX IF EXISTS app.ix_homework_status_changed;
DROP INDEX IF EXISTS app.ix_exam_mark_changed;
DROP INDEX IF EXISTS app.ix_attendance_session_changed;
DROP INDEX IF EXISTS app.ix_attendance_entry_changed;
DROP INDEX IF EXISTS app.ix_risk_flag_alert_waiting;
ALTER TABLE app.risk_remark DROP COLUMN IF EXISTS shared_with_family;
ALTER TABLE app.risk_flag DROP CONSTRAINT IF EXISTS ck_risk_flag_low_mark_subjects;
ALTER TABLE app.risk_flag DROP CONSTRAINT IF EXISTS ck_risk_flag_absent_days_in_row;
ALTER TABLE app.risk_flag DROP COLUMN IF EXISTS level_alerted_at;
ALTER TABLE app.risk_flag DROP COLUMN IF EXISTS low_mark_subjects;
ALTER TABLE app.risk_flag DROP COLUMN IF EXISTS absent_days_in_row;
COMMIT;
