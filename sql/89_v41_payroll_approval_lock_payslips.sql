BEGIN;

-- Payslip PDF is a distinct protected file purpose; preserve the current allow-list.
DO $purpose$
DECLARE v_def text;
BEGIN
 SELECT pg_get_constraintdef(oid) INTO v_def FROM pg_constraint
  WHERE conrelid='app.file_object'::regclass AND conname='ck_file_object_purpose';
 IF v_def IS NULL OR position('ARRAY[' IN v_def)=0 THEN
   RAISE EXCEPTION 'CK_FILE_OBJECT_PURPOSE_UNEXPECTED: %',coalesce(v_def,'<missing>');
 END IF;
 IF position('''PAYSLIP''' IN v_def)=0 THEN
   ALTER TABLE app.file_object DROP CONSTRAINT ck_file_object_purpose;
   EXECUTE 'ALTER TABLE app.file_object ADD CONSTRAINT ck_file_object_purpose '
     || replace(v_def,'ARRAY[','ARRAY[''PAYSLIP''::text, ');
 END IF;
END $purpose$;
ALTER TABLE app.payroll_run ADD COLUMN payment_reference text;
ALTER TABLE app.payroll_run ADD COLUMN payment_date date;
ALTER TABLE app.payroll_run ADD COLUMN finalised_by uuid;
ALTER TABLE app.payroll_run ADD COLUMN approval_request_id uuid;
ALTER TABLE app.payroll_run ADD CONSTRAINT uq_payroll_run_approval UNIQUE(tenant_id,approval_request_id);
ALTER TABLE app.payroll_run ADD CONSTRAINT fk_payroll_run_approval
  FOREIGN KEY(tenant_id,approval_request_id) REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT;
ALTER TABLE app.payroll_line ADD COLUMN is_run_creator_payee boolean NOT NULL DEFAULT false;

CREATE TABLE app.payroll_run_decision (
 tenant_id uuid NOT NULL, payroll_run_decision_id uuid NOT NULL, institution_id uuid NOT NULL,
 payroll_run_id uuid NOT NULL, approval_request_id uuid NOT NULL,
 decision text NOT NULL CHECK(decision IN ('APPROVED','REJECTED')),
 decision_note text, decided_at timestamptz NOT NULL DEFAULT now(), decided_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,payroll_run_decision_id), UNIQUE(tenant_id,approval_request_id),
 FOREIGN KEY(tenant_id,institution_id,payroll_run_id)
   REFERENCES app.payroll_run(tenant_id,institution_id,payroll_run_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,approval_request_id)
   REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT
);
CREATE OR REPLACE FUNCTION app.fn_payroll_run_decision_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'PAYROLL_DECISION_IMMUTABLE: Payroll approval outcomes are append-only.' USING ERRCODE='23514'; END $$;
CREATE TRIGGER trg_payroll_run_decision_immutable BEFORE UPDATE OR DELETE ON app.payroll_run_decision
 FOR EACH ROW EXECUTE FUNCTION app.fn_payroll_run_decision_immutable();


