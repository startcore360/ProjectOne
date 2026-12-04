DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='guardian_profile'
                  AND column_name='user_account_id' AND is_nullable='YES') THEN
    RAISE EXCEPTION 'DB-136-1 FAIL: a contact-only guardian must be allowed to have no login';
  END IF;
END $$;
