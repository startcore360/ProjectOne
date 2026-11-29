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

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='staff_profile' AND column_name='employment_type') THEN
        RAISE EXCEPTION 'staff employment_type column is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='staff_profile' AND column_name='qualification') THEN
        RAISE EXCEPTION 'staff qualification column is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='staff_profile' AND column_name='experience_years'
                   AND numeric_precision=4 AND numeric_scale=1) THEN
        RAISE EXCEPTION 'staff experience_years numeric(4,1) column is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_profile'::regclass
                   AND conname='ck_staff_profile_employment_type'
                   AND pg_get_constraintdef(oid) LIKE '%PERMANENT%CONTRACT%PART_TIME%VISITING%') THEN
        RAISE EXCEPTION 'staff employment type check is missing or incomplete';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_profile'::regclass
                   AND conname='ck_staff_profile_experience_years'
                   AND pg_get_constraintdef(oid) LIKE '%experience_years% >= 0%') THEN
        RAISE EXCEPTION 'staff experience years non-negative check is missing';
    END IF;
END $;
