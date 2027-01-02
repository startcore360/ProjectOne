-- 133: the vault table exists, is tenant-protected and only holds encrypted bytes.
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                  WHERE n.nspname='app' AND c.relname='temp_credential' AND c.relrowsecurity AND c.relforcerowsecurity) THEN
    RAISE EXCEPTION 'DB-133-1 FAIL: app.temp_credential must exist with forced row level security';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='temp_credential'
                  AND column_name='ciphertext' AND data_type='bytea') THEN
    RAISE EXCEPTION 'DB-133-2 FAIL: the password must be stored as encrypted bytes';
  END IF;
END $$;
