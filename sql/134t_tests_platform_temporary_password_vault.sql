DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='platform' AND table_name='temp_credential'
                  AND column_name='ciphertext' AND data_type='bytea') THEN
    RAISE EXCEPTION 'DB-134-1 FAIL: platform.temp_credential must store the password as encrypted bytes';
  END IF;
  IF has_table_privilege('edu_app', 'platform.temp_credential', 'SELECT') THEN
    RAISE EXCEPTION 'DB-134-2 FAIL: edu_app must not read platform temporary passwords';
  END IF;
END $$;
