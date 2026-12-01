BEGIN;

-- V4.1 — Staff self-attendance check-in: server-side consent and photo retention purge.
-- Follows 76_v41_staff_attendance_checkin.sql (committed; never edited in place).
--
-- 1. app.staff_checkin_consent: one row per staff member, institution and consent text version,
--    recorded before any photo or location is collected. app.staff_reference_photo already has
--    consent columns, but its photo_file_id is NOT NULL (it is an enrolment photo, which this
--    feature does not collect), so it cannot hold a consent given before any photo exists.
-- 2. app.staff_attendance_checkin.photo_purged_at + a relaxed photo_file_id: the retention job
--    clears the selfie link once the institution's retention_days has passed. The attendance
--    record itself (date, status, location facts, review trail) is kept.
-- 3. app.fn_checkin_capture_guard gains exactly one new allowed transition - the purge - and
--    nothing else: photo_file_id -> NULL together with photo_purged_at NULL -> a time, on a decided
--    (PRESENT / REJECTED) row, past retention, with no active legal hold, status and review
--    columns unchanged. Every other capture-column change is still refused.
-- 4. ref.action_catalog STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE: the action the purge is audited
--    under (app.audit_outbox.action_code has an FK to the catalogue). It is granted to no role:
--    only the system retention job performs it.

-- ---------------------------------------------------------------- 1. consent
CREATE TABLE IF NOT EXISTS app.staff_checkin_consent (
    tenant_id uuid NOT NULL,
    staff_checkin_consent_id uuid NOT NULL,
    staff_user_id uuid NOT NULL,
    institution_id uuid NOT NULL,
    consent_text_version text NOT NULL,
    consented_at timestamptz NOT NULL DEFAULT now(),
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    updated_by uuid NOT NULL,
    row_version integer NOT NULL DEFAULT 1,
    CONSTRAINT pk_staff_checkin_consent PRIMARY KEY (tenant_id, staff_checkin_consent_id),
    CONSTRAINT ck_staff_checkin_consent_version CHECK (char_length(consent_text_version) BETWEEN 1 AND 60),
    CONSTRAINT ck_staff_checkin_consent_row_version CHECK (row_version >= 1),
    CONSTRAINT ck_staff_checkin_consent_upd CHECK (updated_at >= created_at),
    CONSTRAINT uq_staff_checkin_consent_tid UNIQUE (tenant_id, staff_checkin_consent_id),
    CONSTRAINT uq_staff_checkin_consent_version UNIQUE (tenant_id, staff_user_id, institution_id, consent_text_version)
);
DO $fk$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'app.staff_checkin_consent'::regclass AND conname = 'fk_staff_checkin_consent_tenant_id') THEN
        ALTER TABLE app.staff_checkin_consent
            ADD CONSTRAINT fk_staff_checkin_consent_tenant_id FOREIGN KEY (tenant_id) REFERENCES app.tenant_local (tenant_id) ON DELETE RESTRICT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'app.staff_checkin_consent'::regclass AND conname = 'fk_staff_checkin_consent_staff_user_id') THEN
        ALTER TABLE app.staff_checkin_consent
            ADD CONSTRAINT fk_staff_checkin_consent_staff_user_id FOREIGN KEY (tenant_id, staff_user_id) REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'app.staff_checkin_consent'::regclass AND conname = 'fk_staff_checkin_consent_institution_id') THEN
        ALTER TABLE app.staff_checkin_consent
            ADD CONSTRAINT fk_staff_checkin_consent_institution_id FOREIGN KEY (tenant_id, institution_id) REFERENCES app.institution (tenant_id, institution_id) ON DELETE RESTRICT;
    END IF;
END $fk$;
CREATE INDEX IF NOT EXISTS ix_staff_checkin_consent_institution ON app.staff_checkin_consent (tenant_id, institution_id);

-- Consent is evidence: written once, never edited. A new consent text version is a new row.
CREATE OR REPLACE FUNCTION app.fn_checkin_consent_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'CONSENT_IMMUTABLE: a recorded consent is never edited; record a new version instead' USING ERRCODE = '42501';
END$$;
DROP TRIGGER IF EXISTS trg_consent_guard ON app.staff_checkin_consent;
CREATE TRIGGER trg_consent_guard BEFORE UPDATE ON app.staff_checkin_consent FOR EACH ROW EXECUTE FUNCTION app.fn_checkin_consent_guard();
ALTER TABLE app.staff_checkin_consent ENABLE ROW LEVEL SECURITY; ALTER TABLE app.staff_checkin_consent FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_checkin_consent;
CREATE POLICY p_tenant ON app.staff_checkin_consent USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid) WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
DROP POLICY IF EXISTS p_institution ON app.staff_checkin_consent;
CREATE POLICY p_institution ON app.staff_checkin_consent AS RESTRICTIVE USING (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL' OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[])) WITH CHECK (institution_id IS NULL OR current_setting('app.institution_scope', true) = 'ALL' OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));
-- Append-only for the application: no UPDATE / DELETE privilege at all.
REVOKE UPDATE, DELETE ON app.staff_checkin_consent FROM edu_app;
GRANT SELECT, INSERT ON app.staff_checkin_consent TO edu_app;
GRANT SELECT ON app.staff_checkin_consent TO edu_report;
COMMENT ON TABLE app.staff_checkin_consent IS 'Consent a staff member gave (per institution and consent text version) before staff self-check-in collects their photo and location. Append-only (fn_checkin_consent_guard).';

-- ---------------------------------------------------------------- 2. purge columns
ALTER TABLE app.staff_attendance_checkin ADD COLUMN IF NOT EXISTS photo_purged_at timestamptz;
ALTER TABLE app.staff_attendance_checkin ALTER COLUMN photo_file_id DROP NOT NULL;
DO $ck$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'app.staff_attendance_checkin'::regclass AND conname = 'ck_staff_attendance_checkin_photo') THEN
        -- A row has its selfie, or records when the selfie was purged - never neither, never both.
        ALTER TABLE app.staff_attendance_checkin ADD CONSTRAINT ck_staff_attendance_checkin_photo
            CHECK ((photo_file_id IS NULL) = (photo_purged_at IS NOT NULL));
    END IF;
