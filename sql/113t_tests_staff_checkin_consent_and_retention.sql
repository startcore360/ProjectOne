BEGIN;

-- Tests for 113_v41_staff_checkin_consent_and_retention.sql. Self-contained fixtures (tenant A and
-- tenant B); everything is rolled back at the end.
INSERT INTO app.tenant_local (tenant_id, tenant_type) VALUES
    ('c7800000-0000-0000-0000-00000000a000', 'STANDALONE_COLLEGE'),
    ('c7800000-0000-0000-0000-00000000b000', 'STANDALONE_COLLEGE');

INSERT INTO app.institution (tenant_id, institution_id, institution_type, institution_code, institution_name, created_by, updated_by) VALUES
    ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a201', 'COLLEGE', 'C78A', 'Retention College A', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa'),
    ('c7800000-0000-0000-0000-00000000b000', 'c7800000-0000-0000-0000-00000000b201', 'COLLEGE', 'C78B', 'Retention College B', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');

INSERT INTO app.user_account (tenant_id, user_account_id, user_type, display_name, created_by, updated_by) VALUES
    ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a101', 'STAFF', 'Retention Staff A', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa'),
    ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a102', 'STAFF', 'Retention Officer A', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa'),
    ('c7800000-0000-0000-0000-00000000b000', 'c7800000-0000-0000-0000-00000000b101', 'STAFF', 'Retention Staff B', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa');

-- Geofence with the default 180-day retention.
INSERT INTO app.institution_attendance_location (tenant_id, institution_attendance_location_id, institution_id, latitude, longitude, created_by, updated_by)
VALUES ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a501', 'c7800000-0000-0000-0000-00000000a201', 12.9716, 77.5946,
        'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101');

INSERT INTO app.file_object (tenant_id, file_id, institution_id, purpose, storage_key, original_filename, content_type, size_bytes, sha256, uploaded_by, created_by, updated_by)
SELECT 'c7800000-0000-0000-0000-00000000a000', ('c7800000-0000-0000-0000-00000000a3' || lpad(n::text, 2, '0'))::uuid, 'c7800000-0000-0000-0000-00000000a201',
       'STAFF_ATTENDANCE_SELFIE', 'checkin/a3' || n || '.jpg', 'a3' || n || '.jpg', 'image/jpeg', 1024, repeat('0', 64),
       'c7800000-0000-0000-0000-00000000a101', '00000000-0000-0000-0000-0000000000aa', '00000000-0000-0000-0000-0000000000aa'
  FROM generate_series(1, 9) AS n;

-- a401 PRESENT, 200 days old (purgeable)       a402 PROVISIONAL, 200 days old (never purged)
-- a403 PRESENT, 2 days old (inside retention)    a404 REJECTED, 200 days old (purge under legal hold)
-- a405 CHECK_IN_ONLY, 200 days old (never purged)
INSERT INTO app.staff_attendance_checkin (
    tenant_id, staff_attendance_checkin_id, institution_id, staff_user_id, photo_file_id, captured_at, attendance_date,
    latitude, longitude, gps_accuracy_meters, distance_from_institution_m, liveness_confidence,
    status, reviewed_at, reviewed_by, created_by, updated_by
) VALUES
    ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a401', 'c7800000-0000-0000-0000-00000000a201', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a301', now() - interval '200 days', DATE '2026-01-01',
     12.9716, 77.5946, 12.5, 30.0, 0.98, 'PRESENT', NULL, NULL, 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101'),
    ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a402', 'c7800000-0000-0000-0000-00000000a201', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a302', now() - interval '200 days', DATE '2026-01-02',
     12.9716, 77.5946, 12.5, 30.0, 0.20, 'PROVISIONAL', NULL, NULL, 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101'),
    ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a403', 'c7800000-0000-0000-0000-00000000a201', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a303', now() - interval '2 days', DATE '2026-01-03',
     12.9716, 77.5946, 12.5, 30.0, 0.98, 'PRESENT', NULL, NULL, 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101'),
    ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a404', 'c7800000-0000-0000-0000-00000000a201', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a304', now() - interval '200 days', DATE '2026-01-04',
     12.9716, 77.5946, 12.5, 30.0, 0.20, 'REJECTED', now() - interval '199 days', 'c7800000-0000-0000-0000-00000000a102', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101'),
    ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a405', 'c7800000-0000-0000-0000-00000000a201', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a305', now() - interval '200 days', DATE '2026-01-05',
     12.9716, 77.5946, 12.5, 30.0, 0.20, 'CHECK_IN_ONLY', NULL, NULL, 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101');

-- ---------------------------------------------------------------- consent
INSERT INTO app.staff_checkin_consent (tenant_id, staff_checkin_consent_id, staff_user_id, institution_id, consent_text_version, created_by, updated_by)
VALUES ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a601', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a201',
        'staff-checkin-consent-v2', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101');

