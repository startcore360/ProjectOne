-- EDU 360 V4.1 / 166 - rate limits that really refuse, and exam days next to community events.
--
-- 1. 97 stopped counting AT the limit, so "count <= limit" was always true and no request was ever refused
--    (sign-in, password reset, uploads, imports, messages, public certificate checks). The counter now goes
--    one past the limit and stops there. Signature, owner and grants are unchanged.
-- 2. 110 restated the calendar event types without EXAM_DAY (added by 30, DEC-23), and 30 was re-run on every
--    dev start, which dropped COMMUNITY_EVENT again. Both types are added to whatever list is current, the
--    same style as 112. 30, 97 and 110 are applied history and are not edited.
-- Idempotent: a second apply changes nothing.
BEGIN;

CREATE OR REPLACE FUNCTION platform.fn_rate_limit_allow(
  p_tenant_id uuid,
  p_scope_code text,
  p_subject_hash text,
  p_window_seconds integer,
  p_limit integer
)
RETURNS TABLE(allowed boolean, remaining integer, retry_after_seconds integer)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, platform
AS $rate_limit$
DECLARE
  v_context_tenant uuid;
  v_tenant_scope uuid;
  v_now timestamptz := clock_timestamp();
  v_window_start timestamptz;
  v_count integer;
BEGIN
  v_context_tenant := NULLIF(current_setting('app.tenant_id', true), '')::uuid;
  IF p_tenant_id IS DISTINCT FROM v_context_tenant THEN
    RAISE EXCEPTION 'RATE_LIMIT_TENANT_CONTEXT_MISMATCH'
      USING ERRCODE = '42501';
  END IF;
  IF p_scope_code IS NULL OR p_scope_code !~ '^[A-Z0-9_]{2,64}$'
     OR p_subject_hash IS NULL OR p_subject_hash !~ '^[0-9a-f]{64}$'
     OR p_window_seconds IS NULL OR p_window_seconds NOT BETWEEN 1 AND 86400
     OR p_limit IS NULL OR p_limit NOT BETWEEN 1 AND 1000000 THEN
    RAISE EXCEPTION 'RATE_LIMIT_ARGUMENT_INVALID'
      USING ERRCODE = '22023';
  END IF;

  -- The all-zero tenant scope is reserved for pre-authentication/public routes.
  v_tenant_scope := COALESCE(p_tenant_id, '00000000-0000-0000-0000-000000000000'::uuid);
  v_window_start := to_timestamp(
    floor(extract(epoch FROM v_now) / p_window_seconds) * p_window_seconds
  );

  INSERT INTO platform.request_rate_limit_bucket
    (tenant_scope_id, scope_code, subject_hash, window_started_at, request_count, expires_at)
  VALUES
    (v_tenant_scope, p_scope_code, p_subject_hash, v_window_start, 1,
     v_window_start + make_interval(secs => p_window_seconds))
  ON CONFLICT (tenant_scope_id, scope_code, subject_hash, window_started_at)
  DO UPDATE SET request_count = CASE
    WHEN platform.request_rate_limit_bucket.request_count <= p_limit
      THEN platform.request_rate_limit_bucket.request_count + 1
    ELSE platform.request_rate_limit_bucket.request_count
  END
  RETURNING request_count INTO v_count;

  allowed := v_count <= p_limit;
  remaining := GREATEST(p_limit - v_count, 0);
  retry_after_seconds := GREATEST(
    1,
    CEIL(EXTRACT(EPOCH FROM (v_window_start + make_interval(secs => p_window_seconds) - v_now)))::integer
  );
  RETURN NEXT;
END;
$rate_limit$;

DO $calendar$
DECLARE
    v_name  text;
    v_def   text;
    v_new   text;
    v_value text;
BEGIN
    FOREACH v_name IN ARRAY ARRAY['ck_academic_calendar_event_event_type', 'ck_academic_calendar_event_r3'] LOOP
        SELECT pg_get_constraintdef(c.oid) INTO v_def
          FROM pg_constraint c
         WHERE c.conrelid = 'app.academic_calendar_event'::regclass AND c.conname = v_name;
        IF v_def IS NULL OR position('ARRAY[' IN v_def) = 0 THEN
            RAISE EXCEPTION 'CALENDAR_EVENT_TYPE_RULE_UNEXPECTED: % is %', v_name, coalesce(v_def, '<missing>');
        END IF;
        v_new := v_def;
        FOREACH v_value IN ARRAY ARRAY['EXAM_DAY', 'COMMUNITY_EVENT'] LOOP
            IF position(quote_literal(v_value) IN v_new) = 0 THEN
                v_new := replace(v_new, 'ARRAY[', 'ARRAY[' || quote_literal(v_value) || '::text, ');
            END IF;
        END LOOP;
        IF v_new <> v_def THEN
            EXECUTE format('ALTER TABLE app.academic_calendar_event DROP CONSTRAINT %I', v_name);
            EXECUTE format('ALTER TABLE app.academic_calendar_event ADD CONSTRAINT %I %s', v_name, v_new);
        END IF;
    END LOOP;
END $calendar$;

COMMIT;
