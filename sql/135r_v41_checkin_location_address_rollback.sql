BEGIN;
ALTER TABLE app.institution_attendance_location DROP CONSTRAINT IF EXISTS ck_inst_attendance_loc_address;
ALTER TABLE app.institution_attendance_location DROP COLUMN IF EXISTS address_text;
COMMIT;
