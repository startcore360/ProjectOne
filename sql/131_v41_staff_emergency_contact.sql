BEGIN;
-- Staff emergency contact (owner request, 2026-12-03). Optional, so existing records are unaffected.
ALTER TABLE app.staff_profile
  ADD COLUMN IF NOT EXISTS emergency_contact_name text,
  ADD COLUMN IF NOT EXISTS emergency_contact_relationship text,
  ADD COLUMN IF NOT EXISTS emergency_contact_mobile text;
COMMIT;
