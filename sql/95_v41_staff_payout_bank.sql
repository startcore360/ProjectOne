BEGIN;

-- Staff payout account revisions are append-only. Only a revision with an exact
-- APPROVED shared-inbox outcome is effective for payroll exports.
CREATE TABLE app.staff_payout_bank_revision (
  tenant_id uuid NOT NULL,
  staff_payout_bank_revision_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  staff_profile_id uuid NOT NULL,
  revision_no integer NOT NULL CHECK (revision_no > 0),
  account_holder_name text NOT NULL CHECK (length(btrim(account_holder_name)) BETWEEN 2 AND 160),
  bank_name text NOT NULL CHECK (length(btrim(bank_name)) BETWEEN 2 AND 120),
  account_number text NOT NULL CHECK (length(btrim(account_number)) BETWEEN 6 AND 34 AND btrim(account_number) !~ '[^0-9]'),
  ifsc_code text NOT NULL CHECK (ifsc_code ~ '^[A-Z]{4}0[A-Z0-9]{6}$'),
  effective_from date NOT NULL,
  approval_request_id uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid NOT NULL,
  PRIMARY KEY (tenant_id,staff_payout_bank_revision_id),
  UNIQUE (tenant_id,institution_id,staff_profile_id,revision_no),
  UNIQUE (tenant_id,approval_request_id),
  UNIQUE (tenant_id,institution_id,staff_payout_bank_revision_id),
  FOREIGN KEY (tenant_id) REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,staff_profile_id) REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,approval_request_id)
    REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT DEFERRABLE INITIALLY DEFERRED
);

CREATE TABLE app.staff_payout_bank_decision (
  tenant_id uuid NOT NULL,
  staff_payout_bank_decision_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  staff_payout_bank_revision_id uuid NOT NULL,
  approval_request_id uuid NOT NULL,
  decision text NOT NULL CHECK (decision IN ('APPROVED','REJECTED')),
  decision_note text NOT NULL,
  decided_at timestamptz NOT NULL DEFAULT now(),
  decided_by uuid NOT NULL,
  PRIMARY KEY (tenant_id,staff_payout_bank_decision_id),
  UNIQUE (tenant_id,staff_payout_bank_revision_id),
  FOREIGN KEY (tenant_id,institution_id,staff_payout_bank_revision_id)
    REFERENCES app.staff_payout_bank_revision(tenant_id,institution_id,staff_payout_bank_revision_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id)
    REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,approval_request_id)
    REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT,
  CHECK (length(btrim(decision_note)) > 0)
);

CREATE OR REPLACE FUNCTION app.fn_staff_payout_bank_decision_guard()
RETURNS trigger LANGUAGE plpgsql AS $bank_guard$
DECLARE
  v_created_by uuid;
  v_requester uuid;
  v_institution uuid;
  v_approval_institution uuid;
  v_subject uuid;
  v_subject_type text;
  v_process text;
BEGIN
  SELECT b.created_by,b.institution_id,ar.requested_by_user_id,ar.institution_id,
         ar.subject_id,ar.subject_type,ar.process_code
    INTO v_created_by,v_institution,v_requester,v_approval_institution,
         v_subject,v_subject_type,v_process
    FROM app.staff_payout_bank_revision b
    JOIN app.approval_request ar ON ar.tenant_id=b.tenant_id
     AND ar.approval_request_id=b.approval_request_id
   WHERE b.tenant_id=NEW.tenant_id
     AND b.staff_payout_bank_revision_id=NEW.staff_payout_bank_revision_id
     AND b.approval_request_id=NEW.approval_request_id;
  IF NOT FOUND OR v_subject<>NEW.staff_payout_bank_revision_id
     OR v_subject_type<>'STAFF_BANK_ACCOUNT_CHANGE' OR v_process<>'STAFF_BANK_CHANGE'
     OR v_institution<>NEW.institution_id OR v_approval_institution<>NEW.institution_id THEN
    RAISE EXCEPTION 'STAFF_PAYOUT_BANK_APPROVAL_SCOPE: Decision must match the exact bank change request and institution.'
      USING ERRCODE='23514';
  END IF;
  IF NEW.decided_by=v_created_by OR NEW.decided_by=v_requester THEN
    RAISE EXCEPTION 'STAFF_PAYOUT_BANK_SELF_APPROVAL: The requester cannot approve their own payout account change.'
      USING ERRCODE='23514';
  END IF;
  RETURN NEW;
END $bank_guard$;
CREATE TRIGGER trg_staff_payout_bank_decision_guard
  BEFORE INSERT ON app.staff_payout_bank_decision
  FOR EACH ROW EXECUTE FUNCTION app.fn_staff_payout_bank_decision_guard();

CREATE OR REPLACE FUNCTION app.fn_staff_payout_bank_immutable()
RETURNS trigger LANGUAGE plpgsql AS $bank_immutable$
BEGIN
  RAISE EXCEPTION 'STAFF_PAYOUT_BANK_IMMUTABLE: Payout account revisions and decisions are append-only.'
    USING ERRCODE='23514';
END $bank_immutable$;
CREATE TRIGGER trg_staff_payout_bank_revision_immutable
  BEFORE UPDATE OR DELETE ON app.staff_payout_bank_revision
  FOR EACH ROW EXECUTE FUNCTION app.fn_staff_payout_bank_immutable();
CREATE TRIGGER trg_staff_payout_bank_decision_immutable
  BEFORE UPDATE OR DELETE ON app.staff_payout_bank_decision
  FOR EACH ROW EXECUTE FUNCTION app.fn_staff_payout_bank_immutable();

