-- C12 rate-limit boundary, tenant context and validation tests.
DO $tests$
DECLARE
  v_allowed boolean;
  v_remaining integer;
  v_retry integer;
  v_hash text := repeat('a',64);
  v_tenant uuid := 'c1209700-0000-4000-8000-000000000001';
BEGIN
  SELECT allowed,remaining,retry_after_seconds INTO v_allowed,v_remaining,v_retry
    FROM platform.fn_rate_limit_allow(NULL,'C12_PUBLIC_TEST',v_hash,60,2);
  IF NOT v_allowed OR v_remaining <> 1 OR v_retry < 1 THEN
    RAISE EXCEPTION 'DB-C12-97-01: first request should be allowed with one remaining';
  END IF;

  SELECT allowed,remaining,retry_after_seconds INTO v_allowed,v_remaining,v_retry
    FROM platform.fn_rate_limit_allow(NULL,'C12_PUBLIC_TEST',v_hash,60,2);
  IF NOT v_allowed OR v_remaining <> 0 THEN
    RAISE EXCEPTION 'DB-C12-97-02: request at the configured limit should be allowed';
  END IF;

  SELECT allowed,remaining,retry_after_seconds INTO v_allowed,v_remaining,v_retry
    FROM platform.fn_rate_limit_allow(NULL,'C12_PUBLIC_TEST',v_hash,60,2);
  IF v_allowed OR v_remaining <> 0 OR v_retry < 1 THEN
    RAISE EXCEPTION 'DB-C12-97-03: request above the configured limit should be refused';
  END IF;

  PERFORM set_config('app.tenant_id',v_tenant::text,true);
  BEGIN
    PERFORM * FROM platform.fn_rate_limit_allow(NULL,'C12_TENANT_TEST',repeat('b',64),60,2);
    RAISE EXCEPTION 'DB-C12-97-04: mismatched tenant context unexpectedly accepted';
  EXCEPTION WHEN insufficient_privilege THEN
    NULL;
  END;

  BEGIN
    PERFORM * FROM platform.fn_rate_limit_allow(v_tenant,'BAD SCOPE',repeat('c',64),60,2);
    RAISE EXCEPTION 'DB-C12-97-05: invalid scope unexpectedly accepted';
  EXCEPTION WHEN invalid_parameter_value THEN
    NULL;
  END;

  IF NOT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
     WHERE n.nspname='platform' AND p.proname='fn_rate_limit_cleanup'
  ) THEN
    RAISE EXCEPTION 'DB-C12-97-06: rate-limit expiry cleanup function is missing';
  END IF;
END;
$tests$;
