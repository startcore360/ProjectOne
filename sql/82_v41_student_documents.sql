-- EDU 360 V4.1 / C3 institution checklist and per-student document tracking.
-- Copies the ENABLE/FORCE RLS, tenant/institution GUC policies, and audit-column conventions
-- from sql/71_v41_id_cards_and_certificates.sql (including its department_equipment_clearance
-- table), consistent with the base policy definitions in sql/03_bindings.sql.
BEGIN;

-- Add the new purpose to the existing allow-list without dropping values installed by
-- migrations 63, 66, 72 or 76 (for example medical exemptions, grievance evidence and selfies).
DO $purpose$
DECLARE v_def text;
BEGIN
  SELECT pg_get_constraintdef(oid) INTO v_def
    FROM pg_constraint
   WHERE conrelid = 'app.file_object'::regclass AND conname = 'ck_file_object_purpose';
  IF v_def IS NULL OR position('ARRAY[' IN v_def) = 0 THEN
    RAISE EXCEPTION 'CK_FILE_OBJECT_PURPOSE_UNEXPECTED: %', coalesce(v_def, '<missing>');
  END IF;
  IF position('''STUDENT_DOCUMENT''' IN v_def) = 0 THEN
    ALTER TABLE app.file_object DROP CONSTRAINT ck_file_object_purpose;
    EXECUTE 'ALTER TABLE app.file_object ADD CONSTRAINT ck_file_object_purpose '
      || replace(v_def, 'ARRAY[', 'ARRAY[''STUDENT_DOCUMENT''::text, ');
  END IF;
END $purpose$;

CREATE TABLE app.student_document_type (
  tenant_id uuid NOT NULL,
  student_document_type_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  document_code text NOT NULL,
  document_name text NOT NULL,
  is_required boolean NOT NULL DEFAULT false,
  is_active boolean NOT NULL DEFAULT true,
  display_order integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  updated_by uuid NOT NULL,
  row_version integer NOT NULL DEFAULT 1,
  CONSTRAINT pk_student_document_type PRIMARY KEY (tenant_id, student_document_type_id),
  CONSTRAINT uq_student_document_type_code UNIQUE (tenant_id, institution_id, document_code),
  CONSTRAINT uq_student_document_type_scope UNIQUE (tenant_id, institution_id, student_document_type_id),
  CONSTRAINT fk_student_document_type_tenant FOREIGN KEY (tenant_id)
    REFERENCES app.tenant_local (tenant_id) ON DELETE RESTRICT,
  CONSTRAINT fk_student_document_type_institution FOREIGN KEY (tenant_id, institution_id)
    REFERENCES app.institution (tenant_id, institution_id) ON DELETE RESTRICT,
  CONSTRAINT ck_student_document_type_code CHECK (document_code ~ '^[A-Z][A-Z0-9_]{1,59}$'),
  CONSTRAINT ck_student_document_type_name CHECK (char_length(document_name) BETWEEN 1 AND 120),
  CONSTRAINT ck_student_document_type_order CHECK (display_order >= 0),
  CONSTRAINT ck_student_document_type_row_version CHECK (row_version >= 1),
  CONSTRAINT ck_student_document_type_updated CHECK (updated_at >= created_at)
);

