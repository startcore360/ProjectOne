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
