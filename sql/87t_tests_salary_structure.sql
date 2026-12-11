BEGIN;
DO $$
DECLARE n integer;
BEGIN
  SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace s ON s.oid=c.relnamespace
   WHERE s.nspname='app' AND c.relname IN ('salary_component','salary_template','salary_template_component','staff_salary_assignment','staff_salary_assignment_component','staff_salary_assignment_decision') AND c.relrowsecurity AND c.relforcerowsecurity;
  IF n<>6 THEN RAISE EXCEPTION 'DB-C6-87-01: all salary structure and decision tables must force RLS'; END IF;
  IF has_table_privilege('edu_report','app.salary_component','SELECT') OR has_table_privilege('edu_report','app.staff_salary_assignment','SELECT') THEN RAISE EXCEPTION 'DB-C6-87-07: reporting role must never read salary data'; END IF;
  IF (SELECT count(*) FROM pg_policies WHERE schemaname='app' AND tablename IN
      ('salary_component','salary_template','salary_template_component','staff_salary_assignment',
       'staff_salary_assignment_component','staff_salary_assignment_decision')
      AND policyname IN ('p_tenant','p_institution')) <> 12 THEN
    RAISE EXCEPTION 'DB-C6-87-06: every salary table needs tenant and institution policies';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='trg_salary_assignment_immutable') OR NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='trg_salary_assignment_component_immutable') THEN RAISE EXCEPTION 'DB-C6-87-02: salary revisions and their component snapshots must be immutable'; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname='trg_salary_assignment_decision_immutable') THEN RAISE EXCEPTION 'DB-C6-87-05: salary approval decisions must be append-only'; END IF;
  IF (SELECT count(*) FROM pg_constraint WHERE conrelid='app.salary_template_component'::regclass AND contype='f' AND pg_get_constraintdef(oid) LIKE '%institution_id%') < 2 THEN RAISE EXCEPTION 'DB-C6-87-03: template components must remain in their institution'; END IF;
  IF (SELECT count(*) FROM pg_constraint WHERE conrelid='app.staff_salary_assignment_component'::regclass AND contype='f' AND pg_get_constraintdef(oid) LIKE '%institution_id%') < 2 THEN RAISE EXCEPTION 'DB-C6-87-04: assigned components must remain in their institution'; END IF;
END $$;

-- Runtime fixture: prove immutable salary rows reject UPDATE/DELETE and forced RLS
-- hides the same populated row under a different tenant or institution scope.
DO $fixture$
DECLARE
  n integer;
  t uuid := '11111111-1111-4111-8111-111111111111';
  i uuid := '11111111-1111-4111-8111-111111111112';
  u uuid := '11111111-1111-4111-8111-111111111113';
  s uuid := '11111111-1111-4111-8111-111111111114';
  a uuid := '11111111-1111-4111-8111-111111111115';
  r uuid := '11111111-1111-4111-8111-111111111116';
