BEGIN;

-- Undo 113. Refuses rather than lose data: a purged check-in (photo_file_id NULL) cannot go back
-- under 76's NOT NULL rule, and recorded consents are evidence that must be exported first.
DO $guard$
BEGIN
    IF to_regclass('app.staff_attendance_checkin') IS NOT NULL
       AND EXISTS (SELECT 1 FROM app.staff_attendance_checkin WHERE photo_file_id IS NULL) THEN
        RAISE EXCEPTION 'ROLLBACK_113_REFUSED: check-ins with a purged photo exist';
    END IF;
    IF to_regclass('app.staff_checkin_consent') IS NOT NULL
       AND EXISTS (SELECT 1 FROM app.staff_checkin_consent) THEN
        RAISE EXCEPTION 'ROLLBACK_113_REFUSED: app.staff_checkin_consent rows exist';
    END IF;
END $guard$;

DROP TABLE IF EXISTS app.staff_checkin_consent CASCADE;
DROP FUNCTION IF EXISTS app.fn_checkin_consent_guard();

-- The capture guard exactly as 76 defined it.
CREATE OR REPLACE FUNCTION app.fn_checkin_capture_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'CHECKIN_IMMUTABLE: delete refused' USING ERRCODE = '42501';
  END IF;
  IF (to_jsonb(NEW) - 'status' - 'approval_request_id' - 'reviewed_at' - 'reviewed_by' - 'review_note' - 'updated_at' - 'updated_by' - 'row_version')
     <> (to_jsonb(OLD) - 'status' - 'approval_request_id' - 'reviewed_at' - 'reviewed_by' - 'review_note' - 'updated_at' - 'updated_by' - 'row_version') THEN
    RAISE EXCEPTION 'CHECKIN_IMMUTABLE: capture columns cannot change after insert' USING ERRCODE = '42501';
  END IF;
  RETURN NEW;
END$$;

DROP INDEX IF EXISTS app.ix_staff_attendance_checkin_purge;
ALTER TABLE app.staff_attendance_checkin DROP CONSTRAINT IF EXISTS ck_staff_attendance_checkin_photo;
ALTER TABLE app.staff_attendance_checkin ALTER COLUMN photo_file_id SET NOT NULL;
ALTER TABLE app.staff_attendance_checkin DROP COLUMN IF EXISTS photo_purged_at;

DELETE FROM ref.action_catalog WHERE action_code = 'STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE';

COMMIT;
