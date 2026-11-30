BEGIN;
ALTER TABLE app.payroll_run ADD COLUMN payment_reference text;
ALTER TABLE app.payroll_run ADD COLUMN payment_date date;
ALTER TABLE app.payroll_run ADD COLUMN finalised_by uuid;
ALTER TABLE app.payroll_line ADD COLUMN is_run_creator_payee boolean NOT NULL DEFAULT false;
ALTER TABLE app.payroll_adjustment ADD COLUMN institution_id uuid NOT NULL;
ALTER TABLE app.payroll_adjustment ADD CONSTRAINT fk_payroll_adjustment_institution FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT;
ALTER TABLE app.payroll_adjustment ADD CONSTRAINT fk_payroll_adjustment_line_institution FOREIGN KEY(tenant_id,payroll_line_id) REFERENCES app.payroll_line(tenant_id,payroll_line_id) ON DELETE RESTRICT;

CREATE TABLE app.payroll_unlock_request (
 tenant_id uuid NOT NULL, payroll_unlock_request_id uuid NOT NULL, payroll_run_id uuid NOT NULL,
 institution_id uuid NOT NULL, reason text NOT NULL, status text NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','APPROVED','REJECTED')),
 requested_at timestamptz NOT NULL DEFAULT now(), requested_by uuid NOT NULL,
 decided_at timestamptz, decided_by uuid, decision_note text,
 PRIMARY KEY(tenant_id,payroll_unlock_request_id),
 FOREIGN KEY(tenant_id,payroll_run_id) REFERENCES app.payroll_run(tenant_id,payroll_run_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 CHECK(length(btrim(reason))>0), CHECK(decided_by IS NULL OR decided_by<>requested_by)
);
CREATE TABLE app.payroll_payslip (
 tenant_id uuid NOT NULL, payroll_payslip_id uuid NOT NULL, payroll_run_id uuid NOT NULL,
 payroll_line_id uuid NOT NULL, institution_id uuid NOT NULL, staff_profile_id uuid NOT NULL,
 file_object_id uuid, generated_at timestamptz NOT NULL DEFAULT now(), generated_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,payroll_payslip_id), UNIQUE(tenant_id,payroll_run_id,staff_profile_id),
 FOREIGN KEY(tenant_id,payroll_run_id) REFERENCES app.payroll_run(tenant_id,payroll_run_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,payroll_line_id) REFERENCES app.payroll_line(tenant_id,payroll_line_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,staff_profile_id) REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT
);
CREATE TABLE app.payroll_salary_view_audit (
 tenant_id uuid NOT NULL, payroll_salary_view_audit_id uuid NOT NULL, institution_id uuid NOT NULL,
 staff_profile_id uuid NOT NULL, viewer_user_id uuid NOT NULL, view_kind text NOT NULL CHECK(view_kind IN ('SALARY_ASSIGNMENT','PAYROLL_LINE','PAYSLIP','BANK_EXPORT')),
 viewed_at timestamptz NOT NULL DEFAULT now(), correlation_id text,
 PRIMARY KEY(tenant_id,payroll_salary_view_audit_id),
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,staff_profile_id) REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT
);
CREATE OR REPLACE FUNCTION app.fn_payroll_sensitive_audit_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'PAYROLL_AUDIT_IMMUTABLE: Salary access history cannot be changed.' USING ERRCODE='23514'; END $$;
CREATE TRIGGER trg_payroll_salary_view_audit_immutable BEFORE UPDATE OR DELETE ON app.payroll_salary_view_audit FOR EACH ROW EXECUTE FUNCTION app.fn_payroll_sensitive_audit_immutable();

CREATE OR REPLACE FUNCTION app.fn_payroll_state_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF OLD.status IN ('LOCKED','PAID') AND NEW.status<>OLD.status THEN
   IF NOT EXISTS (SELECT 1 FROM app.payroll_unlock_request u WHERE u.tenant_id=OLD.tenant_id AND u.payroll_run_id=OLD.payroll_run_id AND u.status='APPROVED') THEN
     RAISE EXCEPTION 'PAYROLL_MONTH_LOCKED: Request an unlock with a reason; the request and decision are audited.' USING ERRCODE='23514';
   END IF;
 END IF;
 IF NEW.status='APPROVED' AND (NEW.approved_by IS NULL OR NEW.approved_by=NEW.created_by) THEN
   RAISE EXCEPTION 'PAYROLL_SELF_APPROVAL: A different authorised approver must approve this run.' USING ERRCODE='23514';
 END IF;
 IF NEW.status='PAID' AND (NULLIF(btrim(NEW.payment_reference),'') IS NULL OR NEW.payment_date IS NULL) THEN
   RAISE EXCEPTION 'PAYROLL_PAYMENT_REFERENCE_REQUIRED: Enter the payment reference and date.' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_payroll_state_guard BEFORE UPDATE ON app.payroll_run FOR EACH ROW EXECUTE FUNCTION app.fn_payroll_state_guard();

DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['payroll_unlock_request','payroll_payslip','payroll_salary_view_audit'] LOOP
  EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t); EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
  EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
  EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON app.%I TO edu_app',t); EXECUTE format('GRANT SELECT ON app.%I TO edu_report',t);
 END LOOP;
END $$;
REVOKE UPDATE,DELETE ON app.payroll_salary_view_audit FROM edu_app;
COMMIT;
