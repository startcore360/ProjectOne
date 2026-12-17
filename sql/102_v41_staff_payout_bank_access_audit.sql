BEGIN;

-- Records full payout-account disclosure without storing any bank or account values.
CREATE TABLE app.staff_payout_bank_access_audit (
  tenant_id uuid NOT NULL,
  staff_payout_bank_access_audit_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  staff_profile_id uuid NOT NULL,
  viewer_user_id uuid NOT NULL,
  access_kind text NOT NULL CHECK (access_kind IN ('STAFF_SELF_VIEW','BANK_EXPORT')),
  accessed_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (tenant_id,staff_payout_bank_access_audit_id),
  FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,staff_profile_id) REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT,
  CHECK (viewer_user_id IS NOT NULL)
);

CREATE OR REPLACE FUNCTION app.fn_staff_payout_bank_access_audit_immutable()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'STAFF_PAYOUT_BANK_AUDIT_IMMUTABLE: Full account access history is append-only.'
    USING ERRCODE='23514';
END $$;
CREATE TRIGGER trg_staff_payout_bank_access_audit_immutable
  BEFORE UPDATE OR DELETE ON app.staff_payout_bank_access_audit
  FOR EACH ROW EXECUTE FUNCTION app.fn_staff_payout_bank_access_audit_immutable();

CREATE INDEX ix_staff_payout_bank_access_audit_staff
  ON app.staff_payout_bank_access_audit(tenant_id,institution_id,staff_profile_id,accessed_at DESC);

ALTER TABLE app.staff_payout_bank_access_audit ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_payout_bank_access_audit FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.staff_payout_bank_access_audit
  USING (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
  WITH CHECK (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.staff_payout_bank_access_audit AS RESTRICTIVE
  USING (institution_id IS NULL OR current_setting('app.institution_scope',true)='ALL'
    OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
  WITH CHECK (institution_id IS NULL OR current_setting('app.institution_scope',true)='ALL'
    OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT,UPDATE,DELETE ON app.staff_payout_bank_access_audit TO edu_app;

COMMIT;
