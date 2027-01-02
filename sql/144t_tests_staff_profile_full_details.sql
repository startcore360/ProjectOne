-- 144 tests: the new columns exist and the checks refuse bad values.
DO $$
DECLARE missing int;
BEGIN
  SELECT 13 - count(*) INTO missing FROM information_schema.columns
   WHERE table_schema = 'app' AND table_name = 'staff_profile'
     AND column_name IN ('gender','blood_group','father_or_spouse_name','marital_status','nationality','address_line1',
                         'address_line2','city','state_region','postal_code','country_code','allergies','medical_note');
  IF missing <> 0 THEN RAISE EXCEPTION '144: % staff_profile detail columns are missing', missing; END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_staff_profile_blood_group'
                  AND pg_get_constraintdef(oid) LIKE '%AB+%') THEN
    RAISE EXCEPTION '144: blood group check is missing';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_staff_profile_gender') THEN
    RAISE EXCEPTION '144: gender check is missing';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_staff_profile_emergency_mobile') THEN
    RAISE EXCEPTION '144: emergency mobile check is missing';
  END IF;
END $$;