CREATE TABLE app.payroll_unlock_request (
 tenant_id uuid NOT NULL, payroll_unlock_request_id uuid NOT NULL, payroll_run_id uuid NOT NULL,
 institution_id uuid NOT NULL, approval_request_id uuid NOT NULL, reason text NOT NULL, status text NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','APPROVED','REJECTED','USED')),
 requested_at timestamptz NOT NULL DEFAULT now(), requested_by uuid NOT NULL,
 decided_at timestamptz, decided_by uuid, decision_note text,
 PRIMARY KEY(tenant_id,payroll_unlock_request_id), UNIQUE(tenant_id,approval_request_id),
 FOREIGN KEY(tenant_id,institution_id,payroll_run_id) REFERENCES app.payroll_run(tenant_id,institution_id,payroll_run_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,approval_request_id) REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT,
 CHECK(length(btrim(reason))>0), CHECK(decided_by IS NULL OR decided_by<>requested_by)
);
CREATE OR REPLACE FUNCTION app.fn_payroll_unlock_request_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='DELETE' THEN
   RAISE EXCEPTION 'PAYROLL_UNLOCK_AUDIT_IMMUTABLE: Unlock requests cannot be removed.' USING ERRCODE='23514';
 END IF;
 IF NEW.tenant_id IS DISTINCT FROM OLD.tenant_id
    OR NEW.payroll_unlock_request_id IS DISTINCT FROM OLD.payroll_unlock_request_id
    OR NEW.payroll_run_id IS DISTINCT FROM OLD.payroll_run_id
    OR NEW.institution_id IS DISTINCT FROM OLD.institution_id
    OR NEW.reason IS DISTINCT FROM OLD.reason
    OR NEW.requested_by IS DISTINCT FROM OLD.requested_by
    OR NEW.requested_at IS DISTINCT FROM OLD.requested_at
    OR NEW.approval_request_id IS DISTINCT FROM OLD.approval_request_id THEN
   RAISE EXCEPTION 'PAYROLL_UNLOCK_REASON_IMMUTABLE: The unlock reason and requester cannot be changed.' USING ERRCODE='23514';
 END IF;
 IF OLD.status IN ('APPROVED','REJECTED','USED') AND NEW.status<>OLD.status THEN
   IF NOT (OLD.status='APPROVED' AND NEW.status='USED') THEN
     RAISE EXCEPTION 'PAYROLL_UNLOCK_DECISION_IMMUTABLE: This unlock decision is final.' USING ERRCODE='23514';
   END IF;
 END IF;
 IF OLD.status<>'PENDING' AND (
    NEW.decided_by IS DISTINCT FROM OLD.decided_by
    OR NEW.decided_at IS DISTINCT FROM OLD.decided_at
    OR NEW.decision_note IS DISTINCT FROM OLD.decision_note
 ) THEN
   RAISE EXCEPTION 'PAYROLL_UNLOCK_DECISION_IMMUTABLE: The approver and decision note cannot be changed.' USING ERRCODE='23514';
 END IF;
 IF OLD.status='PENDING' AND NEW.status='APPROVED' AND EXISTS (
    SELECT 1 FROM app.payroll_line l JOIN app.staff_profile s
      ON s.tenant_id=l.tenant_id AND s.staff_profile_id=l.staff_profile_id
     WHERE l.tenant_id=OLD.tenant_id AND l.payroll_run_id=OLD.payroll_run_id
       AND s.user_account_id=NEW.decided_by
 ) THEN
   RAISE EXCEPTION 'PAYROLL_UNLOCK_OWN_SALARY_APPROVAL: A staff payee cannot approve an unlock for a month containing their own pay.' USING ERRCODE='23514';
 END IF;
 IF OLD.status='PENDING' AND NEW.status IN ('APPROVED','REJECTED')
    AND (NEW.decided_by IS NULL OR NULLIF(btrim(NEW.decision_note),'') IS NULL) THEN
   RAISE EXCEPTION 'PAYROLL_UNLOCK_DECISION_REQUIRED: Record the independent approver and decision note.' USING ERRCODE='23514';
 END IF;
 IF OLD.status='PENDING' AND NEW.status NOT IN ('APPROVED','REJECTED') THEN
   RAISE EXCEPTION 'PAYROLL_UNLOCK_INVALID_TRANSITION: Decide a pending unlock once.' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_payroll_unlock_request_guard BEFORE UPDATE OR DELETE ON app.payroll_unlock_request
 FOR EACH ROW EXECUTE FUNCTION app.fn_payroll_unlock_request_guard();

CREATE UNIQUE INDEX uq_payroll_unlock_open_run ON app.payroll_unlock_request(tenant_id,payroll_run_id) WHERE status IN ('PENDING','APPROVED');