BEGIN
  PERFORM set_config('app.tenant_id',t::text,true);
  PERFORM set_config('app.institution_scope','LIST',true);
  PERFORM set_config('app.institution_ids',i::text,true);
  INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES(t,'STANDALONE_SCHOOL');
  INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,created_by,updated_by)
    VALUES(t,u,'STAFF','C6 SQL fixture',u,u);
  INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,
    created_by,updated_by) VALUES(t,i,'SCHOOL','C6SQL','C6 SQL fixture',u,u);
  INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by)
    VALUES(t,s,u,'C6-SQL-STAFF','C6 SQL fixture',u,u);
  INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,
    subject_id,requested_by_user_id,requester_active_role,status,final_decided_at,created_by,updated_by)
    VALUES(t,a,i,'SALARY_CHANGE_SCHOOL','SALARY_CHANGE_REQUEST',r,u,'SCHOOL_ADMIN','APPROVED',now(),u,u);
  INSERT INTO app.staff_salary_assignment(tenant_id,staff_salary_assignment_id,institution_id,staff_profile_id,
    revision_no,effective_from,basic_amount,approval_request_id,change_reason,created_by)
    VALUES(t,r,i,s,1,DATE '2026-01-01',1000,a,'C6 SQL immutable fixture',u);
  INSERT INTO app.staff_salary_assignment_decision(tenant_id,salary_assignment_decision_id,institution_id,
    staff_salary_assignment_id,approval_request_id,decision,decision_note,decided_by)
    VALUES(t,'11111111-1111-4111-8111-111111111117',i,r,a,'APPROVED','C6 SQL fixture decision',u);
  INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,
    subject_id,requested_by_user_id,requester_active_role,status,final_decided_at,created_by,updated_by)
    VALUES(t,'11111111-1111-4111-8111-111111111118',i,'SALARY_CHANGE_SCHOOL','SALARY_CHANGE_REQUEST',
      '11111111-1111-4111-8111-111111111119',u,'SCHOOL_ADMIN','PENDING',NULL,u,u),
          (t,'11111111-1111-4111-8111-111111111120',i,'SALARY_CHANGE_SCHOOL','SALARY_CHANGE_REQUEST',
      '11111111-1111-4111-8111-111111111121',u,'SCHOOL_ADMIN','REJECTED',now(),u,u);
  INSERT INTO app.staff_salary_assignment(tenant_id,staff_salary_assignment_id,institution_id,staff_profile_id,
    revision_no,effective_from,basic_amount,approval_request_id,change_reason,created_by)
    VALUES(t,'11111111-1111-4111-8111-111111111119',i,s,2,DATE '2026-02-01',1500,
      '11111111-1111-4111-8111-111111111118','Pending C6 SQL fixture',u),
          (t,'11111111-1111-4111-8111-111111111121',i,s,3,DATE '2026-03-01',2000,
      '11111111-1111-4111-8111-111111111120','Rejected C6 SQL fixture',u);
  INSERT INTO app.staff_salary_assignment_decision(tenant_id,salary_assignment_decision_id,institution_id,
    staff_salary_assignment_id,approval_request_id,decision,decision_note,decided_by)
    VALUES(t,'11111111-1111-4111-8111-111111111122',i,
      '11111111-1111-4111-8111-111111111121','11111111-1111-4111-8111-111111111120',
      'REJECTED','Rejected C6 SQL fixture',u);
  SELECT count(*) INTO n FROM app.staff_salary_assignment a
    JOIN app.staff_salary_assignment_decision d
      ON d.tenant_id=a.tenant_id AND d.institution_id=a.institution_id
     AND d.staff_salary_assignment_id=a.staff_salary_assignment_id
     AND d.approval_request_id=a.approval_request_id AND d.decision='APPROVED'
   WHERE a.tenant_id=t AND a.institution_id=i AND a.staff_profile_id=s;
  IF n<>1 THEN RAISE EXCEPTION 'DB-C6-87-14: pending or rejected salary revisions became effective'; END IF;
END
$fixture$;

SET LOCAL ROLE edu_app;
SELECT set_config('app.tenant_id','11111111-1111-4111-8111-111111111111',true);
SELECT set_config('app.institution_scope','LIST',true);
SELECT set_config('app.institution_ids','11111111-1111-4111-8111-111111111112',true);
DO $runtime$
DECLARE n integer;
BEGIN
  BEGIN
    UPDATE app.staff_salary_assignment SET basic_amount=2000
     WHERE staff_salary_assignment_id='11111111-1111-4111-8111-111111111115';
    RAISE EXCEPTION 'DB-C6-87-08: UPDATE unexpectedly changed an immutable salary revision';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    DELETE FROM app.staff_salary_assignment
     WHERE staff_salary_assignment_id='11111111-1111-4111-8111-111111111115';
    RAISE EXCEPTION 'DB-C6-87-09: DELETE unexpectedly removed an immutable salary revision';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    UPDATE app.staff_salary_assignment_decision SET decision_note='changed'
     WHERE salary_assignment_decision_id='11111111-1111-4111-8111-111111111117';
    RAISE EXCEPTION 'DB-C6-87-10: UPDATE unexpectedly changed an approval decision';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  BEGIN
    DELETE FROM app.staff_salary_assignment_decision
     WHERE salary_assignment_decision_id='11111111-1111-4111-8111-111111111117';
    RAISE EXCEPTION 'DB-C6-87-11: DELETE unexpectedly removed an approval decision';
  EXCEPTION WHEN check_violation THEN NULL;
  END;
  PERFORM set_config('app.tenant_id','22222222-2222-4222-8222-222222222222',true);
  SELECT count(*) INTO n FROM app.staff_salary_assignment
   WHERE staff_salary_assignment_id='11111111-1111-4111-8111-111111111115';
  IF n<>0 THEN RAISE EXCEPTION 'DB-C6-87-12: another tenant can read salary revisions'; END IF;
  PERFORM set_config('app.tenant_id','11111111-1111-4111-8111-111111111111',true);
  PERFORM set_config('app.institution_ids','33333333-3333-4333-8333-333333333333',true);
  SELECT count(*) INTO n FROM app.staff_salary_assignment
   WHERE staff_salary_assignment_id='11111111-1111-4111-8111-111111111115';
  IF n<>0 THEN RAISE EXCEPTION 'DB-C6-87-13: another institution can read salary revisions'; END IF;
END
$runtime$;
RESET ROLE;
ROLLBACK;
