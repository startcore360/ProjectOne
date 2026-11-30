BEGIN;

CREATE TABLE app.salary_component (
  tenant_id uuid NOT NULL,
  salary_component_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  component_code text NOT NULL,
  component_name text NOT NULL,
  component_kind text NOT NULL CHECK (component_kind IN ('EARNING','DEDUCTION')),
  calculation_basis text NOT NULL CHECK (calculation_basis IN ('FIXED','PERCENTAGE_OF_BASIC')),
  default_amount numeric(14,2),
  default_percentage numeric(7,4),
  is_statutory boolean NOT NULL DEFAULT false,
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid NOT NULL,
  PRIMARY KEY (tenant_id,salary_component_id),
  UNIQUE (tenant_id,institution_id,component_code),
  UNIQUE (tenant_id,institution_id,salary_component_id),
  FOREIGN KEY (tenant_id) REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  CHECK ((calculation_basis='FIXED' AND default_percentage IS NULL AND (default_amount IS NULL OR default_amount>=0))
      OR (calculation_basis='PERCENTAGE_OF_BASIC' AND default_amount IS NULL AND (default_percentage IS NULL OR default_percentage>=0)))
);

CREATE TABLE app.salary_template (
  tenant_id uuid NOT NULL,
  salary_template_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  staff_category text NOT NULL CHECK (staff_category IN ('TEACHING','NON_TEACHING','CONTRACT')),
  template_name text NOT NULL,
  basic_amount numeric(14,2) NOT NULL CHECK (basic_amount>=0),
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid NOT NULL,
  PRIMARY KEY (tenant_id,salary_template_id),
  UNIQUE (tenant_id,institution_id,staff_category,template_name),
  UNIQUE (tenant_id,institution_id,salary_template_id),
  FOREIGN KEY (tenant_id) REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT
);

CREATE TABLE app.salary_template_component (
  tenant_id uuid NOT NULL,
  salary_template_component_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  salary_template_id uuid NOT NULL,
  salary_component_id uuid NOT NULL,
  amount numeric(14,2),
  percentage numeric(7,4),
  PRIMARY KEY (tenant_id,salary_template_component_id),
  UNIQUE (tenant_id,salary_template_id,salary_component_id),
  FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id,salary_template_id) REFERENCES app.salary_template(tenant_id,institution_id,salary_template_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id,salary_component_id) REFERENCES app.salary_component(tenant_id,institution_id,salary_component_id) ON DELETE RESTRICT,
  CHECK ((amount IS NOT NULL AND amount>=0 AND percentage IS NULL) OR (amount IS NULL AND percentage IS NOT NULL AND percentage>=0))
);

-- Each revision is a new row. Approval metadata is linked to the existing approval engine.
CREATE TABLE app.staff_salary_assignment (
  tenant_id uuid NOT NULL,
  staff_salary_assignment_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  staff_profile_id uuid NOT NULL,
  revision_no integer NOT NULL CHECK (revision_no>0),
  effective_from date NOT NULL,
  effective_to date,
  basic_amount numeric(14,2) NOT NULL CHECK (basic_amount>=0),
  salary_template_id uuid,
  approval_request_id uuid NOT NULL,
  change_reason text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid NOT NULL,
  PRIMARY KEY (tenant_id,staff_salary_assignment_id),
  UNIQUE (tenant_id,institution_id,staff_profile_id,revision_no),
  UNIQUE (tenant_id,approval_request_id),
  UNIQUE (tenant_id,institution_id,staff_salary_assignment_id),
  CHECK (effective_to IS NULL OR effective_to>=effective_from),
  FOREIGN KEY (tenant_id) REFERENCES app.tenant_local(tenant_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,staff_profile_id) REFERENCES app.staff_profile(tenant_id,staff_profile_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,approval_request_id) REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT DEFERRABLE INITIALLY DEFERRED,
  FOREIGN KEY (tenant_id,institution_id,salary_template_id) REFERENCES app.salary_template(tenant_id,institution_id,salary_template_id) ON DELETE RESTRICT
);

