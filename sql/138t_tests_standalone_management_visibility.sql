-- 138 tests: Management and Governing Body Approver of a standalone school get view actions; a university does not.
\set ON_ERROR_STOP on
DO $$
DECLARE n int;
BEGIN
  SELECT count(*) INTO n FROM app.fn_standalone_school_grants() WHERE role_code='MANAGEMENT' AND action_code IN ('SELF_SERVICE_VIEW','TIMETABLE_VIEW','PAYROLL_TOTALS_VIEW');
  IF n <> 3 THEN RAISE EXCEPTION '138-01 FAIL management view grants missing (%)', n; END IF;
  SELECT count(*) INTO n FROM app.fn_standalone_school_grants() WHERE role_code='GOVERNING_BODY_APPROVER' AND action_code IN ('SELF_SERVICE_VIEW','LEDGER_VIEW','REPORTS_VIEW');
  IF n <> 3 THEN RAISE EXCEPTION '138-02 FAIL governing body view grants missing (%)', n; END IF;
  SELECT count(*) INTO n FROM app.fn_standalone_school_grants() WHERE action_code IN ('SALARY_INDIVIDUAL_VIEW');
  IF n <> 0 THEN RAISE EXCEPTION '138-03 FAIL individual salary view must stay locked (Decision D)'; END IF;
  RAISE NOTICE 'SUMMARY | 138 | 3 checks passed';
END $$;
