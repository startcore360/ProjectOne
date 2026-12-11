BEGIN;

-- The campus check-in point is chosen on a map, and the admin sees it as a place name and address, not as numbers.
-- address_text is only a label for people. The latitude and longitude beside it stay the single source for the
-- geofence check; nothing reads this text to decide whether a check-in is inside the area.
ALTER TABLE app.institution_attendance_location
  ADD COLUMN IF NOT EXISTS address_text text;

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'app.institution_attendance_location'::regclass
                  AND conname = 'ck_inst_attendance_loc_address') THEN
    ALTER TABLE app.institution_attendance_location
      ADD CONSTRAINT ck_inst_attendance_loc_address
      CHECK (address_text IS NULL OR char_length(address_text) BETWEEN 1 AND 500);
  END IF;
END $$;

COMMENT ON COLUMN app.institution_attendance_location.address_text IS
  'Readable place name or address of the check-in point, shown to admins. Display only; the geofence uses latitude and longitude.';

COMMIT;
