BEGIN;

CREATE TABLE app.hall_ticket_check_policy (
    tenant_id uuid NOT NULL,
    hall_ticket_check_policy_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    attendance_check_enabled boolean NOT NULL DEFAULT true,
    fee_check_enabled boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_hall_ticket_check_policy PRIMARY KEY (tenant_id, hall_ticket_check_policy_id),
    CONSTRAINT uq_hall_ticket_check_policy_institution UNIQUE (tenant_id, institution_id),
    CONSTRAINT fk_hall_ticket_check_policy_institution FOREIGN KEY (tenant_id, institution_id)
        REFERENCES app.institution(tenant_id, institution_id) ON DELETE RESTRICT,
    CONSTRAINT ck_hall_ticket_check_policy_version CHECK (row_version >= 1),
    CONSTRAINT ck_hall_ticket_check_policy_updated CHECK (updated_at >= created_at)
);

CREATE TABLE app.hall_ticket_override (
    tenant_id uuid NOT NULL,
    hall_ticket_override_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    hall_ticket_id uuid NOT NULL,
    reason text NOT NULL,
    overridden_by_user_id uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    CONSTRAINT pk_hall_ticket_override PRIMARY KEY (tenant_id, hall_ticket_override_id),
    CONSTRAINT fk_hall_ticket_override_ticket FOREIGN KEY (tenant_id, hall_ticket_id)
        REFERENCES app.hall_ticket(tenant_id, hall_ticket_id) ON DELETE RESTRICT,
    CONSTRAINT fk_hall_ticket_override_institution FOREIGN KEY (tenant_id, institution_id)
        REFERENCES app.institution(tenant_id, institution_id) ON DELETE RESTRICT,
    CONSTRAINT fk_hall_ticket_override_actor FOREIGN KEY (tenant_id, overridden_by_user_id)
        REFERENCES app.user_account(tenant_id, user_account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_hall_ticket_override_reason CHECK (char_length(btrim(reason)) BETWEEN 1 AND 500)
);

CREATE INDEX ix_hall_ticket_override_ticket
    ON app.hall_ticket_override(tenant_id, hall_ticket_id, created_at DESC);

CREATE OR REPLACE FUNCTION app.fn_hall_ticket_override_immutable()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $fn$
BEGIN
    RAISE EXCEPTION 'HALL_TICKET_OVERRIDE_IMMUTABLE' USING ERRCODE='55000';
END $fn$;

CREATE TRIGGER trg_hall_ticket_override_immutable
    BEFORE UPDATE OR DELETE ON app.hall_ticket_override
    FOR EACH ROW EXECUTE FUNCTION app.fn_hall_ticket_override_immutable();

CREATE TRIGGER trg_touch BEFORE UPDATE ON app.hall_ticket_check_policy
    FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

ALTER TABLE app.hall_ticket_check_policy ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.hall_ticket_check_policy FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.hall_ticket_check_policy
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
CREATE POLICY p_institution ON app.hall_ticket_check_policy AS RESTRICTIVE
    USING (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
      OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
    WITH CHECK (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
      OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));

ALTER TABLE app.hall_ticket_override ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.hall_ticket_override FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.hall_ticket_override
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
CREATE POLICY p_institution ON app.hall_ticket_override AS RESTRICTIVE
    USING (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
      OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
    WITH CHECK (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
      OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));

GRANT SELECT, INSERT, UPDATE, DELETE ON app.hall_ticket_check_policy TO edu_app;
GRANT SELECT, INSERT ON app.hall_ticket_override TO edu_app;
GRANT SELECT ON app.hall_ticket_check_policy, app.hall_ticket_override TO edu_report;

COMMIT;
