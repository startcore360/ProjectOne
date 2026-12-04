BEGIN;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema='app' AND table_name='attendance_session' AND column_name='submitted_at'
                  AND (is_nullable='NO' OR column_default IS NOT NULL)) THEN
        RAISE EXCEPTION 'ATT_DRAFT-01: submitted_at must be empty until the register is submitted';
    END IF;
    IF EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid='app.attendance_session'::regclass
                AND tgname IN ('trg_attendance_session_scope_guard','trg_check_term_lock_attendance')
                AND tgenabled = 'D') THEN
        RAISE EXCEPTION 'ATT_DRAFT-02: attendance guards must be enabled again after the repair';
    END IF;
    IF EXISTS (SELECT 1 FROM app.attendance_session s
                WHERE s.submitted_at IS NOT NULL
                  AND NOT EXISTS (SELECT 1 FROM app.attendance_entry e
                                   WHERE e.tenant_id=s.tenant_id AND e.attendance_session_id=s.attendance_session_id)) THEN
        RAISE EXCEPTION 'ATT_DRAFT-03: a session with no entries cannot be submitted';
    END IF;
END $$;
ROLLBACK;
