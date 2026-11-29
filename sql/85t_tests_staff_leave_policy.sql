-- C5 leave policy contract checks. Run after migration 85.
DO $$
BEGIN
    IF to_regclass('app.staff_leave_policy') IS NULL THEN
        RAISE EXCEPTION 'staff_leave_policy table is missing';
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
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_leave_balance_staff_type_year') THEN
        RAISE EXCEPTION 'staff leave balance uniqueness key is missing';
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
