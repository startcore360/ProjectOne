-- C15 migration 105 database contract checks. Reviewer runs after applying migration 105.
DO $$
BEGIN
 IF to_regclass('app.admission_enquiry') IS NULL THEN
  RAISE EXCEPTION 'C15-DB-105-01: admission enquiry capture table is missing';
 END IF;
 IF to_regclass('app.admission_document_checklist') IS NULL THEN
  RAISE EXCEPTION 'C15-DB-105-02: configurable application document checklist is missing';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.admission_document_checklist'::regclass AND relrowsecurity AND relforcerowsecurity) THEN
  RAISE EXCEPTION 'C15-DB-105-08: admission document checklist must enforce tenant row-level security';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='admission_application' AND column_name='enquiry_id') THEN
  RAISE EXCEPTION 'C15-DB-105-03: application enquiry link is missing';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.admission_enquiry'::regclass AND relrowsecurity AND relforcerowsecurity) THEN
  RAISE EXCEPTION 'C15-DB-105-04: enquiry tenant isolation must be enforced by RLS';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='certificate_request' AND column_name='withdrawal_applied_at') THEN
  RAISE EXCEPTION 'C15-DB-105-07: year-end withdrawal completion marker is missing';
 END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.certificate_request'::regclass AND conname='ck_certificate_request_requester_kind' AND position('INSTITUTION_ADMIN' IN pg_get_constraintdef(oid))>0) THEN
  RAISE EXCEPTION 'C15-DB-105-06: institution admins must be able to request year-end transfer certificates';
 END IF;
 IF to_regclass('app.seat_allotment') IS NULL THEN
  RAISE EXCEPTION 'C15-DB-105-05: existing seat offer workflow must remain the offer source of truth';
 END IF;
END $$;
