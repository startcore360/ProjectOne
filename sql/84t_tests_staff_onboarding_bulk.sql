-- C4 staff bulk contract checks. Run after migration 84.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='ix_import_job_staff_institution') THEN
        RAISE EXCEPTION 'staff import index is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='ix_staff_assignment_institution_active') THEN
        RAISE EXCEPTION 'active staff assignment index is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname='ck_import_job_import_kind'
          AND pg_get_constraintdef(oid) LIKE '%STAFF%'
    ) THEN
        RAISE EXCEPTION 'existing import job framework does not allow STAFF import kind';
    END IF;
END $$;