CREATE TABLE app.payroll_payslip (
 tenant_id uuid NOT NULL, payroll_payslip_id uuid NOT NULL, payroll_run_id uuid NOT NULL,
 payroll_line_id uuid NOT NULL, institution_id uuid NOT NULL, staff_profile_id uuid NOT NULL,
 file_object_id uuid, generated_at timestamptz NOT NULL DEFAULT now(), generated_by uuid NOT NULL,
 PRIMARY KEY(tenant_id,payroll_payslip_id), UNIQUE(tenant_id,payroll_run_id,staff_profile_id),
 FOREIGN KEY(tenant_id,institution_id,payroll_run_id) REFERENCES app.payroll_run(tenant_id,institution_id,payroll_run_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id,payroll_line_id) REFERENCES app.payroll_line(tenant_id,institution_id,payroll_line_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
 FOREIGN KEY(tenant_id,staff_profile_id) REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT,
 UNIQUE(tenant_id,file_object_id),
 FOREIGN KEY(tenant_id,file_object_id) REFERENCES app.file_object(tenant_id,file_id) ON DELETE RESTRICT
);
CREATE OR REPLACE FUNCTION app.fn_payroll_line_lock_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_tenant uuid; v_run uuid; v_line uuid; v_status text;
BEGIN
 IF TG_OP='DELETE' THEN
   v_tenant:=OLD.tenant_id;
   IF TG_TABLE_NAME='payroll_adjustment' THEN v_line:=OLD.payroll_line_id; ELSE v_run:=OLD.payroll_run_id; END IF;
 ELSE
   v_tenant:=NEW.tenant_id;
   IF TG_TABLE_NAME='payroll_adjustment' THEN v_line:=NEW.payroll_line_id; ELSE v_run:=NEW.payroll_run_id; END IF;
 END IF;
 IF TG_OP='UPDATE' AND TG_TABLE_NAME='payroll_line'
    AND (NEW.tenant_id IS DISTINCT FROM OLD.tenant_id
      OR NEW.institution_id IS DISTINCT FROM OLD.institution_id
      OR NEW.payroll_run_id IS DISTINCT FROM OLD.payroll_run_id
      OR NEW.staff_profile_id IS DISTINCT FROM OLD.staff_profile_id) THEN
   RAISE EXCEPTION 'PAYROLL_LINE_IDENTITY_IMMUTABLE: A payroll line cannot be moved to another staff member or month.' USING ERRCODE='23514';
 END IF;
 IF TG_OP='UPDATE' AND TG_TABLE_NAME='payroll_adjustment'
    AND (NEW.tenant_id IS DISTINCT FROM OLD.tenant_id
      OR NEW.institution_id IS DISTINCT FROM OLD.institution_id
      OR NEW.payroll_line_id IS DISTINCT FROM OLD.payroll_line_id) THEN
   RAISE EXCEPTION 'PAYROLL_ADJUSTMENT_IDENTITY_IMMUTABLE: An adjustment cannot be moved to another staff line.' USING ERRCODE='23514';
 END IF;
 IF v_line IS NOT NULL THEN
   SELECT payroll_run_id INTO v_run FROM app.payroll_line WHERE tenant_id=v_tenant AND payroll_line_id=v_line;
 END IF;
 SELECT status INTO v_status FROM app.payroll_run WHERE tenant_id=v_tenant AND payroll_run_id=v_run;
 IF v_status IS NULL THEN RAISE EXCEPTION 'PAYROLL_RUN_REQUIRED: Payroll run is unavailable.' USING ERRCODE='23503'; END IF;
 IF v_status<>'DRAFT' THEN
   RAISE EXCEPTION 'PAYROLL_MONTH_LOCKED: This payroll has been submitted; an approved unlock must return it to draft before any line or adjustment can change.' USING ERRCODE='23514';
 END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; ELSE RETURN NEW; END IF;
END $$;
CREATE TRIGGER trg_payroll_line_lock_guard BEFORE INSERT OR UPDATE OR DELETE ON app.payroll_line
 FOR EACH ROW EXECUTE FUNCTION app.fn_payroll_line_lock_guard();
CREATE TRIGGER trg_payroll_adjustment_lock_guard BEFORE INSERT OR UPDATE OR DELETE ON app.payroll_adjustment
 FOR EACH ROW EXECUTE FUNCTION app.fn_payroll_line_lock_guard();

CREATE TABLE app.payroll_salary_view_audit (
 tenant_id uuid NOT NULL, payroll_salary_view_audit_id uuid NOT NULL, institution_id uuid NOT NULL,
 staff_profile_id uuid, viewer_user_id uuid NOT NULL, view_kind text NOT NULL CHECK(view_kind IN ('SALARY_COMPONENTS','SALARY_TEMPLATES','SALARY_ASSIGNMENT','PAYROLL_LINE','PAYSLIP','BANK_EXPORT')),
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
 IF NEW.tenant_id IS DISTINCT FROM OLD.tenant_id
    OR NEW.institution_id IS DISTINCT FROM OLD.institution_id
    OR NEW.payroll_month IS DISTINCT FROM OLD.payroll_month
    OR NEW.created_by IS DISTINCT FROM OLD.created_by THEN
   RAISE EXCEPTION 'PAYROLL_RUN_IDENTITY_IMMUTABLE: A payroll run cannot be moved to another institution, month or creator.' USING ERRCODE='23514';
 END IF;
 IF OLD.status IN ('LOCKED','PAID') AND NEW.status=OLD.status
    AND (to_jsonb(NEW)-'row_version') IS DISTINCT FROM (to_jsonb(OLD)-'row_version') THEN
   RAISE EXCEPTION 'PAYROLL_MONTH_LOCKED: Request an audited unlock with a reason before changing a locked month.' USING ERRCODE='23514';
 END IF;
 IF OLD.status IN ('LOCKED','PAID') AND NEW.status<>OLD.status THEN
   IF NOT EXISTS (SELECT 1 FROM app.payroll_unlock_request u WHERE u.tenant_id=OLD.tenant_id AND u.payroll_run_id=OLD.payroll_run_id AND u.status='APPROVED') THEN
     RAISE EXCEPTION 'PAYROLL_MONTH_LOCKED: Request an unlock with a reason; the request and decision are audited.' USING ERRCODE='23514';
   END IF;
 END IF;
 IF NEW.status='APPROVED' AND (NEW.approved_by IS NULL OR NEW.approved_by=NEW.created_by) THEN
   RAISE EXCEPTION 'PAYROLL_SELF_APPROVAL: A different authorised approver must approve this run.' USING ERRCODE='23514';
 END IF;
 IF NEW.status='APPROVED' AND EXISTS (
   SELECT 1 FROM app.payroll_line l JOIN app.staff_profile s
     ON s.tenant_id=l.tenant_id AND s.staff_profile_id=l.staff_profile_id
    WHERE l.tenant_id=NEW.tenant_id AND l.payroll_run_id=NEW.payroll_run_id
      AND s.user_account_id=NEW.approved_by
 ) THEN
   RAISE EXCEPTION 'PAYROLL_OWN_SALARY_APPROVAL: An approver cannot approve a payroll run containing their own pay.' USING ERRCODE='23514';
 END IF;
 IF NEW.status='PAID' AND (NULLIF(btrim(NEW.payment_reference),'') IS NULL OR NEW.payment_date IS NULL) THEN
   RAISE EXCEPTION 'PAYROLL_PAYMENT_REFERENCE_REQUIRED: Enter the payment reference and date.' USING ERRCODE='23514';
 END IF;
 IF NEW.status<>OLD.status AND NOT (
   (OLD.status='DRAFT' AND NEW.status='SUBMITTED') OR
   (OLD.status='SUBMITTED' AND NEW.status='APPROVED') OR
   (OLD.status='SUBMITTED' AND NEW.status='DRAFT'
      AND EXISTS (SELECT 1 FROM app.payroll_run_decision d
                   WHERE d.tenant_id=OLD.tenant_id AND d.payroll_run_id=OLD.payroll_run_id
                     AND d.approval_request_id=OLD.approval_request_id AND d.decision='REJECTED')) OR
   (OLD.status='APPROVED' AND NEW.status='LOCKED') OR
   (OLD.status='LOCKED' AND NEW.status='PAID') OR
   (OLD.status IN ('LOCKED','PAID') AND NEW.status='DRAFT'
      AND EXISTS (SELECT 1 FROM app.payroll_unlock_request u
                   WHERE u.tenant_id=OLD.tenant_id AND u.payroll_run_id=OLD.payroll_run_id AND u.status='APPROVED'))
 ) THEN
   RAISE EXCEPTION 'PAYROLL_INVALID_TRANSITION: Payroll must follow draft, submitted, approved, locked and paid; locked changes require an approved unlock.' USING ERRCODE='23514';
 END IF;
 IF OLD.status IN ('LOCKED','PAID') AND NEW.status='DRAFT' THEN
   UPDATE app.payroll_unlock_request SET status='USED'
    WHERE tenant_id=OLD.tenant_id AND payroll_run_id=OLD.payroll_run_id AND status='APPROVED';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_payroll_state_guard BEFORE UPDATE ON app.payroll_run FOR EACH ROW EXECUTE FUNCTION app.fn_payroll_state_guard();

DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['payroll_unlock_request','payroll_payslip','payroll_salary_view_audit','payroll_run_decision'] LOOP
  EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t); EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
  EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
  EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON app.%I TO edu_app',t); END LOOP;
END $$;
REVOKE UPDATE,DELETE ON app.payroll_salary_view_audit FROM edu_app;
REVOKE UPDATE,DELETE ON app.payroll_run_decision FROM edu_app;
COMMIT;
