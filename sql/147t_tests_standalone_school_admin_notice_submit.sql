-- 147 tests: the standalone School Admin may write notices for approval, but still may not publish them directly.
\set ON_ERROR_STOP on
DO $$
DECLARE n int;
BEGIN
  SELECT count(*) INTO n FROM app.fn_standalone_school_grants() WHERE role_code='SCHOOL_ADMIN' AND action_code='NOTICE_SUBMIT';
  IF n <> 1 THEN RAISE EXCEPTION '147-01 FAIL School Admin NOTICE_SUBMIT grant missing (%)', n; END IF;
  SELECT count(*) INTO n FROM app.fn_standalone_school_revokes() WHERE role_code='SCHOOL_ADMIN' AND action_code='NOTICE_PUBLISH_INSTITUTION';
  IF n <> 1 THEN RAISE EXCEPTION '147-02 FAIL School Admin must still lose direct publishing (TPA-16)'; END IF;
  SELECT count(*) INTO n FROM app.fn_standalone_school_grants() WHERE action_code LIKE 'GRIEVANCE_%';
  IF n <> 12 THEN RAISE EXCEPTION '147-03 FAIL earlier grants (143) must still be present (%)', n; END IF;
  SELECT count(*) INTO n FROM app.fn_standalone_school_grants() WHERE action_code='PAYROLL_APPROVE_TOTALS' AND role_code='MANAGEMENT';
  IF n <> 1 THEN RAISE EXCEPTION '147-04 FAIL earlier grants (137/138) must still be present'; END IF;
  IF NOT EXISTS (SELECT 1 FROM ref.action_catalog WHERE action_code='NOTICE_SUBMIT') THEN
    RAISE EXCEPTION '147-05 FAIL NOTICE_SUBMIT must be a catalog action';
  END IF;
  -- the shared template is unchanged: a college or university-group School Admin keeps its original grants
  IF EXISTS (SELECT 1 FROM ref.standard_role_action WHERE role_code='SCHOOL_ADMIN' AND action_code='NOTICE_SUBMIT') THEN
    RAISE EXCEPTION '147-06 FAIL shared standard-role grants must not change';
  END IF;
  RAISE NOTICE 'SUMMARY | 147 | 6 checks passed';
END $$;
