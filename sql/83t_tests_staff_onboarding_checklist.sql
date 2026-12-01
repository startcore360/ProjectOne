-- C4 checklist schema contract checks. Run after migration 83.
DO $$
BEGIN
    IF to_regclass('app.staff_onboarding_checklist') IS NULL THEN
        RAISE EXCEPTION 'staff_onboarding_checklist table is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_staff_onboarding_checklist_status') THEN
        RAISE EXCEPTION 'checklist status constraint is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_staff_onboarding_checklist_waived') THEN
        RAISE EXCEPTION 'waived-reason constraint is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_staff_onboarding_checklist_completed') THEN
        RAISE EXCEPTION 'completion actor/time constraint is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
         WHERE n.nspname='app' AND c.relname='staff_onboarding_checklist' AND c.relrowsecurity AND c.relforcerowsecurity
    ) THEN
        RAISE EXCEPTION 'checklist must have enabled and forced RLS';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_staff_onboarding_checklist_template') THEN
        RAISE EXCEPTION 'institution template uniqueness index is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='uq_staff_onboarding_checklist_staff_item') THEN
        RAISE EXCEPTION 'staff item uniqueness index is missing';
    END IF;
END $$;