CREATE TABLE app.student_document (
  tenant_id uuid NOT NULL,
  student_document_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  student_profile_id uuid NOT NULL,
  student_document_type_id uuid NOT NULL,
  file_id uuid,
  status text NOT NULL DEFAULT 'PENDING',
  rejection_reason text,
  scan_status text NOT NULL DEFAULT 'PENDING',
  seen_in_person boolean NOT NULL DEFAULT false,
  seen_by_name text,
  seen_at timestamptz,
  verified_by uuid,
  verified_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  updated_by uuid NOT NULL,
  row_version integer NOT NULL DEFAULT 1,
  CONSTRAINT pk_student_document PRIMARY KEY (tenant_id, student_document_id),
  CONSTRAINT fk_student_document_tenant FOREIGN KEY (tenant_id)
    REFERENCES app.tenant_local (tenant_id) ON DELETE RESTRICT,
  CONSTRAINT fk_student_document_institution FOREIGN KEY (tenant_id, institution_id)
    REFERENCES app.institution (tenant_id, institution_id) ON DELETE RESTRICT,
  CONSTRAINT fk_student_document_student FOREIGN KEY (tenant_id, institution_id, student_profile_id)
    REFERENCES app.student_profile (tenant_id, institution_id, student_profile_id),
  CONSTRAINT fk_student_document_type FOREIGN KEY (tenant_id, institution_id, student_document_type_id)
    REFERENCES app.student_document_type (tenant_id, institution_id, student_document_type_id),
  CONSTRAINT fk_student_document_file FOREIGN KEY (tenant_id, file_id)
    REFERENCES app.file_object (tenant_id, file_id),
  CONSTRAINT uq_student_document_student_type UNIQUE (tenant_id, institution_id, student_profile_id, student_document_type_id),
  CONSTRAINT ck_student_document_status CHECK (status IN ('PENDING','SUBMITTED','VERIFIED','REJECTED')),
  CONSTRAINT ck_student_document_scan_status CHECK (scan_status IN ('PENDING','CLEAN','INFECTED','SCAN_FAILED','NOT_APPLICABLE')),
  CONSTRAINT ck_student_document_rejection CHECK (
    (status <> 'REJECTED') OR (rejection_reason IS NOT NULL AND char_length(rejection_reason) BETWEEN 1 AND 500)
  ),
  CONSTRAINT ck_student_document_seen_in_person CHECK (
    (NOT seen_in_person AND seen_by_name IS NULL AND seen_at IS NULL)
    OR (seen_in_person AND seen_by_name IS NOT NULL AND char_length(seen_by_name) BETWEEN 1 AND 150 AND seen_at IS NOT NULL)
  ),
  CONSTRAINT ck_student_document_verified_gate CHECK (
    status <> 'VERIFIED' OR ((seen_in_person AND file_id IS NULL) OR (file_id IS NOT NULL AND scan_status = 'CLEAN'))
  ),
  CONSTRAINT ck_student_document_row_version CHECK (row_version >= 1),
  CONSTRAINT ck_student_document_updated CHECK (updated_at >= created_at)
);

CREATE INDEX ix_student_document_type_institution
  ON app.student_document_type (tenant_id, institution_id, is_active, display_order);
CREATE INDEX ix_student_document_student_status
  ON app.student_document (tenant_id, institution_id, student_profile_id, status);
CREATE INDEX ix_student_document_pending
  ON app.student_document (tenant_id, institution_id, status) WHERE status IN ('PENDING','SUBMITTED','REJECTED');

DROP TRIGGER IF EXISTS trg_touch ON app.student_document_type;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.student_document_type
  FOR EACH ROW EXECUTE FUNCTION app.fn_touch();
DROP TRIGGER IF EXISTS trg_touch ON app.student_document;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.student_document
  FOR EACH ROW EXECUTE FUNCTION app.fn_touch();

ALTER TABLE app.student_document_type ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.student_document_type FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.student_document_type;
CREATE POLICY p_tenant ON app.student_document_type
  USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
  WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
DROP POLICY IF EXISTS p_institution ON app.student_document_type;
CREATE POLICY p_institution ON app.student_document_type AS RESTRICTIVE
  USING (current_setting('app.institution_scope', true) = 'ALL'
    OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
  WITH CHECK (current_setting('app.institution_scope', true) = 'ALL'
    OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));
GRANT SELECT, INSERT, UPDATE, DELETE ON app.student_document_type TO edu_app;
GRANT SELECT ON app.student_document_type TO edu_report;

ALTER TABLE app.student_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.student_document FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.student_document;
CREATE POLICY p_tenant ON app.student_document
  USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
  WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
DROP POLICY IF EXISTS p_institution ON app.student_document;
CREATE POLICY p_institution ON app.student_document AS RESTRICTIVE
  USING (current_setting('app.institution_scope', true) = 'ALL'
    OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
  WITH CHECK (current_setting('app.institution_scope', true) = 'ALL'
    OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));
GRANT SELECT, INSERT, UPDATE, DELETE ON app.student_document TO edu_app;
GRANT SELECT ON app.student_document TO edu_report;

COMMIT;