DO $$
BEGIN
    -- One consent per staff member, institution and text version.
    BEGIN
        INSERT INTO app.staff_checkin_consent (tenant_id, staff_checkin_consent_id, staff_user_id, institution_id, consent_text_version, created_by, updated_by)
        VALUES ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a602', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a201',
                'staff-checkin-consent-v2', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101');
        RAISE EXCEPTION 'CONSENT_UNIQUE_GAP: a second consent for the same version was accepted';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    -- Consent is never edited.
    BEGIN
        UPDATE app.staff_checkin_consent SET consent_text_version = 'staff-checkin-consent-v9'
         WHERE staff_checkin_consent_id = 'c7800000-0000-0000-0000-00000000a601';
        RAISE EXCEPTION 'CONSENT_IMMUTABLE_GAP: a recorded consent was edited';
    EXCEPTION WHEN OTHERS THEN
        IF SQLERRM NOT LIKE 'CONSENT_IMMUTABLE:%' THEN RAISE; END IF;
    END;
    -- The application role may only read and add consent rows.
    IF has_table_privilege('edu_app', 'app.staff_checkin_consent', 'UPDATE')
       OR has_table_privilege('edu_app', 'app.staff_checkin_consent', 'DELETE')
       OR NOT has_table_privilege('edu_app', 'app.staff_checkin_consent', 'INSERT') THEN
        RAISE EXCEPTION 'CONSENT_PRIVILEGE_GAP: edu_app must have SELECT/INSERT only on app.staff_checkin_consent';
    END IF;
    -- A new text version is a new row.
    INSERT INTO app.staff_checkin_consent (tenant_id, staff_checkin_consent_id, staff_user_id, institution_id, consent_text_version, created_by, updated_by)
    VALUES ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a603', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a201',
            'staff-checkin-consent-v3', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101');
END $$;

INSERT INTO app.staff_checkin_consent (tenant_id, staff_checkin_consent_id, staff_user_id, institution_id, consent_text_version, created_by, updated_by)
VALUES ('c7800000-0000-0000-0000-00000000b000', 'c7800000-0000-0000-0000-00000000b601', 'c7800000-0000-0000-0000-00000000b101', 'c7800000-0000-0000-0000-00000000b201',
        'staff-checkin-consent-v2', 'c7800000-0000-0000-0000-00000000b101', 'c7800000-0000-0000-0000-00000000b101');

SET ROLE edu_app;
SELECT set_config('app.tenant_id', 'c7800000-0000-0000-0000-00000000a000', false);
SELECT set_config('app.institution_scope', 'ALL', false);
DO $$
DECLARE v_count integer;
BEGIN
    SELECT count(*) INTO v_count FROM app.staff_checkin_consent;
    IF v_count <> 2 THEN
        RAISE EXCEPTION 'RLS_TENANT_ISOLATION: expected 2 consent rows visible to tenant A, got %', v_count;
    END IF;
END $$;
SELECT set_config('app.tenant_id', '', false);
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM app.staff_checkin_consent) THEN
        RAISE EXCEPTION 'RLS_FAIL_CLOSED: consent rows visible with no tenant context';
    END IF;
END $$;
RESET ROLE;

-- ---------------------------------------------------------------- photo column rules
DO $$
BEGIN
    -- A new check-in must still carry its selfie.
    BEGIN
        INSERT INTO app.staff_attendance_checkin (
            tenant_id, staff_attendance_checkin_id, institution_id, staff_user_id, photo_file_id, attendance_date,
            latitude, longitude, gps_accuracy_meters, distance_from_institution_m, liveness_confidence, status, created_by, updated_by
        ) VALUES (
            'c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a409', 'c7800000-0000-0000-0000-00000000a201', 'c7800000-0000-0000-0000-00000000a101', NULL, DATE '2026-01-09',
            12.9716, 77.5946, 12.5, 30.0, 0.98, 'PRESENT', 'c7800000-0000-0000-0000-00000000a101', 'c7800000-0000-0000-0000-00000000a101');
        RAISE EXCEPTION 'PHOTO_REQUIRED_GAP: a check-in without a selfie was accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
END $$;

-- ---------------------------------------------------------------- purge transition
-- Allowed: a decided (PRESENT) row past retention, photo -> NULL with photo_purged_at.
UPDATE app.staff_attendance_checkin SET photo_file_id = NULL, photo_purged_at = now(), updated_by = 'c7800000-0000-0000-0000-00000000a102'
 WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a401';
DO $$
DECLARE v_photo uuid; v_purged timestamptz; v_status text; v_date date;
BEGIN
    SELECT photo_file_id, photo_purged_at, status, attendance_date INTO v_photo, v_purged, v_status, v_date
      FROM app.staff_attendance_checkin WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a401';
    IF v_photo IS NOT NULL OR v_purged IS NULL OR v_status <> 'PRESENT' OR v_date <> DATE '2026-01-01' THEN
        RAISE EXCEPTION 'PURGE_GAP: the purge did not clear only the photo (photo=%, purged=%, status=%)', v_photo, v_purged, v_status;
    END IF;
END $$;

