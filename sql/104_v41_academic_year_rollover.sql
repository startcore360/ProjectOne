-- C15 migration 104: idempotent academic-year rollover journal and due carry-forward markers.
BEGIN;
CREATE TABLE app.academic_year_rollover (
 tenant_id uuid NOT NULL, rollover_id uuid NOT NULL, institution_id uuid NOT NULL,
 from_session_id uuid NOT NULL, to_session_id uuid NOT NULL,
 status text NOT NULL DEFAULT 'PREVIEWED', copied_counts jsonb NOT NULL DEFAULT '{}'::jsonb,
 skipped_counts jsonb NOT NULL DEFAULT '{}'::jsonb, created_at timestamptz NOT NULL DEFAULT now(),
 created_by uuid NOT NULL, updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL,
 CONSTRAINT pk_academic_year_rollover PRIMARY KEY (tenant_id,rollover_id),
 CONSTRAINT uq_academic_year_rollover_target UNIQUE (tenant_id,institution_id,to_session_id),
 CONSTRAINT fk_rollover_institution FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id),
 CONSTRAINT fk_rollover_from_session FOREIGN KEY (tenant_id,from_session_id) REFERENCES app.academic_session(tenant_id,academic_session_id),
 CONSTRAINT fk_rollover_to_session FOREIGN KEY (tenant_id,to_session_id) REFERENCES app.academic_session(tenant_id,academic_session_id),
 CONSTRAINT ck_rollover_status CHECK (status IN ('PREVIEWED','OPENED','PARTIAL')),
 CONSTRAINT ck_rollover_counts CHECK (jsonb_typeof(copied_counts)='object' AND jsonb_typeof(skipped_counts)='object')
);
CREATE TABLE app.academic_year_rollover_item (
 tenant_id uuid NOT NULL, rollover_item_id uuid NOT NULL, rollover_id uuid NOT NULL,
 institution_id uuid NOT NULL, item_type text NOT NULL, source_id uuid, target_id uuid,
 outcome text NOT NULL, message text, created_at timestamptz NOT NULL DEFAULT now(),
 CONSTRAINT pk_academic_year_rollover_item PRIMARY KEY (tenant_id,rollover_item_id),
 CONSTRAINT uq_rollover_item_source UNIQUE (tenant_id,rollover_id,item_type,source_id),
 CONSTRAINT fk_rollover_item_run FOREIGN KEY (tenant_id,rollover_id) REFERENCES app.academic_year_rollover(tenant_id,rollover_id) ON DELETE CASCADE,
 CONSTRAINT ck_rollover_item_type CHECK (item_type IN ('SECTION','COURSE_OFFERING','SUBJECT_ALLOCATION','CLASS_GROUP','PERIOD_STRUCTURE','PERIOD_SLOT','FEE_STRUCTURE','FEE_LINE','FEE_INSTALLMENT','TIMETABLE_SLOT','DUES_CARRY')),
 CONSTRAINT ck_rollover_item_outcome CHECK (outcome IN ('COPIED','SKIPPED')),
 CONSTRAINT ck_rollover_item_message CHECK (message IS NULL OR char_length(message)<=500)
);
-- The fee account is intentionally one account per student across academic years. This marker
-- makes unpaid source installments visible in the new-year rollover report without duplicating
-- receivables or moving the canonical ledger balance into a second account.
CREATE TABLE app.academic_year_dues_carry (
 tenant_id uuid NOT NULL, dues_carry_id uuid NOT NULL, institution_id uuid NOT NULL,
 rollover_id uuid NOT NULL, source_installment_id uuid NOT NULL, target_session_id uuid NOT NULL,
 student_fee_account_id uuid NOT NULL, carried_at timestamptz NOT NULL DEFAULT now(),
 CONSTRAINT pk_academic_year_dues_carry PRIMARY KEY (tenant_id,dues_carry_id),
 CONSTRAINT uq_academic_year_dues_carry_source UNIQUE (tenant_id,source_installment_id,target_session_id),
 CONSTRAINT fk_dues_carry_rollover FOREIGN KEY (tenant_id,rollover_id) REFERENCES app.academic_year_rollover(tenant_id,rollover_id),
 CONSTRAINT fk_dues_carry_session FOREIGN KEY (tenant_id,target_session_id) REFERENCES app.academic_session(tenant_id,academic_session_id),
 CONSTRAINT fk_dues_carry_installment FOREIGN KEY (tenant_id,source_installment_id) REFERENCES app.student_installment(tenant_id,student_installment_id),
 CONSTRAINT fk_dues_carry_account FOREIGN KEY (tenant_id,student_fee_account_id) REFERENCES app.student_fee_account(tenant_id,student_fee_account_id)
);
CREATE INDEX ix_academic_year_rollover_items ON app.academic_year_rollover_item(tenant_id,rollover_id,item_type,outcome);
CREATE INDEX ix_academic_year_dues_carry_target ON app.academic_year_dues_carry(tenant_id,target_session_id);

DO $$
DECLARE t text;
BEGIN
 FOREACH t IN ARRAY ARRAY['academic_year_rollover','academic_year_rollover_item','academic_year_dues_carry'] LOOP
  EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
  EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id = NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id = NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
  EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (current_setting(''app.institution_scope'',true) = ''ALL'' OR institution_id = ANY (string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (current_setting(''app.institution_scope'',true) = ''ALL'' OR institution_id = ANY (string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
 END LOOP;
END $$;
GRANT SELECT,INSERT,UPDATE,DELETE ON app.academic_year_rollover,app.academic_year_rollover_item,app.academic_year_dues_carry TO edu_app;
GRANT SELECT ON app.academic_year_rollover,app.academic_year_rollover_item,app.academic_year_dues_carry TO edu_report;
COMMIT;
