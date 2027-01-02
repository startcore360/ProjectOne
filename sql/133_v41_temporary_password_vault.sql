BEGIN;

-- Product Owner decision TPA-16 (2026-12-03): an admin may see a temporary password again until the person
-- sets their own, for up to 7 days. Only the encrypted value is kept (AES-256-GCM, key outside the database).
CREATE TABLE IF NOT EXISTS app.temp_credential (
  tenant_id uuid NOT NULL,
  user_account_id uuid NOT NULL,
  ciphertext bytea NOT NULL,
  nonce bytea NOT NULL,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL,
  CONSTRAINT pk_temp_credential PRIMARY KEY (tenant_id, user_account_id),
  CONSTRAINT fk_temp_credential_user FOREIGN KEY (tenant_id, user_account_id)
    REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE CASCADE
);
COMMENT ON TABLE app.temp_credential IS 'Encrypted temporary password of an account that has not yet set its own. Deleted at first password change or after expires_at (TPA-16).';

ALTER TABLE app.temp_credential ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.temp_credential FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.temp_credential;
CREATE POLICY p_tenant ON app.temp_credential
  USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
  WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
GRANT SELECT, INSERT, UPDATE, DELETE ON app.temp_credential TO edu_app;

COMMIT;
