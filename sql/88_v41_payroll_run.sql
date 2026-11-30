BEGIN;
CREATE TABLE app.payroll_run (
 tenant_id uuid NOT NULL, payroll_run_id uuid NOT NULL, institution_id uuid NOT NULL,
 payroll_month date NOT NULL CHECK (date_trunc('month',payroll_month)::date=payroll_month),
 status text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','SUBMITTED','APPROVED','LOCKED','PAID')),
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 submitted_at timestamptz, approved_at timestamptz, approved_by uuid,
 locked_at timestamptz, paid_at timestamptz, row_version integer NOT NULL DEFAULT 1,
 PRIMARY KEY(tenant_id,payroll_run_id), UNIQUE(tenant_id,institution_id,payroll_run_id), UNIQUE(tenant_id,institution_id,payroll_month),
 FOREIGN KEY(tenant_id) REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CHECK (row_version>0), CHECK (approved_by IS NULL OR approved_by<>created_by)
);
CREATE TABLE app.payroll_line (
 tenant_id uuid NOT NULL, payroll_line_id uuid NOT NULL, payroll_run_id uuid NOT NULL,
 institution_id uuid NOT NULL, staff_profile_id uuid NOT NULL,
 present_days numeric(6,2) NOT NULL DEFAULT 0, half_days numeric(6,2) NOT NULL DEFAULT 0,
 paid_leave_days numeric(6,2) NOT NULL DEFAULT 0, loss_of_pay_days numeric(6,2) NOT NULL DEFAULT 0,
 working_days numeric(6,2) NOT NULL CHECK (working_days>0),
 basic_amount numeric(14,2) NOT NULL, earnings numeric(14,2) NOT NULL,
 deductions numeric(14,2) NOT NULL, loss_of_pay_amount numeric(14,2) NOT NULL,
 gross_amount numeric(14,2) NOT NULL, net_amount numeric(14,2) NOT NULL,
 calculation_note text NOT NULL,
 PRIMARY KEY(tenant_id,payroll_line_id), UNIQUE(tenant_id,institution_id,payroll_line_id), UNIQUE(tenant_id,payroll_run_id,staff_profile_id),
 FOREIGN KEY(tenant_id,institution_id,payroll_run_id) REFERENCES app.payroll_run(tenant_id,institution_id,payroll_run_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,staff_profile_id) REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT,
 CHECK (present_days>=0 AND half_days>=0 AND paid_leave_days>=0 AND loss_of_pay_days>=0),
 CHECK (basic_amount>=0 AND earnings>=0 AND deductions>=0 AND loss_of_pay_amount>=0 AND gross_amount>=0 AND net_amount>=0)
);
CREATE TABLE app.payroll_adjustment (
 tenant_id uuid NOT NULL, payroll_adjustment_id uuid NOT NULL, payroll_line_id uuid NOT NULL, institution_id uuid NOT NULL,
 adjustment_kind text NOT NULL CHECK (adjustment_kind IN ('BONUS','ADVANCE_RECOVERY','ARREARS','OTHER')),
 amount numeric(14,2) NOT NULL CHECK (amount>0), reason text NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,payroll_adjustment_id),
 FOREIGN KEY(tenant_id,institution_id,payroll_line_id) REFERENCES app.payroll_line(tenant_id,institution_id,payroll_line_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT
);
CREATE TABLE app.payroll_ledger_entry (
 tenant_id uuid NOT NULL, payroll_ledger_entry_id uuid NOT NULL, payroll_run_id uuid NOT NULL,
 payroll_line_id uuid NOT NULL, institution_id uuid NOT NULL, staff_profile_id uuid NOT NULL,
 entry_kind text NOT NULL, amount numeric(14,2) NOT NULL, entry_reference text NOT NULL,
 recorded_at timestamptz NOT NULL DEFAULT now(), recorded_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,payroll_ledger_entry_id),
 FOREIGN KEY(tenant_id,institution_id,payroll_run_id) REFERENCES app.payroll_run(tenant_id,institution_id,payroll_run_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id,payroll_line_id) REFERENCES app.payroll_line(tenant_id,institution_id,payroll_line_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,staff_profile_id) REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT
);
CREATE OR REPLACE FUNCTION app.fn_payroll_ledger_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'PAYROLL_LEDGER_IMMUTABLE: Payroll history is append-only.' USING ERRCODE='23514'; END $$;
CREATE TRIGGER trg_payroll_ledger_immutable BEFORE UPDATE OR DELETE ON app.payroll_ledger_entry FOR EACH ROW EXECUTE FUNCTION app.fn_payroll_ledger_immutable();
CREATE INDEX ix_payroll_line_staff ON app.payroll_line(tenant_id,institution_id,staff_profile_id);
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['payroll_run','payroll_line','payroll_adjustment','payroll_ledger_entry'] LOOP
  EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t); EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
  EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
  EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON app.%I TO edu_app',t); EXECUTE format('GRANT SELECT ON app.%I TO edu_report',t);
 END LOOP;
END $$;
REVOKE UPDATE,DELETE ON app.payroll_ledger_entry FROM edu_app;
COMMIT;
