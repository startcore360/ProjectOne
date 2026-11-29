BEGIN;
DROP INDEX IF EXISTS app.ix_import_job_staff_institution;
DROP INDEX IF EXISTS app.ix_staff_assignment_institution_active;
COMMIT;
