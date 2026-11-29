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

COMMIT;
