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
