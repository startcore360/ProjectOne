-- 149: register the EXAM_TIMETABLE approval process.
-- Migration 139 and ExaminationService.submitForApproval raise approval requests with process_code EXAM_TIMETABLE
-- (subject EXAM_CYCLE), but the process was never added to ref.approval_process. Every "Send for approval" on an
-- exam timetable therefore failed on fk_approval_request_process_code (shown to the user as "We couldn't find that
-- record", HTTP 404). Same family as migration 124 (payroll).
-- The approver is chosen at runtime by StandaloneSchoolApprovals (Vice Principal, else Principal, Management when
-- the Principal asks) and decided with EXAM_SCHEDULE_APPROVE (ApprovalInboxService.resolveApprovalAction).
BEGIN;

INSERT INTO ref.approval_process (process_code, process_name, subject_type, allows_bulk, allows_delegation, source_ref)
VALUES ('EXAM_TIMETABLE', 'Exam timetable (standalone school)', 'EXAM_CYCLE', false, false, 'V4.1 TPA-16 (migration 139)')
ON CONFLICT (process_code) DO NOTHING;

-- The chain step is added only where the action exists (the isolated test database holds a reduced catalogue).
WITH missing AS (
    SELECT 1
     WHERE EXISTS (SELECT 1 FROM ref.action_catalog a WHERE a.action_code = 'EXAM_SCHEDULE_APPROVE')
       AND NOT EXISTS (SELECT 1 FROM ref.approval_chain_step c WHERE c.process_code = 'EXAM_TIMETABLE' AND c.step_no = 1)
)
INSERT INTO ref.approval_chain_step (approval_chain_step_id, process_code, step_no, approver_rule, action_code,
                                     is_optional, final_when_days_lte, skip_if_role_absent, forward_only)
SELECT COALESCE((SELECT max(approval_chain_step_id) FROM ref.approval_chain_step), 0) + 1,
       'EXAM_TIMETABLE', 1,
       'Vice Principal; Principal when there is no Vice Principal; Management when the Principal asks',
       'EXAM_SCHEDULE_APPROVE', false, NULL, false, false
  FROM missing
ON CONFLICT DO NOTHING;

COMMIT;
