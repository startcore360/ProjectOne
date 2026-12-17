-- 149 rollback: blocked while any exam timetable approval request exists.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.approval_request WHERE process_code = 'EXAM_TIMETABLE') THEN
    RAISE EXCEPTION '149 rollback blocked: exam timetable approval requests exist';
  END IF;
END $$;
DELETE FROM ref.approval_chain_step WHERE process_code = 'EXAM_TIMETABLE';
DELETE FROM ref.approval_process WHERE process_code = 'EXAM_TIMETABLE';
COMMIT;
