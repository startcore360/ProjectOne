-- EDU 360 V4.1 / C3 student onboarding profile extensions.
-- gender and address fields already exist from 61_v41_student_profile_and_guardians.sql.
-- app.student_profile already has ENABLE + FORCE RLS and the tenant/institution policies
-- installed by sql/03_bindings.sql; this additive ALTER preserves those policies unchanged.
BEGIN;

ALTER TABLE app.student_profile
  ADD COLUMN IF NOT EXISTS blood_group text,
  ADD COLUMN IF NOT EXISTS allergies text,
  ADD COLUMN IF NOT EXISTS medical_note text,
  ADD COLUMN IF NOT EXISTS category text,
  ADD COLUMN IF NOT EXISTS quota text,
  ADD COLUMN IF NOT EXISTS previous_institution text,
  ADD COLUMN IF NOT EXISTS emergency_contact_name text,
  ADD COLUMN IF NOT EXISTS emergency_contact_mobile text,
  ADD COLUMN IF NOT EXISTS emergency_contact_relationship text;

ALTER TABLE app.student_profile DROP CONSTRAINT IF EXISTS ck_student_profile_blood_group;
ALTER TABLE app.student_profile ADD CONSTRAINT ck_student_profile_blood_group
  CHECK (blood_group IS NULL OR char_length(blood_group) BETWEEN 1 AND 40);
ALTER TABLE app.student_profile DROP CONSTRAINT IF EXISTS ck_student_profile_category;
ALTER TABLE app.student_profile ADD CONSTRAINT ck_student_profile_category
  CHECK (category IS NULL OR char_length(category) BETWEEN 1 AND 80);
ALTER TABLE app.student_profile DROP CONSTRAINT IF EXISTS ck_student_profile_quota;
ALTER TABLE app.student_profile ADD CONSTRAINT ck_student_profile_quota
  CHECK (quota IS NULL OR char_length(quota) BETWEEN 1 AND 80);
ALTER TABLE app.student_profile DROP CONSTRAINT IF EXISTS ck_student_profile_previous_institution;
ALTER TABLE app.student_profile ADD CONSTRAINT ck_student_profile_previous_institution
  CHECK (previous_institution IS NULL OR char_length(previous_institution) BETWEEN 1 AND 200);
ALTER TABLE app.student_profile DROP CONSTRAINT IF EXISTS ck_student_profile_emergency_contact;
ALTER TABLE app.student_profile ADD CONSTRAINT ck_student_profile_emergency_contact
  CHECK (
    (emergency_contact_name IS NULL OR char_length(emergency_contact_name) BETWEEN 1 AND 150)
    AND (emergency_contact_mobile IS NULL OR char_length(emergency_contact_mobile) BETWEEN 5 AND 30)
    AND (emergency_contact_relationship IS NULL OR char_length(emergency_contact_relationship) BETWEEN 1 AND 60)
  );

COMMENT ON COLUMN app.student_profile.blood_group IS 'Sensitive health information; detail view only, never student directory/list.';
COMMENT ON COLUMN app.student_profile.allergies IS 'Sensitive health information; detail view only, never student directory/list.';
COMMENT ON COLUMN app.student_profile.medical_note IS 'Sensitive health information; detail view only, never student directory/list.';
COMMENT ON COLUMN app.student_profile.category IS 'Sensitive category data; detail view only, never student directory/list.';
COMMENT ON COLUMN app.student_profile.quota IS 'Sensitive quota data; detail view only, never student directory/list.';
COMMENT ON COLUMN app.student_profile.previous_institution IS 'Previous institution recorded during student onboarding.';
COMMENT ON COLUMN app.student_profile.emergency_contact_name IS 'Emergency contact name; restricted student detail field.';
COMMENT ON COLUMN app.student_profile.emergency_contact_mobile IS 'Emergency contact mobile; restricted student detail field.';
COMMENT ON COLUMN app.student_profile.emergency_contact_relationship IS 'Emergency contact relationship.';

COMMIT;
