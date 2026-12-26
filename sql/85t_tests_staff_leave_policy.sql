-- C5 leave policy contract checks. Run after migration 85.
DO $$
BEGIN
    IF to_regclass('app.staff_leave_policy') IS NULL THEN
        RAISE EXCEPTION 'staff_leave_policy table is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema='app' AND table_name='staff_profile'
           AND column_name='staff_category' AND is_nullable='YES'
    ) THEN
        RAISE EXCEPTION 'nullable explicit staff_category field is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                    WHERE conrelid='app.staff_profile'::regclass
                      AND conname='ck_staff_profile_staff_category') THEN
        RAISE EXCEPTION 'staff category value constraint is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_staff_leave_policy_category') THEN
        RAISE EXCEPTION 'staff category constraint is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_staff_leave_policy_entitlement') THEN
        RAISE EXCEPTION 'exactly-one-entitlement constraint is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='fk_staff_leave_policy_leave_type') THEN
        RAISE EXCEPTION 'tenant/institution-scoped leave type foreign key is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
         WHERE n.nspname='app' AND c.relname='staff_leave_policy' AND c.relrowsecurity AND c.relforcerowsecurity
    ) THEN
        RAISE EXCEPTION 'staff_leave_policy must have enabled and forced RLS';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='staff_leave_policy'
                   AND policyname='p_tenant' AND qual LIKE '%app.tenant_id%') THEN
        RAISE EXCEPTION 'tenant policy must match the standard p_tenant policy';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_staff_leave_policy_scope') THEN
        RAISE EXCEPTION 'policy uniqueness per institution/category/type is missing';
    END IF;
    IF EXISTS (
        SELECT 1 FROM app.staff_leave_policy
         WHERE (days_per_year IS NULL) = (days_per_month IS NULL)
    ) THEN
        RAISE EXCEPTION 'seeded leave policy must define exactly one entitlement basis';
    END IF;
END $$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.leave_balance'::regclass
               AND conname='ck_leave_balance_r1') THEN
        RAISE EXCEPTION 'legacy unconditional non-negative balance constraint must be replaced';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid='app.leave_balance'::regclass
                   AND tgname='trg_staff_leave_balance_policy_guard' AND NOT tgisinternal) THEN
        RAISE EXCEPTION 'policy-aware negative balance trigger is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_proc WHERE proname='fn_staff_leave_balance_policy_guard') THEN
        RAISE EXCEPTION 'policy-aware negative balance function is missing';
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='staff_leave_policy'
                   AND policyname='p_institution' AND permissive='RESTRICTIVE') THEN
        RAISE EXCEPTION 'staff_leave_policy institution RLS is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_leave_balance_staff_type_year_active') THEN
        RAISE EXCEPTION 'active leave balance uniqueness key is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
         WHERE n.nspname='app' AND c.relname='leave_balance' AND c.relrowsecurity AND c.relforcerowsecurity
    ) THEN
        RAISE EXCEPTION 'leave_balance forced RLS was not restored after duplicate reconciliation';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema='app' AND table_name='leave_balance' AND column_name='balance_state') THEN
        RAISE EXCEPTION 'leave balance reconciliation state is missing';
    END IF;
    IF to_regclass('app.leave_balance_duplicate_report') IS NULL
       OR NOT EXISTS (SELECT 1 FROM pg_proc WHERE proname='fn_reconcile_leave_balance_duplicates') THEN
        RAISE EXCEPTION 'leave balance duplicate report or reconciliation function is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='leave_balance_duplicate_report'
                   AND policyname='p_institution' AND permissive='RESTRICTIVE') THEN
        RAISE EXCEPTION 'duplicate report institution RLS is missing';
    END IF;
    IF EXISTS (
        SELECT 1 FROM app.leave_balance WHERE balance_state='ACTIVE'
         GROUP BY tenant_id,staff_profile_id,leave_type_id,leave_year HAVING count(*)>1
    ) THEN
        RAISE EXCEPTION 'duplicate active leave balance keys remain after migration';
    END IF;
END $$;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM app.institution i
         CROSS JOIN (VALUES ('CASUAL'),('SICK'),('EARNED'),('MATERNITY'),('PATERNITY'),('COMP_OFF'),('LOSS_OF_PAY')) AS standard(leave_code)
         WHERE NOT EXISTS (
             SELECT 1 FROM app.leave_type lt
              WHERE lt.tenant_id=i.tenant_id AND lt.institution_id=i.institution_id
                AND lt.audience='STAFF' AND lt.leave_code=standard.leave_code AND lt.status='ACTIVE'
         )
    ) THEN
        RAISE EXCEPTION 'one or more standard staff leave types were not seeded';
    END IF;
    IF EXISTS (
        SELECT 1 FROM app.leave_type lt
         CROSS JOIN (VALUES ('TEACHING'),('NON_TEACHING'),('CONTRACT')) AS category(staff_category)
         WHERE lt.audience='STAFF' AND lt.status='ACTIVE'
           AND lt.leave_code IN ('CASUAL','SICK','EARNED','MATERNITY','PATERNITY','COMP_OFF','LOSS_OF_PAY')
           AND NOT EXISTS (
               SELECT 1 FROM app.staff_leave_policy p
                WHERE p.tenant_id=lt.tenant_id AND p.institution_id=lt.institution_id
                  AND p.leave_type_id=lt.leave_type_id AND p.staff_category=category.staff_category
           )
    ) THEN
        RAISE EXCEPTION 'standard staff leave policy rows were not seeded for all staff categories';
    END IF;
