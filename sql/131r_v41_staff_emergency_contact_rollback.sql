BEGIN;
ALTER TABLE app.staff_profile
  DROP COLUMN IF EXISTS emergency_contact_name,
  DROP COLUMN IF EXISTS emergency_contact_relationship,
  DROP COLUMN IF EXISTS emergency_contact_mobile;
COMMIT;
