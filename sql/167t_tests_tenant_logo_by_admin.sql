-- 167: a tenant session changes only its own logo. Everything is rolled back.
BEGIN;
DO $t$
DECLARE
  v_a uuid := gen_random_uuid(); v_b uuid := gen_random_uuid(); v_plan uuid := gen_random_uuid(); v_file uuid := gen_random_uuid(); v_old uuid; v_n int;
BEGIN
  -- Two tenants of its own, so the test does not depend on what the database holds.
  INSERT INTO platform.plan (plan_id, plan_name, price_amount, status, created_by, updated_by)
  VALUES (v_plan, 'Logo migration test plan', 1000, 'ACTIVE', v_file, v_file);
  INSERT INTO platform.tenant (tenant_id, tenant_name, tenant_type, plan_id, isolation_mode, subdomain, created_by, updated_by)
  SELECT id, 'Logo test ' || n, 'STANDALONE_SCHOOL', v_plan, 'SHARED', 'logo-test-' || n, v_file, v_file
    FROM (VALUES (v_a, 1), (v_b, 2)) AS t(id, n);
  PERFORM set_config('app.tenant_id', v_a::text, true);
  PERFORM platform.fn_set_own_tenant_logo(v_a, v_file, 'k/logo', 'image/png');
  SELECT count(*) INTO v_n FROM platform.tenant WHERE branding_logo_file_ref = v_file;
  IF v_n <> 1 THEN RAISE EXCEPTION '167t-01: exactly one tenant must have the new logo, found %', v_n; END IF;
  v_old := platform.fn_set_own_tenant_logo(v_a, NULL, NULL, NULL);
  IF v_old IS DISTINCT FROM v_file THEN RAISE EXCEPTION '167t-02: the replaced logo must be returned'; END IF;
  BEGIN
    PERFORM platform.fn_set_own_tenant_logo(v_a, v_file, 'k/logo', 'text/html');
    RAISE EXCEPTION '167t-03: a file that is not an image was accepted';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  PERFORM set_config('app.tenant_id', v_b::text, true);
  BEGIN
    PERFORM platform.fn_set_own_tenant_logo(v_a, v_file, 'k/logo', 'image/png');
    RAISE EXCEPTION '167t-04: another tenant''s logo could be changed';
  EXCEPTION WHEN insufficient_privilege THEN NULL;
  END;
  PERFORM set_config('app.tenant_id', '', true);
  BEGIN
    PERFORM platform.fn_set_own_tenant_logo(NULL, v_file, 'k/logo', 'image/png');
    RAISE EXCEPTION '167t-05: a call without a tenant was accepted';
  EXCEPTION WHEN insufficient_privilege THEN NULL;
  END;
  IF has_table_privilege('edu_app', 'platform.tenant', 'UPDATE') THEN
    RAISE NOTICE '167t: edu_app holds UPDATE on platform.tenant here; the bundle does not grant it';
  END IF;
  IF NOT has_function_privilege('edu_app', 'platform.fn_set_own_tenant_logo(uuid,uuid,text,text)', 'EXECUTE') THEN
    RAISE EXCEPTION '167t-06: edu_app must be able to run the function';
  END IF;
END;
$t$;
ROLLBACK;
