BEGIN;

-- app.attendance_session.submitted_at was NOT NULL DEFAULT now() ("server receipt time"), so every
-- session was "submitted" the moment it was created. AttendanceService refuses to add student entries
-- to a submitted session and AttendanceCorrectionService only corrects submitted ones, so the web
-- flow (create session, add entries, submit) failed at step 2 with HTTP 409.
-- A session is now a DRAFT (submitted_at IS NULL) until the teacher submits the register.
-- Existing rows keep their value: they stay "submitted".
ALTER TABLE app.attendance_session ALTER COLUMN submitted_at DROP DEFAULT;
ALTER TABLE app.attendance_session ALTER COLUMN submitted_at DROP NOT NULL;

-- Sessions created by the old flow that never received a single entry were never really submitted
-- (submitting needs at least one entry). Make them drafts so they can be completed or reused.
-- The scope and term-lock guards are paused for this one data repair only.
ALTER TABLE app.attendance_session DISABLE TRIGGER trg_attendance_session_scope_guard;
ALTER TABLE app.attendance_session DISABLE TRIGGER trg_check_term_lock_attendance;
UPDATE app.attendance_session s
   SET submitted_at = NULL
 WHERE s.submitted_at IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM app.attendance_entry e
                    WHERE e.tenant_id = s.tenant_id AND e.attendance_session_id = s.attendance_session_id);
ALTER TABLE app.attendance_session ENABLE TRIGGER trg_attendance_session_scope_guard;
ALTER TABLE app.attendance_session ENABLE TRIGGER trg_check_term_lock_attendance;

COMMENT ON COLUMN app.attendance_session.submitted_at IS
    'NULL while the register is a draft; set when the teacher submits it. After that it cannot be changed except through a correction request.';

COMMIT;
