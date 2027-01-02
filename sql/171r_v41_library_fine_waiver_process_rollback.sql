-- 171 rollback: blocked while any library fine waiver request exists.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.approval_request WHERE process_code = 'LIBRARY_FINE_WAIVER') THEN
    RAISE EXCEPTION '171 rollback blocked: library fine waiver requests exist';
  END IF;
END $$;
DELETE FROM ref.approval_chain_step WHERE process_code = 'LIBRARY_FINE_WAIVER';
DELETE FROM ref.approval_process WHERE process_code = 'LIBRARY_FINE_WAIVER';
COMMIT;
