-- 176: risk monitoring in use: thresholds, flags, alerts and teacher remarks (batch 3, D1 7.7, UD-31, UD-56, UD-57).
-- WHAT: app.risk_flag and app.risk_remark (D4) get the few columns the screens need, the four thresholds become settings
--       owned by RISK_THRESHOLDS_SET, and the level-change alert gets its notification code.
-- WHY:  both tables exist since 01_schema.sql but nothing wrote them.
-- SAFE: only additions, plus one change of owner: the warning and critical percentages were seeded by 25 under
--       ATTENDANCE_RULES_SET although D2 action 170 gives them to RISK_THRESHOLDS_SET. No code read them before.
-- Idempotent. Rollback: 176r_v41_risk_features_rollback.sql.
BEGIN;

-- 1. What the flag shows, and whether the last level change was told to people.
ALTER TABLE app.risk_flag ADD COLUMN IF NOT EXISTS absent_days_in_row smallint NOT NULL DEFAULT 0;
ALTER TABLE app.risk_flag ADD COLUMN IF NOT EXISTS low_mark_subjects text;
ALTER TABLE app.risk_flag ADD COLUMN IF NOT EXISTS level_alerted_at timestamptz;
ALTER TABLE app.risk_flag DROP CONSTRAINT IF EXISTS ck_risk_flag_absent_days_in_row;
ALTER TABLE app.risk_flag ADD CONSTRAINT ck_risk_flag_absent_days_in_row CHECK (absent_days_in_row >= 0);
ALTER TABLE app.risk_flag DROP CONSTRAINT IF EXISTS ck_risk_flag_low_mark_subjects;
ALTER TABLE app.risk_flag ADD CONSTRAINT ck_risk_flag_low_mark_subjects
    CHECK (low_mark_subjects IS NULL OR char_length(low_mark_subjects) BETWEEN 1 AND 1000);
COMMENT ON COLUMN app.risk_flag.absent_days_in_row IS 'Working days absent in a row up to the last marked day. Approved leave counts as absent (UD-31).';
COMMENT ON COLUMN app.risk_flag.low_mark_subjects IS 'Subjects whose latest PUBLISHED mark is below the pass mark. Never from unpublished marks.';
COMMENT ON COLUMN app.risk_flag.level_alerted_at IS 'The level_changed_at that people were already told about (UD-56). Older or NULL = still to send.';
CREATE INDEX IF NOT EXISTS ix_risk_flag_alert_waiting ON app.risk_flag (tenant_id, level_changed_at)
    WHERE level_changed_at IS NOT NULL AND level_alerted_at IS DISTINCT FROM level_changed_at;

-- 2. A family reads a remark only when the teacher ticked "Share with family" (UD-57).
ALTER TABLE app.risk_remark ADD COLUMN IF NOT EXISTS shared_with_family boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN app.risk_remark.shared_with_family IS 'True when the teacher chose to show this remark to the student and parents (UD-57).';

-- 3. The minute sweep looks for rows changed since its last run.
CREATE INDEX IF NOT EXISTS ix_attendance_entry_changed ON app.attendance_entry (tenant_id, updated_at);
CREATE INDEX IF NOT EXISTS ix_attendance_session_changed ON app.attendance_session (tenant_id, updated_at);
CREATE INDEX IF NOT EXISTS ix_exam_mark_changed ON app.exam_mark (tenant_id, updated_at);
CREATE INDEX IF NOT EXISTS ix_homework_status_changed ON app.homework_status (tenant_id, updated_at);
CREATE INDEX IF NOT EXISTS ix_assignment_submission_changed ON app.assignment_submission (tenant_id, updated_at);

-- 4. The four thresholds of one institution (D1 7.7 defaults).
INSERT INTO ref.action_catalog (action_code, action_no, module_name, phase, description)
VALUES ('RISK_THRESHOLDS_SET', 170, 'Risk monitoring', 1, 'Change risk thresholds') ON CONFLICT DO NOTHING;
UPDATE ref.setting_definition SET owner_action_code = 'RISK_THRESHOLDS_SET'
 WHERE setting_key IN ('attendance.risk_warning_percent', 'attendance.risk_critical_percent')
   AND owner_action_code IS DISTINCT FROM 'RISK_THRESHOLDS_SET';
INSERT INTO ref.setting_definition
    (setting_key, value_type, default_value, allowed_scope_levels, validation, owner_action_code, is_overridable, source_ref) VALUES
    ('attendance.risk_absent_days', 'INTEGER', '3'::jsonb, ARRAY['TENANT','INSTITUTION'], '{"min":1,"max":30}'::jsonb, 'RISK_THRESHOLDS_SET', true, 'D1 7.7'),
    ('attendance.risk_missed_assignments', 'INTEGER', '2'::jsonb, ARRAY['TENANT','INSTITUTION'], '{"min":1,"max":30}'::jsonb, 'RISK_THRESHOLDS_SET', true, 'D1 7.7')
ON CONFLICT (setting_key) DO NOTHING;

-- 5. The alert code (app.notification.trigger_code points here).
INSERT INTO ref.notification_template (trigger_code, title_template, default_channels, priority_class, is_optional)
VALUES ('RISK_LEVEL_CHANGED', 'Attendance level changed', ARRAY['IN_APP'], 'NORMAL', true)
ON CONFLICT (trigger_code) DO NOTHING;

COMMIT;
