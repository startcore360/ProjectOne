BEGIN;

-- C4: institution-owned checklist definitions and per-staff checklist instances.
-- A NULL staff_profile_id row is an institution template; non-NULL rows are staff tasks.
CREATE TABLE IF NOT EXISTS app.staff_onboarding_checklist (
    tenant_id uuid NOT NULL,
    staff_onboarding_checklist_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    staff_profile_id uuid,
    item_code text NOT NULL,
    item_label text NOT NULL,
    owner_role text NOT NULL,
    due_date date,
    status text NOT NULL DEFAULT 'PENDING',
    waived_reason text,
    completed_by uuid,
    completed_at timestamptz,
    is_enabled boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_staff_onboarding_checklist PRIMARY KEY (tenant_id, staff_onboarding_checklist_id),
    CONSTRAINT ck_staff_onboarding_checklist_code CHECK (item_code ~ '^[A-Z0-9_]{2,60}$'),
    CONSTRAINT ck_staff_onboarding_checklist_label CHECK (char_length(item_label) BETWEEN 2 AND 160),
    CONSTRAINT ck_staff_onboarding_checklist_owner CHECK (owner_role IN ('ADMIN', 'HR', 'STAFF')),
    CONSTRAINT ck_staff_onboarding_checklist_status CHECK (status IN ('PENDING', 'DONE', 'WAIVED')),
    CONSTRAINT ck_staff_onboarding_checklist_waived CHECK ((status = 'WAIVED') = (waived_reason IS NOT NULL)),
    CONSTRAINT ck_staff_onboarding_checklist_completed CHECK ((completed_by IS NULL) = (completed_at IS NULL) AND ((status = 'DONE') = (completed_by IS NOT NULL))),
    CONSTRAINT ck_staff_onboarding_checklist_row_version CHECK (row_version >= 1),
    CONSTRAINT fk_staff_onboarding_checklist_tenant FOREIGN KEY (tenant_id)
        REFERENCES app.tenant_local (tenant_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_onboarding_checklist_institution FOREIGN KEY (tenant_id, institution_id)
        REFERENCES app.institution (tenant_id, institution_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_onboarding_checklist_staff FOREIGN KEY (tenant_id, staff_profile_id)
        REFERENCES app.staff_profile (tenant_id, staff_profile_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_onboarding_checklist_completed_by FOREIGN KEY (tenant_id, completed_by)
        REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_onboarding_checklist_created_by FOREIGN KEY (tenant_id, created_by)
        REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_staff_onboarding_checklist_updated_by FOREIGN KEY (tenant_id, updated_by)
        REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_staff_onboarding_checklist_template
    ON app.staff_onboarding_checklist (tenant_id, institution_id, item_code)
    WHERE staff_profile_id IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_staff_onboarding_checklist_staff_item
    ON app.staff_onboarding_checklist (tenant_id, institution_id, staff_profile_id, item_code)
    WHERE staff_profile_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_staff_onboarding_checklist_pending
    ON app.staff_onboarding_checklist (tenant_id, institution_id, status, due_date)
    WHERE staff_profile_id IS NOT NULL;

DROP TRIGGER IF EXISTS trg_touch ON app.staff_onboarding_checklist;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.staff_onboarding_checklist
    FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

ALTER TABLE app.staff_onboarding_checklist ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_onboarding_checklist FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_onboarding_checklist;
CREATE POLICY p_tenant ON app.staff_onboarding_checklist
    USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE ON app.staff_onboarding_checklist TO edu_app;
GRANT SELECT ON app.staff_onboarding_checklist TO edu_report;

COMMIT;