CREATE TABLE app.staff_salary_assignment_component (
  tenant_id uuid NOT NULL,
  assignment_component_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  staff_salary_assignment_id uuid NOT NULL,
  salary_component_id uuid NOT NULL,
  amount numeric(14,2),
  percentage numeric(7,4),
  PRIMARY KEY (tenant_id,assignment_component_id),
  UNIQUE (tenant_id,staff_salary_assignment_id,salary_component_id),
  FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id,staff_salary_assignment_id) REFERENCES app.staff_salary_assignment(tenant_id,institution_id,staff_salary_assignment_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id,salary_component_id) REFERENCES app.salary_component(tenant_id,institution_id,salary_component_id) ON DELETE RESTRICT,
  CHECK ((amount IS NOT NULL AND amount>=0 AND percentage IS NULL) OR (amount IS NULL AND percentage IS NOT NULL AND percentage>=0))
);

CREATE TABLE app.staff_salary_assignment_decision (
  tenant_id uuid NOT NULL,
  salary_assignment_decision_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  staff_salary_assignment_id uuid NOT NULL,
  approval_request_id uuid NOT NULL,
  decision text NOT NULL CHECK (decision IN ('APPROVED','REJECTED')),
  decision_note text,
  decided_at timestamptz NOT NULL DEFAULT now(),
  decided_by uuid NOT NULL,
  PRIMARY KEY (tenant_id,salary_assignment_decision_id),
  UNIQUE (tenant_id,staff_salary_assignment_id),
  FOREIGN KEY (tenant_id,institution_id,staff_salary_assignment_id)
    REFERENCES app.staff_salary_assignment(tenant_id,institution_id,staff_salary_assignment_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,institution_id)
    REFERENCES app.institution(tenant_id,institution_id) ON DELETE RESTRICT,
  FOREIGN KEY (tenant_id,approval_request_id)
    REFERENCES app.approval_request(tenant_id,approval_request_id) ON DELETE RESTRICT
);

CREATE OR REPLACE FUNCTION app.fn_salary_decision_immutable()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'SALARY_DECISION_IMMUTABLE: Approval decisions are append-only.' USING ERRCODE='23514';
END $$;
CREATE TRIGGER trg_salary_assignment_decision_immutable
  BEFORE UPDATE OR DELETE ON app.staff_salary_assignment_decision
  FOR EACH ROW EXECUTE FUNCTION app.fn_salary_decision_immutable();

CREATE INDEX ix_salary_assignment_effective ON app.staff_salary_assignment
  (tenant_id,institution_id,staff_profile_id,effective_from DESC);

CREATE OR REPLACE FUNCTION app.fn_salary_assignment_immutable()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'SALARY_REVISION_IMMUTABLE: Salary revisions cannot be changed or removed; create a new approved revision.'
    USING ERRCODE='23514';
END $$;
CREATE TRIGGER trg_salary_assignment_immutable
  BEFORE UPDATE OR DELETE ON app.staff_salary_assignment
  FOR EACH ROW EXECUTE FUNCTION app.fn_salary_assignment_immutable();
CREATE TRIGGER trg_salary_assignment_component_immutable
  BEFORE UPDATE OR DELETE ON app.staff_salary_assignment_component
  FOR EACH ROW EXECUTE FUNCTION app.fn_salary_assignment_immutable();

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['salary_component','salary_template','salary_template_component','staff_salary_assignment','staff_salary_assignment_component','staff_salary_assignment_decision'] LOOP
    EXECUTE format('ALTER TABLE app.%I ENABLE ROW LEVEL SECURITY',t);
    EXECUTE format('ALTER TABLE app.%I FORCE ROW LEVEL SECURITY',t);
    EXECUTE format('CREATE POLICY p_tenant ON app.%I USING (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid) WITH CHECK (tenant_id=NULLIF(current_setting(''app.tenant_id'',true),'''')::uuid)',t);
    EXECUTE format('CREATE POLICY p_institution ON app.%I AS RESTRICTIVE USING (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting(''app.institution_scope'',true)=''ALL'' OR institution_id=ANY(string_to_array(NULLIF(current_setting(''app.institution_ids'',true),''''),'','')::uuid[]))',t);
    EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON app.%I TO edu_app',t);
  END LOOP;
END $$;

COMMIT;