CREATE INDEX ix_staff_payout_bank_effective
  ON app.staff_payout_bank_revision(tenant_id,institution_id,staff_profile_id,effective_from DESC,revision_no DESC);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['staff_payout_bank_revision','staff_payout_bank_decision'] LOOP
    EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
    EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
    EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
    EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
    EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON app.%I TO edu_app',t);
  END LOOP;
END $$;

COMMIT;
),
  ifsc_code text NOT NULL CHECK (ifsc_code ~ '^[A-Z]{4}0[A-Z0-9]{6}$'),
  effective_from date NOT NULL,
  approval_request_id uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid NOT NULL,
  PRIMARY KEY (tenant_id,staff_payout_bank_revision_id),
  UNIQUE (tenant_id,institution_id,staff_profile_id,revision_no),
  UNIQUE (tenant_id,approval_request_id),
  UNIQUE (tenant_id,institution_id,staff_payout_bank_revision_id),
  FOREIGN KEY (tenant_id) REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,staff_profile_id) REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,approval_request_id)
    REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT DEFERRABLE INITIALLY DEFERRED
);

CREATE TABLE app.staff_payout_bank_decision (
  tenant_id uuid NOT NULL,
  staff_payout_bank_decision_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  staff_payout_bank_revision_id uuid NOT NULL,
  approval_request_id uuid NOT NULL,
  decision text NOT NULL CHECK (decision IN ('APPROVED','REJECTED')),
  decision_note text NOT NULL,
  decided_at timestamptz NOT NULL DEFAULT now(),
  decided_by uuid NOT NULL,
  PRIMARY KEY (tenant_id,staff_payout_bank_decision_id),
  UNIQUE (tenant_id,staff_payout_bank_revision_id),
  FOREIGN KEY (tenant_id,institution_id,staff_payout_bank_revision_id)
    REFERENCES app.staff_payout_bank_revision(tenant_id,institution_id,staff_payout_bank_revision_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id)
    REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,approval_request_id)
    REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT,
  CHECK (length(btrim(decision_note)) > 0)
);

CREATE OR REPLACE FUNCTION app.fn_staff_payout_bank_decision_guard()
RETURNS trigger LANGUAGE plpgsql AS $
DECLARE
  v_created_by uuid;
  v_requester uuid;
  v_institution uuid;
  v_approval_institution uuid;
  v_subject uuid;
  v_subject_type text;
  v_process text;
BEGIN
  SELECT b.created_by,b.institution_id,ar.requested_by_user_id,ar.institution_id,
         ar.subject_id,ar.subject_type,ar.process_code
    INTO v_created_by,v_institution,v_requester,v_approval_institution,
         v_subject,v_subject_type,v_process
    FROM app.staff_payout_bank_revision b
    JOIN app.approval_request ar ON ar.tenant_id=b.tenant_id
     AND ar.approval_request_id=b.approval_request_id
   WHERE b.tenant_id=NEW.tenant_id
     AND b.staff_payout_bank_revision_id=NEW.staff_payout_bank_revision_id
     AND b.approval_request_id=NEW.approval_request_id;
  IF NOT FOUND OR v_subject<>NEW.staff_payout_bank_revision_id
     OR v_subject_type<>'STAFF_BANK_ACCOUNT_CHANGE' OR v_process<>'STAFF_BANK_CHANGE'
     OR v_institution<>NEW.institution_id OR v_approval_institution<>NEW.institution_id THEN
    RAISE EXCEPTION 'STAFF_PAYOUT_BANK_APPROVAL_SCOPE: Decision must match the exact bank change request and institution.'
      USING ERRCODE='23514';
  END IF;
  IF NEW.decided_by=v_created_by OR NEW.decided_by=v_requester THEN
    RAISE EXCEPTION 'STAFF_PAYOUT_BANK_SELF_APPROVAL: The requester cannot approve their own payout account change.'
      USING ERRCODE='23514';
  END IF;
  RETURN NEW;
END $;
CREATE TRIGGER trg_staff_payout_bank_decision_guard
  BEFORE INSERT ON app.staff_payout_bank_decision
  FOR EACH ROW EXECUTE FUNCTION app.fn_staff_payout_bank_decision_guard();

CREATE OR REPLACE FUNCTION app.fn_staff_payout_bank_immutable()
RETURNS trigger LANGUAGE plpgsql AS $
BEGIN
  RAISE EXCEPTION 'STAFF_PAYOUT_BANK_IMMUTABLE: Payout account revisions and decisions are append-only.'
    USING ERRCODE='23514';
END $$;
CREATE TRIGGER trg_staff_payout_bank_revision_immutable
  BEFORE UPDATE OR DELETE ON app.staff_payout_bank_revision
  FOR EACH ROW EXECUTE FUNCTION app.fn_staff_payout_bank_immutable();
CREATE TRIGGER trg_staff_payout_bank_decision_immutable
  BEFORE UPDATE OR DELETE ON app.staff_payout_bank_decision
  FOR EACH ROW EXECUTE FUNCTION app.fn_staff_payout_bank_immutable();

CREATE INDEX ix_staff_payout_bank_effective
  ON app.staff_payout_bank_revision(tenant_id,institution_id,staff_profile_id,effective_from DESC,revision_no DESC);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['staff_payout_bank_revision','staff_payout_bank_decision'] LOOP
    EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
    EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
    EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
    EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
    EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON app.%I TO edu_app',t);
  END LOOP;
END $$;

COMMIT;
