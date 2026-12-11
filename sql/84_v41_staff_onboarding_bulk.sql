BEGIN;

-- C4 uses the existing app.import_job / app.import_row_error framework (import_kind='STAFF').
-- These narrow indexes support institution-scoped staff imports and checklist/readiness joins;
-- no parallel import-job tables or credential storage are introduced.
CREATE INDEX IF NOT EXISTS ix_import_job_staff_institution
    ON app.import_job (tenant_id, institution_id, created_at DESC)
    WHERE import_kind = 'STAFF';
CREATE INDEX IF NOT EXISTS ix_staff_assignment_institution_active
    ON app.staff_assignment (tenant_id, institution_id, staff_profile_id)
    WHERE status = 'ACTIVE';

-- Persist employment details supplied by the STAFF CSV. Nullable columns preserve existing profiles.
ALTER TABLE app.staff_profile
    ADD COLUMN IF NOT EXISTS employment_type text,
    ADD COLUMN IF NOT EXISTS qualification text,
    ADD COLUMN IF NOT EXISTS experience_years numeric(4,1);

DO $staff_fields$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_profile'::regclass
                   AND conname='ck_staff_profile_employment_type') THEN
        ALTER TABLE app.staff_profile ADD CONSTRAINT ck_staff_profile_employment_type
            CHECK (employment_type IS NULL OR employment_type IN ('PERMANENT','CONTRACT','PART_TIME','VISITING'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.staff_profile'::regclass
                   AND conname='ck_staff_profile_experience_years') THEN
        ALTER TABLE app.staff_profile ADD CONSTRAINT ck_staff_profile_experience_years
            CHECK (experience_years IS NULL OR experience_years >= 0);
    END IF;
END $staff_fields$;

COMMIT;