END $ck$;
CREATE INDEX IF NOT EXISTS ix_staff_attendance_checkin_purge
    ON app.staff_attendance_checkin (tenant_id, institution_id, captured_at) WHERE photo_file_id IS NOT NULL;
COMMENT ON COLUMN app.staff_attendance_checkin.photo_purged_at IS 'When the retention job deleted the selfie (photo_file_id is then NULL). NULL while the selfie is kept.';

-- ---------------------------------------------------------------- 3. capture guard
CREATE OR REPLACE FUNCTION app.fn_checkin_capture_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_retention integer;
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'CHECKIN_IMMUTABLE: delete refused' USING ERRCODE = '42501';
  END IF;
  IF NEW.photo_file_id IS DISTINCT FROM OLD.photo_file_id OR NEW.photo_purged_at IS DISTINCT FROM OLD.photo_purged_at THEN
    -- The only change to the photo columns ever allowed: the retention purge.
    IF NOT (OLD.photo_file_id IS NOT NULL AND NEW.photo_file_id IS NULL
            AND OLD.photo_purged_at IS NULL AND NEW.photo_purged_at IS NOT NULL) THEN
      RAISE EXCEPTION 'CHECKIN_IMMUTABLE: the photo can only be removed by the retention purge' USING ERRCODE = '42501';
    END IF;
    IF OLD.status NOT IN ('PRESENT', 'REJECTED')
       OR NEW.status IS DISTINCT FROM OLD.status
       OR NEW.approval_request_id IS DISTINCT FROM OLD.approval_request_id
       OR NEW.reviewed_at IS DISTINCT FROM OLD.reviewed_at
       OR NEW.reviewed_by IS DISTINCT FROM OLD.reviewed_by
       OR NEW.review_note IS DISTINCT FROM OLD.review_note THEN
      RAISE EXCEPTION 'CHECKIN_PURGE_REFUSED: only a decided check-in''s photo may be purged, and nothing else may change with it' USING ERRCODE = '42501';
    END IF;
    SELECT l.retention_days INTO v_retention FROM app.institution_attendance_location l
     WHERE l.tenant_id = OLD.tenant_id AND l.institution_id = OLD.institution_id;
    IF v_retention IS NULL OR OLD.captured_at > now() - make_interval(days => v_retention) THEN
      RAISE EXCEPTION 'CHECKIN_PURGE_REFUSED: the retention period has not passed' USING ERRCODE = '42501';
    END IF;
    IF EXISTS (SELECT 1 FROM app.legal_hold h
                WHERE h.tenant_id = OLD.tenant_id AND h.released_at IS NULL
                  AND ((h.subject_kind = 'STAFF' AND (h.subject_id = OLD.staff_user_id
                          OR h.subject_id IN (SELECT sp.staff_profile_id FROM app.staff_profile sp
                                               WHERE sp.tenant_id = OLD.tenant_id AND sp.user_account_id = OLD.staff_user_id)))
                    OR (h.subject_kind = 'INSTITUTION' AND h.subject_id = OLD.institution_id)
                    OR (h.subject_kind = 'TENANT' AND h.subject_id = OLD.tenant_id))) THEN
      RAISE EXCEPTION 'LEGAL_HOLD: purge blocked' USING ERRCODE = '23514';
    END IF;
  END IF;
  IF (to_jsonb(NEW) - 'photo_file_id' - 'photo_purged_at' - 'status' - 'approval_request_id' - 'reviewed_at' - 'reviewed_by' - 'review_note' - 'updated_at' - 'updated_by' - 'row_version')
     <> (to_jsonb(OLD) - 'photo_file_id' - 'photo_purged_at' - 'status' - 'approval_request_id' - 'reviewed_at' - 'reviewed_by' - 'review_note' - 'updated_at' - 'updated_by' - 'row_version') THEN
    RAISE EXCEPTION 'CHECKIN_IMMUTABLE: capture columns cannot change after insert' USING ERRCODE = '42501';
  END IF;
  RETURN NEW;
END$$;

-- ---------------------------------------------------------------- 4. audit action for the purge
INSERT INTO ref.action_catalog (action_code, action_no, module_name, phase, description, is_approval_action, sensitive_class, changed_in)
SELECT 'STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE', COALESCE(max(action_no), 0) + 1, 'Attendance', 1,
       'Delete a staff check-in selfie once the institution''s retention period has passed (system retention job only)',
       false, NULL, 'V4.1'
  FROM ref.action_catalog
ON CONFLICT (action_code) DO NOTHING;

COMMIT;
