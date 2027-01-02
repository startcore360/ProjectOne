-- C16 migration 107 acceptance checks. Written only; run by sql/run_all.sh.
DO $$
DECLARE t text; def text;
BEGIN
 FOREACH t IN ARRAY ARRAY['transport_fee_link','certificate_no_dues_override_audit',
                           'grievance_escalation_policy','disciplinary_status_timeline'] LOOP
  IF to_regclass('app.'||t) IS NULL THEN RAISE EXCEPTION 'C16-107 missing app.%',t; END IF;
  IF NOT (SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE oid=to_regclass('app.'||t)) THEN
   RAISE EXCEPTION 'C16-107 RLS/FORCE RLS missing on app.%',t;
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_tenant')
   OR NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename=t AND policyname='p_institution' AND permissive='RESTRICTIVE') THEN
   RAISE EXCEPTION 'C16-107 tenant/institution isolation policies missing on app.%',t;
  END IF;
 END LOOP;
 IF to_regclass('app.v_student_transport_dues_flag') IS NULL
 OR to_regclass('app.v_student_transport_unlinked_dues') IS NULL THEN
  RAISE EXCEPTION 'C16-107 three-way No-Dues transport read models missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.transport_fee_link'::regclass
  AND conname='fk_transport_fee_link_installment') THEN
  RAISE EXCEPTION 'C16-107 transport charge must link to the existing C8 installment';
 END IF;
 IF to_regclass('app.v_fee_invoice') IS NULL OR to_regclass('app.ledger_entry') IS NULL THEN
  RAISE EXCEPTION 'C16-107 C8 canonical fee ledger/read model is not available';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.certificate_request'::regclass
  AND tgname='trg_audit_certificate_no_dues_override' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C16-107 reasoned certificate override audit trigger missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app'
  AND table_name='grievance_case' AND column_name='escalation_due_at')
 THEN
  RAISE EXCEPTION 'C16-107 grievance escalation timestamp missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.grievance_action'::regclass
  AND conname='ck_grievance_action_type_c16' AND pg_get_constraintdef(oid) LIKE '%ESCALATED%') THEN
  RAISE EXCEPTION 'C16-107 grievance escalation action type is not allowed';
 END IF;
 IF to_regprocedure('app.fn_guard_certificate_self_approval()') IS NULL
 OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.certificate_request'::regclass
  AND tgname='trg_guard_certificate_self_approval' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C16-107 certificate self-approval guard missing';
 END IF;
 IF to_regprocedure('app.fn_public_id_card_verify(character)') IS NULL THEN
  RAISE EXCEPTION 'C16-107 public ID-card verification function missing';
 END IF;
 IF to_regclass('app.v_grievance_escalation_due') IS NULL
 OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.grievance_case'::regclass
  AND tgname='trg_grievance_escalation_deadline' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C16-107 grievance escalation deadline workflow missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='app.grievance_action'::regclass
  AND conname IN ('grievance_action_action_type_check','ck_grievance_action_type_c16') -- 107 renames it to the _c16 name
  AND pg_get_constraintdef(oid) LIKE '%ESCALATED%') THEN
  RAISE EXCEPTION 'C16-107 grievance action ledger cannot record escalation';
 END IF;
 IF position('COALESCE(due_days,7)' IN replace(pg_get_functiondef('app.fn_grievance_escalation_deadline()'::regprocedure),' ',''))=0 THEN
  RAISE EXCEPTION 'C16-107 new grievance cases need a default seven-day escalation deadline';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='app'
  AND table_name='disciplinary_incident' AND column_name='incident_number') THEN
  RAISE EXCEPTION 'C16-107 disciplinary incident number missing';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.disciplinary_incident'::regclass
  AND tgname='trg_track_disciplinary_status' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C16-107 disciplinary status timeline trigger missing';
 END IF;
 -- The confidential grievance guard and restrictive case/evidence policies are immutable.
 IF to_regprocedure('app.fn_complaint_guard(uuid,uuid,uuid)') IS NULL
 OR NOT EXISTS(SELECT 1 FROM pg_policies WHERE schemaname='app' AND tablename='grievance_case'
  AND policyname='p_grievance_confidentiality' AND permissive='RESTRICTIVE' AND cmd='SELECT')
 OR NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='app.grievance_action'::regclass
  AND tgname='trg_append_only' AND NOT tgisinternal) THEN
  RAISE EXCEPTION 'C16-107 PO-T05 confidential grievance guard/append-only action ledger was changed';
 END IF;
 def:=pg_get_functiondef('app.fn_complaint_guard(uuid,uuid,uuid)'::regprocedure);
 IF position('INTERNAL_COMPLAINTS_COMMITTEE' IN def)=0
 OR position('PRINCIPAL_COLLEGE' IN def)=0 OR position('SCHOOL_PRINCIPAL' IN def)=0 THEN
  RAISE EXCEPTION 'C16-107 grievance allowlist no longer matches PO-T05';
 END IF;
END $$;
