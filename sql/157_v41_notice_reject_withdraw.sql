-- 157. QA TC-23 (22 Dec 2026): notices waiting for approval can be rejected or withdrawn.
-- Owner decision 22 Dec: a rejected notice is final (status REJECTED, with the approver's reason);
-- the author writes a new notice. The author may withdraw a waiting notice, which returns it to DRAFT.
-- Additive only: new status value and three nullable columns.
BEGIN;

ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_status;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_status
 CHECK(status IN ('DRAFT','PENDING_APPROVAL','PUBLISHED','ARCHIVED','REJECTED'));

ALTER TABLE app.notice_bulletin
 ADD COLUMN IF NOT EXISTS rejected_by_user_id uuid,
 ADD COLUMN IF NOT EXISTS rejected_at timestamptz,
 ADD COLUMN IF NOT EXISTS rejected_reason text;

-- Who, when and why are recorded together, and only on a rejected notice.
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_rejection_fields;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_rejection_fields
 CHECK((status='REJECTED') = (rejected_by_user_id IS NOT NULL)
   AND (rejected_by_user_id IS NULL) = (rejected_at IS NULL)
   AND (rejected_by_user_id IS NULL) = (rejected_reason IS NULL));

ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_rejected_reason;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_rejected_reason
 CHECK(rejected_reason IS NULL OR char_length(btrim(rejected_reason)) BETWEEN 1 AND 1000);

-- The author cannot reject their own notice (same rule as approval).
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_no_self_rejection;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_no_self_rejection
 CHECK(rejected_by_user_id IS NULL OR rejected_by_user_id <> created_by);

COMMIT;
