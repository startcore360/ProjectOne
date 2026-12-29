-- 171: register the LIBRARY_FINE_WAIVER approval process (NB-12).
-- The library sends waiver requests with this process code, but it was never added to ref.approval_process, so every
-- request was refused on fk_approval_request_process_code. Same family as 124 (payroll) and 149 (exam timetable).
-- It works like a fee concession: the same approvers (CONCESSION_APPROVE) and the same bulk and delegation rules.
-- Idempotent. Rollback: 171r_v41_library_fine_waiver_process_rollback.sql.
BEGIN;

INSERT INTO ref.approval_process (process_code, process_name, subject_type, allows_bulk, allows_delegation, source_ref)
VALUES ('LIBRARY_FINE_WAIVER', 'Library fine waiver', 'LIBRARY_FINE_WAIVER', true, true, 'V4.1 PO-T04 (library fine waiver)')
ON CONFLICT (process_code) DO NOTHING;

-- The chain step is added only where the action exists (the isolated test database holds a reduced catalogue).
WITH missing AS (
    SELECT 1
     WHERE EXISTS (SELECT 1 FROM ref.action_catalog a WHERE a.action_code = 'CONCESSION_APPROVE')
       AND NOT EXISTS (SELECT 1 FROM ref.approval_chain_step c WHERE c.process_code = 'LIBRARY_FINE_WAIVER' AND c.step_no = 1)
)
INSERT INTO ref.approval_chain_step (approval_chain_step_id, process_code, step_no, approver_rule, action_code,
                                     is_optional, final_when_days_lte, skip_if_role_absent, forward_only)
SELECT COALESCE((SELECT max(approval_chain_step_id) FROM ref.approval_chain_step), 0) + 1,
       'LIBRARY_FINE_WAIVER', 1,
       'Same as a fee concession: Management first; if absent, active Governing Body Approver (PO-T04)',
       'CONCESSION_APPROVE', false, NULL, false, false
  FROM missing
ON CONFLICT DO NOTHING;

COMMIT;
