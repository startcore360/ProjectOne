BEGIN;

-- Payroll (migrations 87, 89, 95) raises approval requests whose process codes were never added to
-- ref.approval_process, so every salary assignment, payroll submit, unlock and bank-account change
-- failed on fk_approval_request_process_code (shown to the user as HTTP 404).
-- One step each. The approver is chosen at runtime by the payroll services and decided with
-- PAYROLL_APPROVE_TOTALS (ApprovalInboxService.resolveApprovalAction). Bulk and delegation are off:
-- PAYROLL_APPROVE_TOTALS is a locked action (migration 20, Decision D).
INSERT INTO ref.approval_process (process_code, process_name, subject_type, allows_bulk, allows_delegation, source_ref)
VALUES
 ('SALARY_CHANGE_SCHOOL',   'Salary change (school)',        'SALARY_CHANGE_REQUEST',     false, false, 'V4.1 C6 payroll (migration 87)'),
 ('SALARY_CHANGE_COLLEGE',  'Salary change (college)',       'SALARY_CHANGE_REQUEST',     false, false, 'V4.1 C6 payroll (migration 87)'),
 ('PAYROLL_RUN_SCHOOL',     'Monthly payroll (school)',      'PAYROLL_RUN',               false, false, 'V4.1 C6 payroll (migration 89)'),
 ('PAYROLL_RUN_COLLEGE',    'Monthly payroll (college)',     'PAYROLL_RUN',               false, false, 'V4.1 C6 payroll (migration 89)'),
 ('PAYROLL_UNLOCK_SCHOOL',  'Unlock payroll month (school)', 'PAYROLL_UNLOCK_REQUEST',    false, false, 'V4.1 C6 payroll (migration 89)'),
 ('PAYROLL_UNLOCK_COLLEGE', 'Unlock payroll month (college)','PAYROLL_UNLOCK_REQUEST',    false, false, 'V4.1 C6 payroll (migration 89)'),
 ('STAFF_BANK_CHANGE',      'Staff payout bank account change', 'STAFF_BANK_ACCOUNT_CHANGE', false, false, 'V4.1 C6 payout bank (migration 95)')
ON CONFLICT (process_code) DO NOTHING;

-- Chain steps are added only where the action exists (the isolated test database holds a reduced catalogue).
WITH steps(process_code, approver_rule) AS (
    VALUES
      ('SALARY_CHANGE_SCHOOL',   'School Principal; Finance Director when the requester is the Principal'),
      ('SALARY_CHANGE_COLLEGE',  'Principal (university: Finance Director); another approver when the requester holds that post'),
      ('PAYROLL_RUN_SCHOOL',     'Institution approver chosen by the payroll workflow; never the person who prepared the run'),
      ('PAYROLL_RUN_COLLEGE',    'Institution approver chosen by the payroll workflow; never the person who prepared the run'),
      ('PAYROLL_UNLOCK_SCHOOL',  'Institution approver chosen by the payroll workflow; never the requester or a payee in that month'),
      ('PAYROLL_UNLOCK_COLLEGE', 'Institution approver chosen by the payroll workflow; never the requester or a payee in that month'),
      ('STAFF_BANK_CHANGE',      'Institution approver chosen by the payout account service; never the requester')
), missing AS (
    SELECT s.* FROM steps s
     WHERE EXISTS (SELECT 1 FROM ref.action_catalog a WHERE a.action_code = 'PAYROLL_APPROVE_TOTALS')
       AND NOT EXISTS (SELECT 1 FROM ref.approval_chain_step c WHERE c.process_code = s.process_code AND c.step_no = 1)
), numbered AS (
    SELECT COALESCE((SELECT max(approval_chain_step_id) FROM ref.approval_chain_step), 0)
           + row_number() OVER (ORDER BY process_code) AS id,
           process_code, approver_rule
      FROM missing
)
INSERT INTO ref.approval_chain_step (approval_chain_step_id, process_code, step_no, approver_rule, action_code,
                                     is_optional, final_when_days_lte, skip_if_role_absent, forward_only)
SELECT id, process_code, 1, approver_rule, 'PAYROLL_APPROVE_TOTALS', false, NULL, false, false
  FROM numbered
ON CONFLICT DO NOTHING;

COMMIT;
