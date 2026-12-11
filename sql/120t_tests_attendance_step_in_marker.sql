BEGIN;
DO $$
DECLARE v_def text;
BEGIN
    SELECT pg_get_constraintdef(oid) INTO v_def FROM pg_constraint
     WHERE conrelid='app.attendance_session'::regclass AND conname='ck_attendance_session_marked_as';
    IF v_def IS NULL OR position('STEP_IN' IN v_def) = 0
       OR position('ASSIGNED' IN v_def) = 0 OR position('SUBSTITUTE' IN v_def) = 0 THEN
        RAISE EXCEPTION 'STEP_IN-01: marked_as must allow ASSIGNED, SUBSTITUTE and STEP_IN';
    END IF;
    SELECT pg_get_functiondef('app.fn_attendance_session_scope_guard()'::regprocedure) INTO v_def;
    IF position('ATTENDANCE_STEP_IN_REQUIRED' IN v_def) = 0 OR position('tenant_step_in' IN v_def) = 0
       OR position('expires_at>now()' IN replace(v_def, ' ', '')) = 0 THEN
        RAISE EXCEPTION 'STEP_IN-02: a STEP_IN marker must require an open, unexpired step-in record';
    END IF;
    IF position('ATTENDANCE_SCHOOL_HALF_SCOPE_INVALID' IN v_def) = 0
       OR position('ATTENDANCE_MARKER_NOT_ASSIGNED' IN v_def) = 0 THEN
        RAISE EXCEPTION 'STEP_IN-03: assigned-teacher and class-teacher rules must remain';
    END IF;
END $$;
ROLLBACK;
