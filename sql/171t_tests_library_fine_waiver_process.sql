-- 171 tests: the process exists once, with the same rules as a fee concession.
\set ON_ERROR_STOP on
DO $$
BEGIN
  IF (SELECT count(*) FROM ref.approval_process WHERE process_code = 'LIBRARY_FINE_WAIVER' AND subject_type = 'LIBRARY_FINE_WAIVER') <> 1
  THEN RAISE EXCEPTION '171-01 FAIL LIBRARY_FINE_WAIVER process missing'; END IF;
  IF EXISTS (SELECT 1 FROM ref.action_catalog WHERE action_code = 'CONCESSION_APPROVE')
     AND (SELECT count(*) FROM ref.approval_chain_step WHERE process_code = 'LIBRARY_FINE_WAIVER' AND action_code = 'CONCESSION_APPROVE') <> 1
  THEN RAISE EXCEPTION '171-02 FAIL chain step missing or not unique'; END IF;
  IF EXISTS (SELECT 1 FROM ref.approval_process w JOIN ref.approval_process c ON c.process_code = 'CONCESSION'
              WHERE w.process_code = 'LIBRARY_FINE_WAIVER' AND (w.allows_bulk, w.allows_delegation) IS DISTINCT FROM (c.allows_bulk, c.allows_delegation))
  THEN RAISE EXCEPTION '171-03 FAIL rules differ from a fee concession'; END IF;
END $$;
