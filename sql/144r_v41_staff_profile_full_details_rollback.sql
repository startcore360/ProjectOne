-- Rollback of 144: drops the added staff details (data in them is lost).
BEGIN;
ALTER TABLE app.staff_profile
  DROP CONSTRAINT IF EXISTS ck_staff_profile_gender,
  DROP CONSTRAINT IF EXISTS ck_staff_profile_blood_group,
  DROP CONSTRAINT IF EXISTS ck_staff_profile_marital_status,
  DROP CONSTRAINT IF EXISTS ck_staff_profile_text_lengths,
  DROP CONSTRAINT IF EXISTS ck_staff_profile_postal_code,
  DROP CONSTRAINT IF EXISTS ck_staff_profile_country_code,
  DROP CONSTRAINT IF EXISTS ck_staff_profile_emergency_mobile;
ALTER TABLE app.staff_profile
  DROP COLUMN IF EXISTS gender, DROP COLUMN IF EXISTS blood_group, DROP COLUMN IF EXISTS father_or_spouse_name,
  DROP COLUMN IF EXISTS marital_status, DROP COLUMN IF EXISTS nationality, DROP COLUMN IF EXISTS address_line1,
  DROP COLUMN IF EXISTS address_line2, DROP COLUMN IF EXISTS city, DROP COLUMN IF EXISTS state_region,
  DROP COLUMN IF EXISTS postal_code, DROP COLUMN IF EXISTS country_code, DROP COLUMN IF EXISTS allergies,
  DROP COLUMN IF EXISTS medical_note;
COMMIT;