END $$;

-- Exercise both reconciliation branches with isolated fixture rows. The transaction
-- restores the partial unique index and leaves no test balances or report records.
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
    v_review_count integer;
    v_report_count integer;
    v_credit numeric(5,1);
    v_used numeric(5,1);
BEGIN
    INSERT INTO app.tenant_local (tenant_id,tenant_type) VALUES (v_tenant,'STANDALONE_SCHOOL');
    PERFORM set_config('app.tenant_id',v_tenant::text,true);
    PERFORM set_config('app.institution_scope','ALL',true);
    PERFORM set_config('app.institution_ids',v_institution::text,true);

    INSERT INTO app.institution
      (tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by)
    VALUES (v_tenant,v_institution,'SCHOOL','C5_DUP_TEST','C5 Duplicate Test','DRAFT',v_actor,v_actor);
    INSERT INTO app.staff_profile
      (tenant_id,staff_profile_id,staff_code,full_name,employment_status,created_by,updated_by)
    VALUES (v_tenant,v_staff,'C5-' || left(replace(v_staff::text,'-',''),20),'C5 Duplicate Test Staff','ACTIVE',v_actor,v_actor);
    INSERT INTO app.leave_type
      (tenant_id,leave_type_id,institution_id,audience,leave_code,leave_name,tracks_balance,
       is_loss_of_pay,is_default,status,created_by,updated_by)
    VALUES (v_tenant,v_leave_type,v_institution,'STAFF','C_DUP_TEST','C5 Duplicate Test',true,
            false,false,'ACTIVE',v_actor,v_actor);

    EXECUTE 'DROP INDEX app.uq_leave_balance_staff_type_year_active';
    -- The schema already refuses duplicates; step those indexes aside too (rolled back below) to test old duplicate data.
    EXECUTE 'DROP INDEX app.ux_leave_balance_1';
    EXECUTE 'DROP INDEX IF EXISTS app.uq_leave_balance_staff_type_year';  -- the same rule again, from 59

    INSERT INTO app.leave_balance
      (tenant_id,leave_balance_id,institution_id,staff_profile_id,leave_type_id,leave_year,
       credited_days,used_days,credited_by,created_by,updated_by)
    VALUES
      (v_tenant,gen_random_uuid(),v_institution,v_staff,v_leave_type,2199,2.0,1.0,v_actor,v_actor,v_actor),
      (v_tenant,gen_random_uuid(),v_institution,v_staff,v_leave_type,2199,3.0,1.0,v_actor,v_actor,v_actor),
      (v_tenant,gen_random_uuid(),v_institution,v_staff,v_leave_type,2198,9000.0,0.0,v_actor,v_actor,v_actor),
      (v_tenant,gen_random_uuid(),v_institution,v_staff,v_leave_type,2198,9000.0,0.0,v_actor,v_actor,v_actor);

    PERFORM app.fn_reconcile_leave_balance_duplicates();

    SELECT count(*),coalesce(sum(credited_days),0),coalesce(sum(used_days),0)
      INTO v_active_count,v_credit,v_used
      FROM app.leave_balance
     WHERE tenant_id=v_tenant AND staff_profile_id=v_staff AND leave_type_id=v_leave_type
       AND leave_year=2199 AND balance_state='ACTIVE';
    SELECT count(*) INTO v_merged_count
      FROM app.leave_balance
     WHERE tenant_id=v_tenant AND staff_profile_id=v_staff AND leave_type_id=v_leave_type
       AND leave_year=2199 AND balance_state='MERGED';
    SELECT count(*) INTO v_review_count
      FROM app.leave_balance
     WHERE tenant_id=v_tenant AND staff_profile_id=v_staff AND leave_type_id=v_leave_type
       AND leave_year=2198 AND balance_state='REVIEW_REQUIRED';
    SELECT count(*) INTO v_report_count
      FROM app.leave_balance_duplicate_report
     WHERE tenant_id=v_tenant AND staff_profile_id=v_staff AND leave_type_id=v_leave_type;

    IF v_active_count<>1 OR v_credit<>5.0 OR v_used<>2.0 OR v_merged_count<>1 THEN
        RAISE EXCEPTION 'safe duplicate group was not merged by summing credited and used days';
    END IF;
    IF v_review_count<>2 THEN
        RAISE EXCEPTION 'ambiguous/overflow duplicate rows were not retained for review';
    END IF;
    IF v_report_count<>4 THEN
        RAISE EXCEPTION 'duplicate report did not preserve every source balance row';
    END IF;
    IF (SELECT count(*) FROM app.leave_balance
         WHERE tenant_id=v_tenant AND staff_profile_id=v_staff AND leave_type_id=v_leave_type)<>4 THEN
        RAISE EXCEPTION 'source balance rows were deleted instead of retained and classified';
    END IF;

    EXECUTE 'CREATE UNIQUE INDEX uq_leave_balance_staff_type_year_active
             ON app.leave_balance (tenant_id,staff_profile_id,leave_type_id,leave_year)
             WHERE balance_state=''ACTIVE''';
END $$;
ROLLBACK;
