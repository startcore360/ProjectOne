BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.guardian_profile WHERE user_account_id IS NULL) THEN
    RAISE EXCEPTION 'DB-136R FAIL: contact-only guardians exist; give them a login or remove them before rolling back';
  END IF;
END $$;
ALTER TABLE app.guardian_profile ALTER COLUMN user_account_id SET NOT NULL;
COMMIT;
