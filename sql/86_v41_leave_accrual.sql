BEGIN;

-- One run per institution, leave type and exact period. A unique key makes
-- retries safe even when multiple scheduler nodes start the same period.
CREATE TABLE app.staff_leave_credit_run (
    tenant_id uuid NOT NULL,
    staff_leave_credit_run_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    leave_type_id uuid NOT NULL,
    staff_category text NOT NULL DEFAULT 'ALL',
    period_start date NOT NULL,
    period_end date NOT NULL,
    run_kind text NOT NULL,
    status text NOT NULL DEFAULT 'PREVIEW',
    previewed_at timestamptz NOT NULL DEFAULT now(),
    applied_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_staff_leave_credit_run PRIMARY KEY (tenant_id, staff_leave_credit_run_id),
    CONSTRAINT ck_staff_leave_credit_run_category CHECK (staff_category = 'ALL'),
    CONSTRAINT ck_staff_leave_credit_run_period CHECK (period_end >= period_start),
    CONSTRAINT ck_staff_leave_credit_run_kind CHECK (run_kind IN ('MONTHLY_ACCRUAL','YEARLY_ENTITLEMENT','CARRY_FORWARD')),
    CONSTRAINT ck_staff_leave_credit_run_status CHECK (status IN ('PREVIEW','APPLIED','FAILED')),
    CONSTRAINT ck_staff_leave_credit_run_applied CHECK ((status = 'APPLIED') = (applied_at IS NOT NULL)),
    CONSTRAINT ck_staff_leave_credit_run_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_staff_leave_credit_run_updated CHECK (updated_at >= created_at),
    CONSTRAINT fk_staff_leave_credit_run_tenant FOREIGN KEY (tenant_id)
        REFERENCES app.tenant_local (tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_leave_credit_run_institution FOREIGN KEY (tenant_id, institution_id)
        REFERENCES app.institution (tenant_id, institution_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_leave_credit_run_leave_type FOREIGN KEY (tenant_id, institution_id, leave_type_id)
        REFERENCES app.leave_type (tenant_id, institution_id, leave_type_id) ON DELETE RESTRICT,
    CONSTRAINT uq_staff_leave_credit_run_tid UNIQUE (tenant_id, staff_leave_credit_run_id)
);

CREATE UNIQUE INDEX uq_staff_leave_credit_run_period
    ON app.staff_leave_credit_run (tenant_id, institution_id, leave_type_id, period_start, period_end);
CREATE INDEX ix_staff_leave_credit_run_status
    ON app.staff_leave_credit_run (tenant_id, institution_id, status, period_start);

CREATE TABLE app.staff_leave_credit_audit (
    tenant_id uuid NOT NULL,
    staff_leave_credit_audit_id uuid NOT NULL,
    staff_leave_credit_run_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    staff_profile_id uuid NOT NULL,
    leave_balance_id uuid NOT NULL,
    credit_days numeric(5,1) NOT NULL,
    credit_reason text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    CONSTRAINT pk_staff_leave_credit_audit PRIMARY KEY (tenant_id, staff_leave_credit_audit_id),
    CONSTRAINT ck_staff_leave_credit_audit_days CHECK (credit_days > 0 AND credit_days * 2 = floor(credit_days * 2)),
    CONSTRAINT ck_staff_leave_credit_audit_reason CHECK (credit_reason IN ('MONTHLY_ACCRUAL','YEARLY_ENTITLEMENT','PRO_RATA','CARRY_FORWARD')),
    CONSTRAINT fk_staff_leave_credit_audit_run FOREIGN KEY (tenant_id, staff_leave_credit_run_id)
        REFERENCES app.staff_leave_credit_run (tenant_id, staff_leave_credit_run_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_leave_credit_audit_institution FOREIGN KEY (tenant_id, institution_id)
        REFERENCES app.institution (tenant_id, institution_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_leave_credit_audit_staff FOREIGN KEY (tenant_id, staff_profile_id)
        REFERENCES app.staff_profile (tenant_id, staff_profile_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_leave_credit_audit_balance FOREIGN KEY (tenant_id, leave_balance_id)
        REFERENCES app.leave_balance (tenant_id, leave_balance_id) ON DELETE RESTRICT,
    CONSTRAINT uq_staff_leave_credit_audit_tid UNIQUE (tenant_id, staff_leave_credit_audit_id)
);

-- A run can credit a given staff member only once, even if a worker is retried.
CREATE UNIQUE INDEX uq_staff_leave_credit_audit_run_staff
    ON app.staff_leave_credit_audit (tenant_id, staff_leave_credit_run_id, staff_profile_id);
CREATE INDEX ix_staff_leave_credit_audit_staff
    ON app.staff_leave_credit_audit (tenant_id, institution_id, staff_profile_id, created_at DESC);

DROP TRIGGER IF EXISTS trg_touch ON app.staff_leave_credit_run;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.staff_leave_credit_run
    FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

ALTER TABLE app.staff_leave_credit_run ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_leave_credit_run FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_leave_credit_run;
CREATE POLICY p_tenant ON app.staff_leave_credit_run
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

CREATE POLICY p_institution ON app.staff_leave_credit_run AS RESTRICTIVE
    USING (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
        OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
    WITH CHECK (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
        OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));

ALTER TABLE app.staff_leave_credit_audit ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_leave_credit_audit FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_leave_credit_audit;
CREATE POLICY p_tenant ON app.staff_leave_credit_audit
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

CREATE POLICY p_institution ON app.staff_leave_credit_audit AS RESTRICTIVE
    USING (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
        OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
    WITH CHECK (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL'
        OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));

GRANT SELECT, INSERT, UPDATE, DELETE ON app.staff_leave_credit_run TO edu_app;
GRANT SELECT ON app.staff_leave_credit_run TO edu_report;
GRANT SELECT, INSERT ON app.staff_leave_credit_audit TO edu_app;
GRANT SELECT ON app.staff_leave_credit_audit TO edu_report;

COMMIT;
