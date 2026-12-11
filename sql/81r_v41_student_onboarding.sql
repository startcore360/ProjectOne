-- Rollback for 81_v41_student_onboarding.sql.
BEGIN;
ALTER TABLE app.student_profile
  DROP CONSTRAINT IF EXISTS ck_student_profile_blood_group,
  DROP CONSTRAINT IF EXISTS ck_student_profile_category,
  DROP CONSTRAINT IF EXISTS ck_student_profile_quota,
  DROP CONSTRAINT IF EXISTS ck_student_profile_previous_institution,
  DROP CONSTRAINT IF EXISTS ck_student_profile_emergency_contact;
ALTER TABLE app.student_profile
  DROP COLUMN IF EXISTS blood_group,
  DROP COLUMN IF EXISTS allergies,
  DROP COLUMN IF EXISTS medical_note,
  DROP COLUMN IF EXISTS category,
  DROP COLUMN IF EXISTS quota,
  DROP COLUMN IF EXISTS previous_institution,
  DROP COLUMN IF EXISTS emergency_contact_name,
  DROP COLUMN IF EXISTS emergency_contact_mobile,
  DROP COLUMN IF EXISTS emergency_contact_relationship;
COMMIT;
