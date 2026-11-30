-- Rollback for 107_v41_c16_certificates_grievances_discipline.sql.
BEGIN;
DROP TRIGGER IF EXISTS trg_track_disciplinary_status ON app.disciplinary_incident;
DROP FUNCTION IF EXISTS app.fn_track_disciplinary_status();
DROP TABLE IF EXISTS app.disciplinary_status_timeline;
DROP INDEX IF EXISTS app.uq_disciplinary_incident_number;
ALTER TABLE app.disciplinary_incident DROP COLUMN IF EXISTS parent_view_enabled;
ALTER TABLE app.disciplinary_incident DROP COLUMN IF EXISTS incident_number;

DROP TRIGGER IF EXISTS trg_guard_certificate_self_approval ON app.certificate_request;
DROP FUNCTION IF EXISTS app.fn_guard_certificate_self_approval();
ALTER TABLE app.grievance_action DROP CONSTRAINT IF EXISTS ck_grievance_action_type_c16;
ALTER TABLE app.grievance_action DROP CONSTRAINT IF EXISTS grievance_action_action_type_check;
ALTER TABLE app.grievance_action ADD CONSTRAINT grievance_action_action_type_check
 CHECK(action_type IN ('ASSIGNED','INVESTIGATION_STARTED','HEARING_SCHEDULED','NOTICE_ISSUED',
   'MINUTES_RECORDED','PENALTY_ISSUED','RESOLVED','DISMISSED'));
DROP FUNCTION IF EXISTS app.fn_public_id_card_verify(char(64));
DROP VIEW IF EXISTS app.v_grievance_escalation_due;
DROP TRIGGER IF EXISTS trg_grievance_escalation_deadline ON app.grievance_case;
DROP FUNCTION IF EXISTS app.fn_grievance_escalation_deadline();
DROP INDEX IF EXISTS app.ix_grievance_escalation_due;
ALTER TABLE app.grievance_action DROP CONSTRAINT IF EXISTS grievance_action_action_type_check;
ALTER TABLE app.grievance_action ADD CONSTRAINT grievance_action_action_type_check
 CHECK(action_type IN ('ASSIGNED','INVESTIGATION_STARTED','HEARING_SCHEDULED','NOTICE_ISSUED','MINUTES_RECORDED','PENALTY_ISSUED','RESOLVED','DISMISSED'));
ALTER TABLE app.grievance_case DROP COLUMN IF EXISTS escalated_at;
ALTER TABLE app.grievance_case DROP COLUMN IF EXISTS escalation_due_at;
DROP TABLE IF EXISTS app.grievance_escalation_policy;

DROP TRIGGER IF EXISTS trg_audit_certificate_no_dues_override ON app.certificate_request;
DROP FUNCTION IF EXISTS app.fn_audit_certificate_no_dues_override();
DROP TABLE IF EXISTS app.certificate_no_dues_override_audit;

DROP VIEW IF EXISTS app.v_student_transport_unlinked_dues;
DROP VIEW IF EXISTS app.v_student_transport_dues_flag;
DROP TABLE IF EXISTS app.transport_fee_link;
DROP INDEX IF EXISTS app.uq_disciplinary_incident_scope_c16;
DROP INDEX IF EXISTS app.uq_certificate_request_scope_c16;
DROP INDEX IF EXISTS app.uq_student_installment_scope_c16;
DROP INDEX IF EXISTS app.uq_transport_allocation_scope_c16;
COMMIT;
