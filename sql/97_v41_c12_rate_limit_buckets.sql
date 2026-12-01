BEGIN;

-- C12: shared, atomic sliding-window counters. Application code stores only a
-- SHA-256 subject key; account names, IP addresses and request bodies are not persisted.
CREATE TABLE platform.request_rate_limit_bucket (
  tenant_scope_id uuid NOT NULL,
  scope_code varchar(64) NOT NULL,
  subject_hash char(64) NOT NULL,
  window_started_at timestamptz NOT NULL,
  request_count integer NOT NULL CHECK (request_count >= 1),
  expires_at timestamptz NOT NULL,
  PRIMARY KEY (tenant_scope_id, scope_code, subject_hash, window_started_at),
  CHECK (scope_code ~ '^[A-Z0-9_]{2,64}$'),
  CHECK (subject_hash ~ '^[0-9a-f]{64}$'),
  CHECK (expires_at > window_started_at)
);

CREATE INDEX ix_rate_limit_bucket_expiry
  ON platform.request_rate_limit_bucket(expires_at);

COMMENT ON TABLE platform.request_rate_limit_bucket IS
  'C12 shared rate-limit counters. subject_hash is a one-way digest of a tenant-aware account/address key; no personal data is stored. Expired rows require scheduled cleanup.';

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
    WHEN platform.request_rate_limit_bucket.request_count < p_limit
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

CREATE OR REPLACE FUNCTION platform.fn_rate_limit_cleanup()
RETURNS bigint
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, platform
AS $cleanup$
DECLARE
  v_deleted bigint;
BEGIN
  DELETE FROM platform.request_rate_limit_bucket WHERE expires_at < clock_timestamp();
  GET DIAGNOSTICS v_deleted = ROW_COUNT;
  RETURN v_deleted;
END;
$cleanup$;

REVOKE ALL ON platform.request_rate_limit_bucket FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.fn_rate_limit_allow(uuid,text,text,integer,integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.fn_rate_limit_cleanup() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.fn_rate_limit_allow(uuid,text,text,integer,integer) TO edu_app;
GRANT EXECUTE ON FUNCTION platform.fn_rate_limit_cleanup() TO edu_app;

COMMIT;
