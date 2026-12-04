DO $$
BEGIN
  IF (SELECT count(*) FROM information_schema.columns
       WHERE table_schema = 'app' AND table_name = 'staff_profile' AND column_name LIKE 'emergency_contact_%') <> 3 THEN
    RAISE EXCEPTION '131: staff_profile must have the three emergency contact columns';
  END IF;
END $$;
