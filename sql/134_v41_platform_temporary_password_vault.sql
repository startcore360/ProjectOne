BEGIN;

-- TPA-16 for platform accounts: the temporary password of a platform user or of an institution's first admin is
-- kept encrypted until the person sets their own (or 7 days pass). The key is outside the database.
CREATE TABLE IF NOT EXISTS platform.temp_credential (
  kind text NOT NULL,
  subject_id uuid NOT NULL,
  user_account_id uuid,
  ciphertext bytea NOT NULL,
  nonce bytea NOT NULL,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL,
  CONSTRAINT pk_platform_temp_credential PRIMARY KEY (kind, subject_id),
  CONSTRAINT ck_platform_temp_credential_kind CHECK (kind IN ('PLATFORM_USER', 'TENANT_ADMIN'))
);
COMMENT ON TABLE platform.temp_credential IS 'Encrypted temporary password of a platform user (subject = platform_user_id) or a tenant first admin (subject = tenant_id). Deleted at first password change or after expires_at (TPA-16).';
CREATE INDEX IF NOT EXISTS ix_platform_temp_credential_account ON platform.temp_credential (user_account_id) WHERE user_account_id IS NOT NULL;
GRANT SELECT, INSERT, UPDATE, DELETE ON platform.temp_credential TO edu_platform;

COMMIT;
