BEGIN;

-- C1: one-time sign-in sheet tracking. The PDF is never stored in this table or on disk;
-- only its owner, availability window and atomic one-time-consumption state are persisted.
CREATE TABLE IF NOT EXISTS app.import_sign_in_sheet (
    tenant_id uuid NOT NULL,
    import_job_id uuid NOT NULL,
    requesting_user_id uuid NOT NULL,
    status text NOT NULL DEFAULT 'AVAILABLE',
    expires_at timestamptz NOT NULL,
    downloaded_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_import_sign_in_sheet PRIMARY KEY (tenant_id, import_job_id),
    CONSTRAINT ck_import_sign_in_sheet_status CHECK (status IN ('AVAILABLE', 'DOWNLOADED', 'EXPIRED')),
    CONSTRAINT ck_import_sign_in_sheet_downloaded CHECK ((status = 'DOWNLOADED') = (downloaded_at IS NOT NULL)),
    CONSTRAINT ck_import_sign_in_sheet_expiry CHECK (expires_at > created_at),
    CONSTRAINT ck_import_sign_in_sheet_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_import_sign_in_sheet_tenant FOREIGN KEY (tenant_id)
        REFERENCES app.tenant_local (tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_import_sign_in_sheet_job FOREIGN KEY (tenant_id, import_job_id)
        REFERENCES app.import_job (tenant_id, import_job_id) ON DELETE RESTRICT,
    CONSTRAINT fk_import_sign_in_sheet_requester FOREIGN KEY (tenant_id, requesting_user_id)
        REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_import_sign_in_sheet_created_by FOREIGN KEY (tenant_id, created_by)
        REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_import_sign_in_sheet_updated_by FOREIGN KEY (tenant_id, updated_by)
        REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT
);

DROP TRIGGER IF EXISTS trg_touch ON app.import_sign_in_sheet;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.import_sign_in_sheet FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

CREATE INDEX IF NOT EXISTS ix_import_sign_in_sheet_expiry
    ON app.import_sign_in_sheet (tenant_id, status, expires_at);

ALTER TABLE app.import_sign_in_sheet ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.import_sign_in_sheet FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.import_sign_in_sheet
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
GRANT SELECT, INSERT, UPDATE, DELETE ON app.import_sign_in_sheet TO edu_app;
GRANT SELECT ON app.import_sign_in_sheet TO edu_report;

COMMIT;
