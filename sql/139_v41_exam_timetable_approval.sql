-- 139: exam timetable approval for a STANDALONE SCHOOL (decision TPA-16, records chain: Vice Principal, else Principal).
-- An exam cycle can now wait for approval (PENDING_APPROVAL) and is SCHEDULED only after approval.
-- Nothing changes for other tenant types: they never set PENDING_APPROVAL, so their cycles behave as before.
BEGIN;
ALTER TABLE app.exam_cycle ADD COLUMN IF NOT EXISTS approval_request_id uuid;
ALTER TABLE app.exam_cycle DROP CONSTRAINT IF EXISTS ck_exam_cycle_status;
ALTER TABLE app.exam_cycle ADD CONSTRAINT ck_exam_cycle_status
  CHECK (status IN ('DRAFT','PENDING_APPROVAL','SCHEDULED','IN_PROGRESS','COMPLETED','CANCELLED'));
ALTER TABLE app.exam_cycle DROP CONSTRAINT IF EXISTS ck_exam_cycle_pending_has_request;
ALTER TABLE app.exam_cycle ADD CONSTRAINT ck_exam_cycle_pending_has_request
  CHECK (status <> 'PENDING_APPROVAL' OR approval_request_id IS NOT NULL);
COMMIT;
