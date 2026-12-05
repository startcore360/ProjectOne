-- 139 tests: exam_cycle accepts PENDING_APPROVAL only with an approval request.
\set ON_ERROR_STOP on
DO $$
DECLARE c text;
BEGIN
  SELECT pg_get_constraintdef(oid) INTO c FROM pg_constraint WHERE conname='ck_exam_cycle_status' AND conrelid='app.exam_cycle'::regclass;
  IF c NOT LIKE '%PENDING_APPROVAL%' THEN RAISE EXCEPTION '139-01 FAIL status check lacks PENDING_APPROVAL'; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_exam_cycle_pending_has_request' AND conrelid='app.exam_cycle'::regclass)
  THEN RAISE EXCEPTION '139-02 FAIL pending-needs-request check missing'; END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='exam_cycle' AND column_name='approval_request_id')
  THEN RAISE EXCEPTION '139-03 FAIL approval_request_id column missing'; END IF;
  RAISE NOTICE 'SUMMARY | 139 | 3 checks passed';
END $$;
