-- Rollback for 157. Rejected notices are archived first so the old status check still holds.
BEGIN;
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_no_self_rejection;
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_rejected_reason;
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_rejection_fields;
UPDATE app.notice_bulletin SET status='ARCHIVED' WHERE status='REJECTED';
ALTER TABLE app.notice_bulletin
 DROP COLUMN IF EXISTS rejected_reason,
 DROP COLUMN IF EXISTS rejected_at,
 DROP COLUMN IF EXISTS rejected_by_user_id;
ALTER TABLE app.notice_bulletin DROP CONSTRAINT IF EXISTS ck_notice_status;
ALTER TABLE app.notice_bulletin ADD CONSTRAINT ck_notice_status
 CHECK(status IN ('DRAFT','PENDING_APPROVAL','PUBLISHED','ARCHIVED'));
COMMIT;
