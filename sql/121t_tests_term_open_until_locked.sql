BEGIN;
DO $$
DECLARE v_def text;
BEGIN
    SELECT pg_get_functiondef('app.is_term_locked(uuid,uuid,uuid,uuid)'::regprocedure) INTO v_def;
    IF position(',false)' IN replace(v_def, ' ', '')) = 0 THEN
        RAISE EXCEPTION 'TERM_OPEN-01: a term with no lock row must be open';
    END IF;
    IF position('IS DISTINCT FROM p_tenant_id' IN v_def) = 0 THEN
        RAISE EXCEPTION 'TERM_OPEN-02: tenant mismatch must stay locked (fail closed)';
    END IF;
    SELECT pg_get_functiondef('app.fn_guard_exam_mark_term_lock()'::regprocedure) INTO v_def;
    IF position('), false) INTO v_locked' IN v_def) = 0 OR position('TERM_LOCKED' IN v_def) = 0 THEN
        RAISE EXCEPTION 'TERM_OPEN-03: marks guard must treat a missing lock row as open and still raise TERM_LOCKED';
    END IF;
    SELECT pg_get_functiondef('app.is_term_locked(uuid)'::regprocedure) INTO v_def;
    IF position('true)' IN replace(v_def, ' ', '')) = 0 THEN
        RAISE EXCEPTION 'TERM_OPEN-04: a lock id that cannot be found must stay locked';
    END IF;
END $$;
ROLLBACK;
