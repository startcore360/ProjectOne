-- 144: staff get the same personal details students already have, so the staff import and the staff page can
-- hold everything: gender, blood group, family name, marital status, nationality, full address, allergies and a
-- medical note. Emergency contact came in 131 and date of birth / ID last 4 are in 01_schema.
-- Salary and bank are NOT here: they live in staff_salary_assignment and staff_payout_bank_revision, behind approval.
-- Additive only; staff_profile keeps its RLS policies from 03_bindings.sql. Rollback: 144r_...
BEGIN;

ALTER TABLE app.staff_profile
  ADD COLUMN IF NOT EXISTS gender text,
  ADD COLUMN IF NOT EXISTS blood_group text,
  ADD COLUMN IF NOT EXISTS father_or_spouse_name text,
  ADD COLUMN IF NOT EXISTS marital_status text,
  ADD COLUMN IF NOT EXISTS nationality text,
  ADD COLUMN IF NOT EXISTS address_line1 text,
  ADD COLUMN IF NOT EXISTS address_line2 text,
  ADD COLUMN IF NOT EXISTS city text,
  ADD COLUMN IF NOT EXISTS state_region text,
  ADD COLUMN IF NOT EXISTS postal_code text,
  ADD COLUMN IF NOT EXISTS country_code char(2),
  ADD COLUMN IF NOT EXISTS allergies text,
  ADD COLUMN IF NOT EXISTS medical_note text;

-- Same values as the student profile, so both screens use one list.
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_gender;
ALTER TABLE app.staff_profile ADD CONSTRAINT ck_staff_profile_gender
  CHECK (gender IS NULL OR gender IN ('FEMALE','MALE','NON_BINARY','UNDISCLOSED'));
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_blood_group;
ALTER TABLE app.staff_profile ADD CONSTRAINT ck_staff_profile_blood_group
  CHECK (blood_group IS NULL OR blood_group IN ('A+','A-','B+','B-','AB+','AB-','O+','O-'));
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_marital_status;
ALTER TABLE app.staff_profile ADD CONSTRAINT ck_staff_profile_marital_status
  CHECK (marital_status IS NULL OR marital_status IN ('SINGLE','MARRIED','WIDOWED','DIVORCED','UNDISCLOSED'));
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_text_lengths;
ALTER TABLE app.staff_profile ADD CONSTRAINT ck_staff_profile_text_lengths CHECK (
  (father_or_spouse_name IS NULL OR char_length(father_or_spouse_name) BETWEEN 1 AND 150) AND
  (nationality IS NULL OR char_length(nationality) BETWEEN 1 AND 80) AND
  (address_line1 IS NULL OR char_length(address_line1) BETWEEN 1 AND 200) AND
  (address_line2 IS NULL OR char_length(address_line2) BETWEEN 1 AND 200) AND
  (city IS NULL OR char_length(city) BETWEEN 1 AND 100) AND
  (state_region IS NULL OR char_length(state_region) BETWEEN 1 AND 100) AND
  (allergies IS NULL OR char_length(allergies) BETWEEN 1 AND 500) AND
  (medical_note IS NULL OR char_length(medical_note) BETWEEN 1 AND 1000));
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_postal_code;
ALTER TABLE app.staff_profile ADD CONSTRAINT ck_staff_profile_postal_code
  CHECK (postal_code IS NULL OR postal_code ~ '^[0-9A-Za-z -]{3,12}$');
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_country_code;
ALTER TABLE app.staff_profile ADD CONSTRAINT ck_staff_profile_country_code
  CHECK (country_code IS NULL OR country_code ~ '^[A-Z]{2}$');
ALTER TABLE app.staff_profile DROP CONSTRAINT IF EXISTS ck_staff_profile_emergency_mobile;
ALTER TABLE app.staff_profile ADD CONSTRAINT ck_staff_profile_emergency_mobile
  CHECK (emergency_contact_mobile IS NULL OR emergency_contact_mobile ~ '^\+[1-9][0-9]{7,14}$');

COMMIT;
