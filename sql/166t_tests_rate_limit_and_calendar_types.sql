-- Tests for 166: a limit refuses the next request, and both calendar event types are allowed together.
BEGIN;
DO $tests$
DECLARE
    v_ok      boolean;
    v_left    integer;
    v_results text := '';
    v_count   integer;
    v_def     text;
    v_name    text;
BEGIN
    PERFORM set_config('app.tenant_id', '', true);
    -- One-day window, so the test cannot straddle two windows except at midnight UTC.
    FOR i IN 1..4 LOOP
        SELECT allowed, remaining INTO v_ok, v_left
          FROM platform.fn_rate_limit_allow(NULL, 'T166_LIMIT', repeat('e', 64), 86400, 2);
        v_results := v_results || CASE WHEN v_ok THEN 'Y' ELSE 'N' END || v_left;
    END LOOP;
    IF v_results <> 'Y1Y0N0N0' THEN
        RAISE EXCEPTION '166-01 FAIL limit 2 must allow two calls and refuse the rest, got %', v_results;
    END IF;
    SELECT max(request_count) INTO v_count FROM platform.request_rate_limit_bucket WHERE scope_code = 'T166_LIMIT';
    IF v_count <> 3 THEN RAISE EXCEPTION '166-02 FAIL counter must stop one past the limit, got %', v_count; END IF;

    -- A new window starts again from zero.
    UPDATE platform.request_rate_limit_bucket
       SET window_started_at = window_started_at - interval '1 day', expires_at = expires_at - interval '1 day'
     WHERE scope_code = 'T166_LIMIT';
    SELECT allowed INTO v_ok FROM platform.fn_rate_limit_allow(NULL, 'T166_LIMIT', repeat('e', 64), 86400, 2);
    IF NOT v_ok THEN RAISE EXCEPTION '166-03 FAIL a new window must allow requests again'; END IF;

    IF NOT has_function_privilege('edu_app', 'platform.fn_rate_limit_allow(uuid,text,text,integer,integer)', 'EXECUTE')
       OR EXISTS (SELECT 1 FROM pg_proc p, aclexplode(p.proacl) a
                   WHERE p.oid = 'platform.fn_rate_limit_allow(uuid,text,text,integer,integer)'::regprocedure
                     AND a.grantee = 0) THEN
        RAISE EXCEPTION '166-04 FAIL the application role must keep its grant and PUBLIC must have none';
    END IF;

    FOREACH v_name IN ARRAY ARRAY['ck_academic_calendar_event_event_type', 'ck_academic_calendar_event_r3'] LOOP
        SELECT pg_get_constraintdef(oid) INTO v_def FROM pg_constraint
         WHERE conrelid = 'app.academic_calendar_event'::regclass AND conname = v_name;
        IF position('''EXAM_DAY''' IN v_def) = 0 OR position('''COMMUNITY_EVENT''' IN v_def) = 0
           OR position('''LOCAL_HOLIDAY''' IN v_def) = 0 OR position('''LOCAL_EVENT''' IN v_def) = 0 THEN
            RAISE EXCEPTION '166-05 FAIL % must allow every local type, got %', v_name, v_def;
        END IF;
    END LOOP;
    RAISE NOTICE '166 checks passed';
END $tests$;
ROLLBACK;
