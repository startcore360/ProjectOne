DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app'
                  AND table_name='institution_attendance_location' AND column_name='address_text'
                  AND is_nullable='YES') THEN
    RAISE EXCEPTION 'DB-135-1 FAIL: address_text must exist and stay optional';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='ck_inst_attendance_loc_address') THEN
    RAISE EXCEPTION 'DB-135-2 FAIL: address_text length check is missing';
  END IF;
END $$;
