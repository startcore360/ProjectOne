-- Rollback of 179. Refuses to run once a rule or a waiver exists: a fine that was waived must stay explained.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.late_fee_waiver_request) OR EXISTS (SELECT 1 FROM app.late_fee_waiver)
     OR EXISTS (SELECT 1 FROM app.late_fee_rule) THEN
    RAISE EXCEPTION '179r: late fee rules or waivers are in use; this migration cannot be rolled back';
  END IF;
END $$;
DROP TRIGGER IF EXISTS trg_late_fee_rule_guard ON app.late_fee_rule;
DROP TRIGGER IF EXISTS trg_late_fee_waiver_guard ON app.late_fee_waiver;
DROP INDEX IF EXISTS app.uq_ledger_entry_late_fee_waiver_once;
DROP INDEX IF EXISTS app.uq_late_fee_waiver_open_entry;
CREATE UNIQUE INDEX IF NOT EXISTS ux_late_fee_waiver_1 ON app.late_fee_waiver (tenant_id, late_fee_ledger_entry_id);
ALTER TABLE app.late_fee_waiver DROP COLUMN IF EXISTS late_fee_waiver_request_id;
DROP TABLE IF EXISTS app.late_fee_waiver_request;
DROP FUNCTION IF EXISTS app.fn_late_fee_rule_guard();
DROP FUNCTION IF EXISTS app.fn_late_fee_waiver_guard();
DROP FUNCTION IF EXISTS app.fn_late_fee_waiver_request_guard();
DROP INDEX IF EXISTS app.uq_late_fee_rule_active_start;
ALTER TABLE app.late_fee_rule DROP CONSTRAINT IF EXISTS ck_late_fee_rule_retired_on;
ALTER TABLE app.late_fee_rule DROP COLUMN IF EXISTS retired_on;
-- Management and the Governing Body Approver of a standalone school or college had this right before (138, 163).
DELETE FROM app.role_action ra USING app.role_definition rd, app.tenant_local t
 WHERE rd.tenant_id = ra.tenant_id AND rd.role_definition_id = ra.role_definition_id AND t.tenant_id = ra.tenant_id
   AND ra.action_code = 'LATE_FEE_WAIVER_APPROVE' AND rd.role_origin = 'STANDARD'
   AND (rd.role_code = 'FINANCE_DIRECTOR' OR (rd.role_code IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER')
        AND t.tenant_type NOT IN ('STANDALONE_SCHOOL', 'STANDALONE_COLLEGE')));
DELETE FROM ref.standard_role_action
 WHERE action_code = 'LATE_FEE_WAIVER_APPROVE' AND role_code IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER', 'FINANCE_DIRECTOR');
UPDATE ref.approval_chain_step SET approver_rule = 'Principal' WHERE process_code = 'LATE_FEE_WAIVER' AND step_no = 1;
COMMIT;
