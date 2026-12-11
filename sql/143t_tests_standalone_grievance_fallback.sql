-- 143 tests: Management and the Governing Body Approver of a standalone school may handle grievances; the
-- confidentiality rule still excludes everyone else, and a university's Management is unchanged.
\set ON_ERROR_STOP on
DO $$
DECLARE n int; def text;
BEGIN
  SELECT count(*) INTO n FROM app.fn_standalone_school_grants()
   WHERE role_code IN ('MANAGEMENT','GOVERNING_BODY_APPROVER') AND action_code LIKE 'GRIEVANCE_%';
  IF n <> 12 THEN RAISE EXCEPTION '143-01 FAIL management/governing body grievance grants missing (%)', n; END IF;
  SELECT count(*) INTO n FROM app.fn_standalone_school_grants() WHERE action_code LIKE 'GRIEVANCE_%'
     AND role_code NOT IN ('MANAGEMENT','GOVERNING_BODY_APPROVER');
  IF n <> 0 THEN RAISE EXCEPTION '143-02 FAIL no other role may get grievance grants (%)', n; END IF;
  SELECT count(*) INTO n FROM app.fn_standalone_school_grants() WHERE action_code='PAYROLL_APPROVE_TOTALS' AND role_code='MANAGEMENT';
  IF n <> 1 THEN RAISE EXCEPTION '143-03 FAIL earlier grants (138/137) must still be present'; END IF;
  -- the shared template must not have changed: a university's Management still has no grievance action
  IF EXISTS (SELECT 1 FROM ref.standard_role_action WHERE role_code IN ('MANAGEMENT','GOVERNING_BODY_APPROVER')
              AND action_code LIKE 'GRIEVANCE_%' AND action_code NOT IN ('GRIEVANCE_CASE_SUBMIT')) THEN
    RAISE EXCEPTION '143-04 FAIL shared standard-role grants must not include grievance actions for Management';
  END IF;
  def := pg_get_functiondef('app.fn_complaint_guard(uuid,uuid,uuid)'::regprocedure);
  IF def NOT LIKE '%fn_is_standalone_school%' OR def NOT LIKE '%MANAGEMENT%' THEN
    RAISE EXCEPTION '143-05 FAIL guard fallback missing';
  END IF;
  IF def NOT LIKE '%INTERNAL_COMPLAINTS_COMMITTEE%' OR def NOT LIKE '%SCHOOL_PRINCIPAL%' OR def NOT LIKE '%PRINCIPAL_COLLEGE%' THEN
    RAISE EXCEPTION '143-06 FAIL original allowlist must stay';
  END IF;
  -- the accused exclusion must still come before any role is allowed
  IF position('p_accused_user_id=NULLIF' IN def) = 0
     OR position('p_accused_user_id=NULLIF' IN def) > position('fn_is_standalone_school' IN def) THEN
    RAISE EXCEPTION '143-07 FAIL accused exclusion must come before the fallback';
  END IF;
  RAISE NOTICE 'SUMMARY | 143 | 7 checks passed';
END $$;
