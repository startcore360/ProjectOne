-- C15 migration 105: admission enquiries and configurable application document checklist.
BEGIN;
CREATE TABLE app.admission_enquiry (
 tenant_id uuid NOT NULL, enquiry_id uuid NOT NULL, institution_id uuid NOT NULL,
 cycle_id uuid, contact_name text NOT NULL, email text, phone text NOT NULL,
 interested_program text, enquiry_notes text, status text NOT NULL DEFAULT 'NEW',
 created_at timestamptz NOT NULL DEFAULT now(), created_by uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL,
 CONSTRAINT pk_admission_enquiry PRIMARY KEY (tenant_id,enquiry_id),
 CONSTRAINT fk_admission_enquiry_institution FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id),
 CONSTRAINT fk_admission_enquiry_cycle FOREIGN KEY (tenant_id,cycle_id) REFERENCES app.admission_cycle(tenant_id,id),
 CONSTRAINT ck_admission_enquiry_name CHECK (char_length(btrim(contact_name)) BETWEEN 1 AND 150),
 CONSTRAINT ck_admission_enquiry_phone CHECK (char_length(btrim(phone)) BETWEEN 5 AND 30),
 CONSTRAINT ck_admission_enquiry_email CHECK (email IS NULL OR char_length(email)<=254),
 CONSTRAINT ck_admission_enquiry_status CHECK (status IN ('NEW','CONTACTED','APPLICATION_STARTED','CLOSED')),
 CONSTRAINT ck_admission_enquiry_notes CHECK (enquiry_notes IS NULL OR char_length(enquiry_notes)<=1000)
);
ALTER TABLE app.admission_application
 ADD COLUMN IF NOT EXISTS enquiry_id uuid;
ALTER TABLE app.admission_application
 ADD CONSTRAINT fk_admission_application_enquiry
 FOREIGN KEY (tenant_id,enquiry_id) REFERENCES app.admission_enquiry(tenant_id,enquiry_id);
CREATE TABLE app.admission_document_checklist (
 tenant_id uuid NOT NULL, checklist_item_id uuid NOT NULL, institution_id uuid NOT NULL,
 cycle_id uuid NOT NULL, document_type text NOT NULL, display_name text NOT NULL,
 is_required boolean NOT NULL DEFAULT true, is_active boolean NOT NULL DEFAULT true,
 display_order smallint NOT NULL DEFAULT 0, created_at timestamptz NOT NULL DEFAULT now(),
 created_by uuid NOT NULL, updated_at timestamptz NOT NULL DEFAULT now(), updated_by uuid NOT NULL,
 row_version integer NOT NULL DEFAULT 1,
 CONSTRAINT pk_admission_document_checklist PRIMARY KEY (tenant_id,checklist_item_id),
 CONSTRAINT uq_admission_document_checklist_type UNIQUE (tenant_id,cycle_id,document_type),
 CONSTRAINT fk_admission_checklist_cycle FOREIGN KEY (tenant_id,cycle_id) REFERENCES app.admission_cycle(tenant_id,id),
 CONSTRAINT fk_admission_checklist_institution FOREIGN KEY (tenant_id,institution_id) REFERENCES app.institution(tenant_id,institution_id),
 CONSTRAINT ck_admission_checklist_type CHECK (document_type IN ('PHOTO','IDENTITY','QUALIFICATION','SUPPORTING_DOCUMENT')),
 CONSTRAINT ck_admission_checklist_name CHECK (char_length(btrim(display_name)) BETWEEN 1 AND 100),
 CONSTRAINT ck_admission_checklist_order CHECK (display_order BETWEEN 0 AND 100),
 CONSTRAINT ck_admission_checklist_version CHECK (row_version>=1)
);
INSERT INTO app.admission_document_checklist
 (tenant_id,checklist_item_id,institution_id,cycle_id,document_type,display_name,is_required,is_active,display_order,created_by,updated_by)
SELECT c.tenant_id,gen_random_uuid(),c.institution_id,c.id,d.document_type,d.display_name,true,true,d.display_order,c.created_by,c.updated_by
  FROM app.admission_cycle c
 CROSS JOIN (VALUES ('PHOTO','Applicant photo',1),('IDENTITY','Identity proof',2),('QUALIFICATION','Previous qualification proof',3)) d(document_type,display_name,display_order)
 WHERE NOT EXISTS (SELECT 1 FROM app.admission_application a WHERE a.tenant_id=c.tenant_id AND a.cycle_id=c.id);
ALTER TABLE app.admission_document_checklist ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.admission_document_checklist FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.admission_document_checklist
 USING (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.admission_document_checklist AS RESTRICTIVE
 USING (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT,UPDATE,DELETE ON app.admission_document_checklist TO edu_app;
GRANT SELECT ON app.admission_document_checklist TO edu_report;
CREATE INDEX ix_admission_enquiry_queue ON app.admission_enquiry(tenant_id,institution_id,status,created_at DESC);
ALTER TABLE app.admission_enquiry ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.admission_enquiry FORCE ROW LEVEL SECURITY;
CREATE POLICY p_tenant ON app.admission_enquiry
 USING (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK (tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.admission_enquiry AS RESTRICTIVE
 USING (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK (current_setting('app.institution_scope',true)='ALL' OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT,UPDATE,DELETE ON app.admission_enquiry TO edu_app;
GRANT SELECT ON app.admission_enquiry TO edu_report;
ALTER TABLE app.certificate_request
 ADD COLUMN IF NOT EXISTS withdrawal_applied_by_user_id uuid,
 ADD COLUMN IF NOT EXISTS withdrawal_applied_at timestamptz;
ALTER TABLE app.certificate_request
 ADD CONSTRAINT ck_certificate_request_withdrawal_applied
 CHECK ((withdrawal_applied_by_user_id IS NULL) = (withdrawal_applied_at IS NULL));
ALTER TABLE app.certificate_request DROP CONSTRAINT IF EXISTS ck_certificate_request_requester_kind;
ALTER TABLE app.certificate_request ADD CONSTRAINT ck_certificate_request_requester_kind
 CHECK (requester_kind IN ('STUDENT_SELF','SCHOOL_PARENT','INSTITUTION_ADMIN'));
COMMIT;
