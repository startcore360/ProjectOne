-- C16 / 107. Certificate three-source No-Dues and case lifecycle metadata.
-- Existing grievance confidentiality predicates, policies, append-only guards and action grants stay intact.
BEGIN;

-- C8 fee-ledger integration seam: only an existing C8 installment is linked; this migration
-- never inserts, updates or deletes app.ledger_entry (the canonical append-only fee ledger).
CREATE UNIQUE INDEX IF NOT EXISTS uq_transport_allocation_scope_c16 ON app.transport_allocation(tenant_id,institution_id,id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_student_installment_scope_c16 ON app.student_installment(tenant_id,institution_id,student_installment_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_certificate_request_scope_c16 ON app.certificate_request(tenant_id,institution_id,certificate_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_disciplinary_incident_scope_c16 ON app.disciplinary_incident(tenant_id,institution_id,disciplinary_incident_id);

CREATE TABLE IF NOT EXISTS app.transport_fee_link (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, institution_id uuid NOT NULL,
 transport_allocation_id uuid NOT NULL, student_profile_id uuid NOT NULL,
 student_installment_id uuid NOT NULL, linked_at timestamptz NOT NULL DEFAULT now(),
 linked_by_user_id uuid NOT NULL,
 CONSTRAINT uq_transport_fee_link_allocation UNIQUE(tenant_id,transport_allocation_id),
 CONSTRAINT fk_transport_fee_link_installment FOREIGN KEY(tenant_id,institution_id,student_installment_id)
  REFERENCES app.student_installment(tenant_id,institution_id,student_installment_id) ON DELETE RESTRICT,
 CONSTRAINT fk_transport_fee_link_allocation FOREIGN KEY(tenant_id,institution_id,transport_allocation_id)
  REFERENCES app.transport_allocation(tenant_id,institution_id,id) ON DELETE RESTRICT
);
CREATE INDEX IF NOT EXISTS ix_transport_fee_link_student
 ON app.transport_fee_link(tenant_id,institution_id,student_profile_id);
ALTER TABLE app.transport_fee_link ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.transport_fee_link FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.transport_fee_link;
DROP POLICY IF EXISTS p_institution ON app.transport_fee_link;
CREATE POLICY p_tenant ON app.transport_fee_link
 USING(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.transport_fee_link AS RESTRICTIVE
 USING(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT ON app.transport_fee_link TO edu_app;
GRANT SELECT ON app.transport_fee_link TO edu_report;

CREATE OR REPLACE VIEW app.v_student_transport_dues_flag
WITH (security_invoker=true) AS
 SELECT l.tenant_id,l.institution_id,l.student_profile_id,
        count(*) FILTER(WHERE COALESCE(inv.outstanding_amount,0)>0)::bigint AS outstanding_items,
        COALESCE(sum(GREATEST(COALESCE(inv.outstanding_amount,0),0)),0)::numeric(14,2) AS outstanding_amount,
        count(*) FILTER(WHERE inv.invoice_id IS NULL)::bigint AS unlinked_allocations
 FROM app.transport_fee_link l
 LEFT JOIN app.v_fee_invoice inv ON inv.tenant_id=l.tenant_id
  AND inv.student_profile_id=l.student_profile_id
  AND inv.student_installment_id=l.student_installment_id
 GROUP BY l.tenant_id,l.institution_id,l.student_profile_id;
GRANT SELECT ON app.v_student_transport_dues_flag TO edu_app,edu_report;

-- A positive-fee active transport allocation without a C8 installment link is a blocker.
CREATE OR REPLACE VIEW app.v_student_transport_unlinked_dues
WITH (security_invoker=true) AS
 SELECT a.tenant_id,a.institution_id,sp.student_profile_id,
        count(*)::bigint AS unlinked_allocations,
        COALESCE(sum(s.fee_amount),0)::numeric(14,2) AS unlinked_fee_amount
 FROM app.transport_allocation a
 JOIN app.student_profile sp ON sp.tenant_id=a.tenant_id AND sp.user_account_id=a.passenger_user_id
 JOIN app.route_stop s ON s.tenant_id=a.tenant_id AND s.institution_id=a.institution_id
  AND s.id=a.stop_id
 LEFT JOIN app.transport_fee_link l ON l.tenant_id=a.tenant_id
  AND l.transport_allocation_id=a.id
 WHERE a.status='ACTIVE' AND s.fee_amount>0 AND l.id IS NULL
 GROUP BY a.tenant_id,a.institution_id,sp.student_profile_id;
GRANT SELECT ON app.v_student_transport_unlinked_dues TO edu_app,edu_report;

-- Reasoned certificate overrides are retained in the request row and independently audited.
CREATE TABLE IF NOT EXISTS app.certificate_no_dues_override_audit (
 id uuid PRIMARY KEY, tenant_id uuid NOT NULL, institution_id uuid NOT NULL,
 certificate_request_id uuid NOT NULL, student_id uuid NOT NULL,
 overridden_by_user_id uuid NOT NULL, override_reason text NOT NULL,
 dues_snapshot jsonb NOT NULL, overridden_at timestamptz NOT NULL DEFAULT now(),
 CONSTRAINT fk_certificate_no_dues_audit_request FOREIGN KEY(tenant_id,institution_id,certificate_request_id)
  REFERENCES app.certificate_request(tenant_id,institution_id,certificate_request_id) ON DELETE RESTRICT,
 CHECK(char_length(override_reason) BETWEEN 1 AND 1000),
 CHECK(jsonb_typeof(dues_snapshot)='array')
);
ALTER TABLE app.certificate_no_dues_override_audit ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.certificate_no_dues_override_audit FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.certificate_no_dues_override_audit;
DROP POLICY IF EXISTS p_institution ON app.certificate_no_dues_override_audit;
CREATE POLICY p_tenant ON app.certificate_no_dues_override_audit
 USING(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.certificate_no_dues_override_audit AS RESTRICTIVE
 USING(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT ON app.certificate_no_dues_override_audit TO edu_app;
GRANT SELECT ON app.certificate_no_dues_override_audit TO edu_report;

CREATE OR REPLACE FUNCTION app.fn_audit_certificate_no_dues_override()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NEW.no_dues_override_at IS NOT NULL
    AND (OLD.no_dues_override_at IS NULL OR OLD.no_dues_override_at<>NEW.no_dues_override_at) THEN
  INSERT INTO app.certificate_no_dues_override_audit
   (id,tenant_id,institution_id,certificate_request_id,student_id,overridden_by_user_id,
    override_reason,dues_snapshot,overridden_at)
  VALUES(gen_random_uuid(),NEW.tenant_id,NEW.institution_id,NEW.certificate_request_id,
    NEW.student_id,NEW.no_dues_override_by_user_id,NEW.no_dues_override_reason,
    NEW.dues_json,NEW.no_dues_override_at);
 END IF;
 RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_audit_certificate_no_dues_override ON app.certificate_request;
CREATE TRIGGER trg_audit_certificate_no_dues_override
 AFTER UPDATE OF no_dues_override_at ON app.certificate_request
 FOR EACH ROW EXECUTE FUNCTION app.fn_audit_certificate_no_dues_override();

-- Grievance already has a unique case_number and append-only grievance_action timeline.
-- Add institution policy and due/escalation timestamps without touching PO-T05 guards.
CREATE TABLE IF NOT EXISTS app.grievance_escalation_policy (
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,institution_id uuid NOT NULL,
 escalation_after_days integer NOT NULL DEFAULT 7,active boolean NOT NULL DEFAULT true,
 updated_at timestamptz NOT NULL DEFAULT now(),updated_by uuid NOT NULL,
 UNIQUE(tenant_id,institution_id),CHECK(escalation_after_days BETWEEN 1 AND 365)
);
ALTER TABLE app.grievance_case
 ADD COLUMN IF NOT EXISTS escalation_due_at timestamptz,
 ADD COLUMN IF NOT EXISTS escalated_at timestamptz;
ALTER TABLE app.grievance_action DROP CONSTRAINT IF EXISTS grievance_action_action_type_check;
ALTER TABLE app.grievance_action ADD CONSTRAINT grievance_action_action_type_check
 CHECK(action_type IN ('ASSIGNED','INVESTIGATION_STARTED','HEARING_SCHEDULED','NOTICE_ISSUED',
  'MINUTES_RECORDED','PENALTY_ISSUED','RESOLVED','DISMISSED','ESCALATED'));
CREATE INDEX IF NOT EXISTS ix_grievance_escalation_due
 ON app.grievance_case(tenant_id,institution_id,escalation_due_at)
 WHERE escalated_at IS NULL AND status NOT IN ('RESOLVED','DISMISSED');
ALTER TABLE app.grievance_escalation_policy ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.grievance_escalation_policy FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.grievance_escalation_policy;
DROP POLICY IF EXISTS p_institution ON app.grievance_escalation_policy;
CREATE POLICY p_tenant ON app.grievance_escalation_policy
 USING(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.grievance_escalation_policy AS RESTRICTIVE
 USING(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT,UPDATE ON app.grievance_escalation_policy TO edu_app;
GRANT SELECT ON app.grievance_escalation_policy TO edu_report;

CREATE OR REPLACE FUNCTION app.fn_grievance_escalation_deadline()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $c16$
DECLARE due_days integer;
BEGIN
 SELECT escalation_after_days INTO due_days FROM app.grievance_escalation_policy
  WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id AND active=true;
 due_days:=COALESCE(due_days,7);
 IF NEW.escalation_due_at IS NULL THEN
  NEW.escalation_due_at:=NEW.submitted_at+make_interval(days=>due_days);
 END IF;
 RETURN NEW;
END $c16$;
DROP TRIGGER IF EXISTS trg_grievance_escalation_deadline ON app.grievance_case;
CREATE TRIGGER trg_grievance_escalation_deadline
 BEFORE INSERT ON app.grievance_case
 FOR EACH ROW EXECUTE FUNCTION app.fn_grievance_escalation_deadline();
UPDATE app.grievance_case gc
   SET escalation_due_at=gc.submitted_at+make_interval(days=>COALESCE((
       SELECT p.escalation_after_days FROM app.grievance_escalation_policy p
        WHERE p.tenant_id=gc.tenant_id AND p.institution_id=gc.institution_id AND p.active=true
   ),7))
 WHERE gc.escalation_due_at IS NULL AND gc.status NOT IN ('RESOLVED','DISMISSED');

CREATE OR REPLACE VIEW app.v_grievance_escalation_due
WITH (security_invoker=true) AS
 SELECT grievance_case_id,institution_id,case_number,status,submitted_at,escalation_due_at
 FROM app.grievance_case
 WHERE escalation_due_at<=now() AND escalated_at IS NULL
  AND status NOT IN ('RESOLVED','DISMISSED');
GRANT SELECT ON app.v_grievance_escalation_due TO edu_app,edu_report;

CREATE OR REPLACE FUNCTION app.fn_guard_certificate_self_approval()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $c16$
BEGIN
 IF NEW.status='APPROVED' AND OLD.status IN ('REQUESTED','NO_DUES_PENDING')
    AND NEW.updated_by=OLD.created_by THEN
  RAISE EXCEPTION 'CERTIFICATE_SELF_APPROVAL_FORBIDDEN';
 END IF;
 RETURN NEW;
END
$c16$;
DROP TRIGGER IF EXISTS trg_guard_certificate_self_approval ON app.certificate_request;
CREATE TRIGGER trg_guard_certificate_self_approval
 BEFORE UPDATE OF status ON app.certificate_request
 FOR EACH ROW EXECUTE FUNCTION app.fn_guard_certificate_self_approval();

ALTER TABLE app.grievance_action DROP CONSTRAINT IF EXISTS grievance_action_action_type_check;
ALTER TABLE app.grievance_action DROP CONSTRAINT IF EXISTS ck_grievance_action_type_c16;
ALTER TABLE app.grievance_action ADD CONSTRAINT ck_grievance_action_type_c16
 CHECK(action_type IN ('ASSIGNED','INVESTIGATION_STARTED','HEARING_SCHEDULED','NOTICE_ISSUED',
   'MINUTES_RECORDED','PENALTY_ISSUED','RESOLVED','DISMISSED','ESCALATED'));

CREATE OR REPLACE FUNCTION app.fn_public_id_card_verify(p_hash char(64))
RETURNS TABLE(is_valid boolean,verification_status text,cardholder_name text,institution_name text,
              card_number text,issue_date date,expiry_date date)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path=app,pg_temp AS $c16$
 SELECT (i.status='ACTIVE' AND (i.expiry_date IS NULL OR i.expiry_date>=current_date)) AS is_valid,
        CASE WHEN i.status<>'ACTIVE' THEN i.status
             WHEN i.expiry_date IS NOT NULL AND i.expiry_date<current_date THEN 'EXPIRED'
             ELSE 'VALID' END AS verification_status,
        COALESCE(sp.full_name,st.full_name) AS cardholder_name,
        ins.institution_name,i.card_number,i.issue_date,i.expiry_date
   FROM app.id_card_issuance i
   JOIN app.institution ins ON ins.tenant_id=i.tenant_id AND ins.institution_id=i.institution_id
   LEFT JOIN app.student_profile sp ON sp.tenant_id=i.tenant_id AND sp.student_profile_id=i.student_profile_id
   LEFT JOIN app.staff_profile st ON st.tenant_id=i.tenant_id AND st.staff_profile_id=i.staff_profile_id
  WHERE i.qr_hash=p_hash
$c16$;
REVOKE ALL ON FUNCTION app.fn_public_id_card_verify(char(64)) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app.fn_public_id_card_verify(char(64)) TO edu_app;

-- Existing grievance case confidentiality is not weakened: these fields live on the guarded
-- case row; no new case read policy or action code is introduced.
UPDATE app.grievance_case g
 SET escalation_due_at=g.submitted_at + make_interval(days=>p.escalation_after_days)
 FROM app.grievance_escalation_policy p
 WHERE p.tenant_id=g.tenant_id AND p.institution_id=g.institution_id
  AND p.active=true AND g.escalation_due_at IS NULL
  AND g.status NOT IN ('RESOLVED','DISMISSED');

ALTER TABLE app.disciplinary_incident
 ADD COLUMN IF NOT EXISTS incident_number text,
 ADD COLUMN IF NOT EXISTS parent_view_enabled boolean NOT NULL DEFAULT true;
UPDATE app.disciplinary_incident
 SET incident_number='DISC-'||to_char(incident_date,'YYYY')||'-'||upper(substr(replace(disciplinary_incident_id::text,'-',''),1,10))
 WHERE incident_number IS NULL;
ALTER TABLE app.disciplinary_incident ALTER COLUMN incident_number SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_disciplinary_incident_number
 ON app.disciplinary_incident(tenant_id,institution_id,incident_number);

CREATE TABLE IF NOT EXISTS app.disciplinary_status_timeline (
 id uuid PRIMARY KEY,tenant_id uuid NOT NULL,institution_id uuid NOT NULL,
 disciplinary_incident_id uuid NOT NULL,from_status text,to_status text NOT NULL,
 changed_by_user_id uuid NOT NULL,change_reason text NOT NULL,changed_at timestamptz NOT NULL DEFAULT now(),
 CONSTRAINT fk_disc_timeline_incident FOREIGN KEY(tenant_id,institution_id,disciplinary_incident_id)
  REFERENCES app.disciplinary_incident(tenant_id,institution_id,disciplinary_incident_id) ON DELETE RESTRICT,
 CHECK(to_status IN ('RECORDED','UNDER_REVIEW','CLOSED')),
 CHECK(from_status IS NULL OR from_status IN ('RECORDED','UNDER_REVIEW','CLOSED')),
 CHECK(char_length(change_reason) BETWEEN 1 AND 2000)
);
ALTER TABLE app.disciplinary_status_timeline ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.disciplinary_status_timeline FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.disciplinary_status_timeline;
DROP POLICY IF EXISTS p_institution ON app.disciplinary_status_timeline;
CREATE POLICY p_tenant ON app.disciplinary_status_timeline
 USING(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid)
 WITH CHECK(tenant_id=NULLIF(current_setting('app.tenant_id',true),'')::uuid);
CREATE POLICY p_institution ON app.disciplinary_status_timeline AS RESTRICTIVE
 USING(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]))
 WITH CHECK(current_setting('app.institution_scope',true)='ALL'
  OR institution_id=ANY(string_to_array(NULLIF(current_setting('app.institution_ids',true),''),',')::uuid[]));
GRANT SELECT,INSERT ON app.disciplinary_status_timeline TO edu_app;
GRANT SELECT ON app.disciplinary_status_timeline TO edu_report;

CREATE OR REPLACE FUNCTION app.fn_track_disciplinary_status()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=app,pg_temp AS $$
BEGIN
 IF NEW.status IS DISTINCT FROM OLD.status THEN
  INSERT INTO app.disciplinary_status_timeline
   (id,tenant_id,institution_id,disciplinary_incident_id,from_status,to_status,
    changed_by_user_id,change_reason)
  VALUES(gen_random_uuid(),NEW.tenant_id,NEW.institution_id,NEW.disciplinary_incident_id,
    OLD.status,NEW.status,NEW.updated_by,
    left(COALESCE(NULLIF(NEW.action_taken,''),'Status updated'),2000));
 END IF;
 RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_track_disciplinary_status ON app.disciplinary_incident;
CREATE TRIGGER trg_track_disciplinary_status
 AFTER UPDATE OF status ON app.disciplinary_incident
 FOR EACH ROW EXECUTE FUNCTION app.fn_track_disciplinary_status();

COMMIT;
