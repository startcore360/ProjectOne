BEGIN;

-- C1: tenant-scoped email outbox. Payloads are non-secret template fields only; password-like
-- keys are rejected at the database boundary as a second line of defence.
CREATE TABLE IF NOT EXISTS app.email_outbox (
    tenant_id uuid NOT NULL,
    email_outbox_id uuid NOT NULL,
    to_address text NOT NULL,
    template_name text NOT NULL,
    payload_json text NOT NULL DEFAULT '{}',
    status text NOT NULL DEFAULT 'PENDING',
    attempts integer NOT NULL DEFAULT 0,
    last_error text,
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    sent_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_email_outbox PRIMARY KEY (tenant_id, email_outbox_id),
    CONSTRAINT ck_email_outbox_recipient CHECK (char_length(to_address) BETWEEN 3 AND 254),
    CONSTRAINT ck_email_outbox_template CHECK (template_name IN ('WELCOME_NEW_USER', 'PASSWORD_RESET')),
    CONSTRAINT ck_email_outbox_payload_object CHECK (left(btrim(payload_json), 1) = '{' AND right(btrim(payload_json), 1) = '}'),
    CONSTRAINT ck_email_outbox_no_password CHECK (
        payload_json !~* '"(password|temporaryPassword|temporary_password|tempPassword)"[[:space:]]*:'
    ),
    CONSTRAINT ck_email_outbox_status CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'NOT_CONFIGURED')),
    CONSTRAINT ck_email_outbox_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_email_outbox_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_email_outbox_tenant FOREIGN KEY (tenant_id)
        REFERENCES app.tenant_local (tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_email_outbox_created_by FOREIGN KEY (tenant_id, created_by)
        REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_email_outbox_updated_by FOREIGN KEY (tenant_id, updated_by)
        REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT
);

DROP TRIGGER IF EXISTS trg_touch ON app.email_outbox;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.email_outbox FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

CREATE INDEX IF NOT EXISTS ix_email_outbox_due
    ON app.email_outbox (tenant_id, status, next_attempt_at, created_at);

ALTER TABLE app.email_outbox ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.email_outbox FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.email_outbox
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
GRANT SELECT, INSERT, UPDATE, DELETE ON app.email_outbox TO edu_app;
GRANT SELECT ON app.email_outbox TO edu_report;

COMMIT;
