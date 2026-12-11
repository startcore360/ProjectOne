-- 149 tests: the EXAM_TIMETABLE process exists, so an approval request can reference it.
\set ON_ERROR_STOP on
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM ref.approval_process WHERE process_code='EXAM_TIMETABLE' AND subject_type='EXAM_CYCLE')
  THEN RAISE EXCEPTION '149-01 FAIL EXAM_TIMETABLE process missing'; END IF;
  IF EXISTS (SELECT 1 FROM ref.action_catalog WHERE action_code='EXAM_SCHEDULE_APPROVE')
     AND NOT EXISTS (SELECT 1 FROM ref.approval_chain_step WHERE process_code='EXAM_TIMETABLE' AND step_no=1 AND action_code='EXAM_SCHEDULE_APPROVE')
  THEN RAISE EXCEPTION '149-02 FAIL chain step missing'; END IF;
  IF (SELECT count(*) FROM ref.approval_process WHERE process_code='EXAM_TIMETABLE') <> 1
  THEN RAISE EXCEPTION '149-03 FAIL process not unique'; END IF;
  RAISE NOTICE 'SUMMARY | 149 | 3 checks passed';
END $$;
