-- C5 accrual ledger contract checks. Run after migration 86.
DO $$
BEGIN
    IF to_regclass('app.staff_leave_credit_run') IS NULL
       OR to_regclass('app.staff_leave_credit_audit') IS NULL THEN
        RAISE EXCEPTION 'leave credit run and audit tables are required';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_staff_leave_credit_run_period') THEN
        RAISE EXCEPTION 'one-run-per-institution/type/period unique index is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_staff_leave_credit_audit_run_staff') THEN
        RAISE EXCEPTION 'one-credit-per-run/staff unique index is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
         WHERE n.nspname='app' AND c.relname='staff_leave_credit_run' AND c.relrowsecurity AND c.relforcerowsecurity
    ) OR NOT EXISTS (
        SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
         WHERE n.nspname='app' AND c.relname='staff_leave_credit_audit' AND c.relrowsecurity AND c.relforcerowsecurity
    ) THEN
        RAISE EXCEPTION 'credit run and audit tables must have enabled and forced RLS';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='staff_leave_credit_run'
                   AND policyname='p_tenant' AND qual LIKE '%app.tenant_id%')
       OR NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='staff_leave_credit_audit'
                   AND policyname='p_tenant' AND qual LIKE '%app.tenant_id%') THEN
        RAISE EXCEPTION 'credit run and audit tenant policies are missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_staff_leave_credit_audit_staff')
       OR NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_staff_leave_credit_audit_balance') THEN
        RAISE EXCEPTION 'credit audit must reference staff profile and credited balance';
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='staff_leave_credit_run'
                   AND policyname='p_institution' AND permissive='RESTRICTIVE')
       OR NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='staff_leave_credit_audit'
                   AND policyname='p_institution' AND permissive='RESTRICTIVE') THEN
        RAISE EXCEPTION 'credit ledger institution RLS is missing';
    END IF;
END $$;

-- Re-run reconciliation after the accrual ledger exists. It must be idempotent,
-- retain every source row, and leave a single active balance for the credit path.
BEGIN;
DO $$
DECLARE
    v_tenant uuid := gen_random_uuid();
    v_institution uuid := gen_random_uuid();
    v_staff uuid := gen_random_uuid();
    v_leave_type uuid := gen_random_uuid();
    v_actor uuid := gen_random_uuid();
    v_active_count integer;
    v_merged_count integer;
    v_report_count integer;
    v_credit numeric(5,1);
    v_used numeric(5,1);
BEGIN
    INSERT INTO app.tenant_local (tenant_id,tenant_type) VALUES (v_tenant,'STANDALONE_COLLEGE');
    PERFORM set_config('app.tenant_id',v_tenant::text,true);
    PERFORM set_config('app.institution_scope','ALL',true);
    PERFORM set_config('app.institution_ids',v_institution::text,true);

    INSERT INTO app.institution
      (tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by)
    VALUES (v_tenant,v_institution,'COLLEGE','C5_ACCR_TEST','C5 Accrual Test','DRAFT',v_actor,v_actor);
    INSERT INTO app.staff_profile
      (tenant_id,staff_profile_id,staff_code,full_name,employment_status,created_by,updated_by)
    VALUES (v_tenant,v_staff,'C5-' || left(replace(v_staff::text,'-',''),20),'C5 Accrual Test Staff','ACTIVE',v_actor,v_actor);
    INSERT INTO app.leave_type
      (tenant_id,leave_type_id,institution_id,audience,leave_code,leave_name,tracks_balance,
       is_loss_of_pay,is_default,status,created_by,updated_by)
    VALUES (v_tenant,v_leave_type,v_institution,'STAFF','C_ACCRUAL_TEST','C5 Accrual Test',true,
            false,false,'ACTIVE',v_actor,v_actor);

    EXECUTE 'DROP INDEX app.uq_leave_balance_staff_type_year_active';
    -- The schema already refuses duplicates; step those indexes aside too (rolled back below) to test old duplicate data.
    EXECUTE 'DROP INDEX app.ux_leave_balance_1';
    EXECUTE 'DROP INDEX IF EXISTS app.uq_leave_balance_staff_type_year';  -- the same rule again, from 59
    INSERT INTO app.leave_balance
      (tenant_id,leave_balance_id,institution_id,staff_profile_id,leave_type_id,leave_year,
       credited_days,used_days,credited_by,created_by,updated_by)
    VALUES
      (v_tenant,gen_random_uuid(),v_institution,v_staff,v_leave_type,2197,1.5,0.5,v_actor,v_actor,v_actor),
      (v_tenant,gen_random_uuid(),v_institution,v_staff,v_leave_type,2197,2.5,0.5,v_actor,v_actor,v_actor);

    PERFORM app.fn_reconcile_leave_balance_duplicates();
    PERFORM app.fn_reconcile_leave_balance_duplicates();

    SELECT count(*),coalesce(sum(credited_days),0),coalesce(sum(used_days),0)
      INTO v_active_count,v_credit,v_used
      FROM app.leave_balance
     WHERE tenant_id=v_tenant AND staff_profile_id=v_staff AND leave_type_id=v_leave_type
       AND leave_year=2197 AND balance_state='ACTIVE';
    SELECT count(*) INTO v_merged_count
      FROM app.leave_balance
     WHERE tenant_id=v_tenant AND staff_profile_id=v_staff AND leave_type_id=v_leave_type
       AND leave_year=2197 AND balance_state='MERGED';
    SELECT count(*) INTO v_report_count
      FROM app.leave_balance_duplicate_report
     WHERE tenant_id=v_tenant AND staff_profile_id=v_staff AND leave_type_id=v_leave_type;

    IF v_active_count<>1 OR v_credit<>4.0 OR v_used<>1.0 OR v_merged_count<>1 OR v_report_count<>2 THEN
        RAISE EXCEPTION 'repeat reconciliation duplicated or lost source leave balance ledger values';
    END IF;
    EXECUTE 'CREATE UNIQUE INDEX uq_leave_balance_staff_type_year_active
             ON app.leave_balance (tenant_id,staff_profile_id,leave_type_id,leave_year)
             WHERE balance_state=''ACTIVE''';
END $$;
ROLLBACK;
