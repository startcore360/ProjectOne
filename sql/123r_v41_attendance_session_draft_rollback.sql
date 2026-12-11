BEGIN;
ALTER TABLE app.attendance_session DISABLE TRIGGER trg_attendance_session_scope_guard;
ALTER TABLE app.attendance_session DISABLE TRIGGER trg_check_term_lock_attendance;
UPDATE app.attendance_session SET submitted_at = created_at WHERE submitted_at IS NULL;
ALTER TABLE app.attendance_session ENABLE TRIGGER trg_attendance_session_scope_guard;
ALTER TABLE app.attendance_session ENABLE TRIGGER trg_check_term_lock_attendance;
ALTER TABLE app.attendance_session ALTER COLUMN submitted_at SET DEFAULT now();
ALTER TABLE app.attendance_session ALTER COLUMN submitted_at SET NOT NULL;
COMMIT;
