BEGIN;
DO $$
DECLARE v_def text;
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema='app' AND table_name IN ('exam_cycle','report_card')
                  AND column_name='semester_id' AND is_nullable='NO') THEN
        RAISE EXCEPTION 'SCHOOL_EXAM-01: semester_id must be optional on exam_cycle and report_card';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid='app.exam_cycle'::regclass
                    AND tgname='trg_exam_cycle_semester_type' AND NOT tgisinternal)
       OR NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid='app.report_card'::regclass
                    AND tgname='trg_report_card_semester_type' AND NOT tgisinternal) THEN
        RAISE EXCEPTION 'SCHOOL_EXAM-02: college-needs-semester / school-has-none triggers are missing';
    END IF;
    SELECT pg_get_functiondef('app.fn_exam_semester_by_institution_type()'::regprocedure) INTO v_def;
    IF position('EXAM_SEMESTER_REQUIRED' IN v_def) = 0 OR position('EXAM_SEMESTER_NOT_ALLOWED' IN v_def) = 0 THEN
        RAISE EXCEPTION 'SCHOOL_EXAM-03: semester rule must cover both college and school';
    END IF;
    SELECT pg_get_functiondef('app.fn_exam_schedule_scope_guard()'::regprocedure) INTO v_def;
    IF position('class_id IS NOT NULL' IN v_def) = 0 THEN
        RAISE EXCEPTION 'SCHOOL_EXAM-04: schedule guard must accept class-based offerings for schools';
    END IF;
    SELECT pg_get_functiondef('app.fn_guard_exam_mark_term_lock()'::regprocedure) INTO v_def;
    IF position('IS NOT DISTINCT FROM' IN v_def) = 0 OR position('TERM_LOCKED' IN v_def) = 0 THEN
        RAISE EXCEPTION 'SCHOOL_EXAM-05: marks lock must use the session-level lock for schools and stay fail-closed';
    END IF;
    SELECT pg_get_functiondef('app.fn_publish_gate(uuid,uuid)'::regprocedure) INTO v_def;
    IF position('IS NOT DISTINCT FROM' IN v_def) = 0
       OR position('PUBLISH_GATE_BLOCKED_MODERATION' IN v_def) = 0
       OR position('PUBLISH_GATE_BLOCKED_FEE_BALANCE_UNAVAILABLE' IN v_def) = 0 THEN
        RAISE EXCEPTION 'SCHOOL_EXAM-06: publish gate must keep moderation and fee checks and match school cycles by session';
    END IF;
    IF to_regclass('app.ux_report_card_student_session_school') IS NULL THEN
        RAISE EXCEPTION 'SCHOOL_EXAM-07: one school report card per student per session is not enforced';
    END IF;
END $$;
ROLLBACK;
