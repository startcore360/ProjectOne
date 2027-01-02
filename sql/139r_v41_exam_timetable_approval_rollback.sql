-- Rollback of 139. Any cycle waiting for approval goes back to DRAFT first.
BEGIN;
UPDATE app.exam_cycle SET status='DRAFT' WHERE status='PENDING_APPROVAL';
ALTER TABLE app.exam_cycle DROP CONSTRAINT IF EXISTS ck_exam_cycle_pending_has_request;
ALTER TABLE app.exam_cycle DROP CONSTRAINT IF EXISTS ck_exam_cycle_status;
ALTER TABLE app.exam_cycle ADD CONSTRAINT ck_exam_cycle_status
  CHECK (status IN ('DRAFT','SCHEDULED','IN_PROGRESS','COMPLETED','CANCELLED'));
ALTER TABLE app.exam_cycle DROP COLUMN IF EXISTS approval_request_id;
COMMIT;
