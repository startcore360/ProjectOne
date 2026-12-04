BEGIN;
DROP INDEX IF EXISTS app.ix_import_job_staff_institution;
DROP INDEX IF EXISTS app.ix_staff_assignment_institution_active;
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_employment_type;
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_experience_years;
ALTER TABLE app.staff_profile DROP COLUMN IF EXISTS employment_type;
ALTER TABLE app.staff_profile DROP COLUMN IF EXISTS qualification;
ALTER TABLE app.staff_profile DROP COLUMN IF EXISTS experience_years;

COMMIT;