CREATE FUNCTION pg_temp.expect_refused(p_sql text, p_prefix text) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    BEGIN
        EXECUTE p_sql;
    EXCEPTION WHEN OTHERS THEN
        IF SQLERRM LIKE p_prefix || '%' THEN RETURN; END IF;
        RAISE EXCEPTION 'UNEXPECTED_ERROR for [%]: %', p_sql, SQLERRM;
    END;
    RAISE EXCEPTION 'GUARD_GAP: accepted [%] (expected %)', p_sql, p_prefix;
END $$;

-- Never a PROVISIONAL or unresolved CHECK_IN_ONLY record's photo.
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_file_id = NULL, photo_purged_at = now() WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a402'$q$, 'CHECKIN_PURGE_REFUSED');
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_file_id = NULL, photo_purged_at = now() WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a405'$q$, 'CHECKIN_PURGE_REFUSED');
-- Never inside the retention period.
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_file_id = NULL, photo_purged_at = now() WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a403'$q$, 'CHECKIN_PURGE_REFUSED');
-- Nothing else may change with a purge (here: the status).
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_file_id = NULL, photo_purged_at = now(), status = 'REJECTED', reviewed_at = now(), reviewed_by = 'c7800000-0000-0000-0000-00000000a102' WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a403'$q$, 'CHECKIN_PURGE_REFUSED');
-- The photo is never swapped, half-purged or restored.
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_file_id = 'c7800000-0000-0000-0000-00000000a309' WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a403'$q$, 'CHECKIN_IMMUTABLE');
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_purged_at = now() WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a403'$q$, 'CHECKIN_IMMUTABLE');
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_file_id = 'c7800000-0000-0000-0000-00000000a301', photo_purged_at = NULL WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a401'$q$, 'CHECKIN_IMMUTABLE');
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_purged_at = now() - interval '1 day' WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a401'$q$, 'CHECKIN_IMMUTABLE');
-- Every other capture column is still write-once, and delete is still refused.
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET latitude = 0 WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a403'$q$, 'CHECKIN_IMMUTABLE');
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET captured_at = now() WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a401'$q$, 'CHECKIN_IMMUTABLE');
SELECT pg_temp.expect_refused($q$DELETE FROM app.staff_attendance_checkin WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a401'$q$, 'CHECKIN_IMMUTABLE');

-- Legal hold: an active STAFF hold (by user or staff profile id) or INSTITUTION hold blocks the purge; a released one does not.
INSERT INTO app.legal_hold (tenant_id, legal_hold_id, subject_kind, subject_id, reason, placed_by, created_by, updated_by)
VALUES ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a701', 'STAFF', 'c7800000-0000-0000-0000-00000000a101', 'Employment dispute',
        'c7800000-0000-0000-0000-00000000a102', 'c7800000-0000-0000-0000-00000000a102', 'c7800000-0000-0000-0000-00000000a102');
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_file_id = NULL, photo_purged_at = now() WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a404'$q$, 'LEGAL_HOLD');
UPDATE app.legal_hold SET released_at = now(), released_by = 'c7800000-0000-0000-0000-00000000a102'
 WHERE legal_hold_id = 'c7800000-0000-0000-0000-00000000a701';
INSERT INTO app.legal_hold (tenant_id, legal_hold_id, subject_kind, subject_id, reason, placed_by, created_by, updated_by)
VALUES ('c7800000-0000-0000-0000-00000000a000', 'c7800000-0000-0000-0000-00000000a702', 'INSTITUTION', 'c7800000-0000-0000-0000-00000000a201', 'Inspection',
        'c7800000-0000-0000-0000-00000000a102', 'c7800000-0000-0000-0000-00000000a102', 'c7800000-0000-0000-0000-00000000a102');
SELECT pg_temp.expect_refused($q$UPDATE app.staff_attendance_checkin SET photo_file_id = NULL, photo_purged_at = now() WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a404'$q$, 'LEGAL_HOLD');
UPDATE app.legal_hold SET released_at = now(), released_by = 'c7800000-0000-0000-0000-00000000a102'
 WHERE legal_hold_id = 'c7800000-0000-0000-0000-00000000a702';
UPDATE app.staff_attendance_checkin SET photo_file_id = NULL, photo_purged_at = now()
 WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a404';

-- Review columns still change as before (76): the purge rule did not freeze them.
UPDATE app.staff_attendance_checkin SET status = 'REJECTED', reviewed_at = now(), reviewed_by = 'c7800000-0000-0000-0000-00000000a102', review_note = 'Not on campus'
 WHERE staff_attendance_checkin_id = 'c7800000-0000-0000-0000-00000000a402';

-- ---------------------------------------------------------------- purge audit action
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM ref.action_catalog WHERE action_code = 'STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE') THEN
        RAISE EXCEPTION 'ACTION_GAP: STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE missing from ref.action_catalog';
    END IF;
    IF EXISTS (SELECT 1 FROM ref.standard_role_action WHERE action_code = 'STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE')
       OR EXISTS (SELECT 1 FROM app.role_action WHERE action_code = 'STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE') THEN
        RAISE EXCEPTION 'GRANT_LEAK: the retention purge action is held by a role; only the system job performs it';
    END IF;
END $$;

ROLLBACK;
