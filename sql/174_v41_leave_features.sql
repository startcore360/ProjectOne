-- 174: leave features (batch 3, UD-52, UD-53 and cancelling leave).
-- WHAT: 1. app.leave_request.loss_of_pay_confirm_required: this approved leave has unpaid days that HR still has to confirm.
--       2. app.leave_request.cancel_reason: why a leave was cancelled.
--       3. app.staff_leave_rule: one row per institution with the staff leave switch "count the off days in between".
--       4. app.fn_student_leave_undo_attendance: puts the register back when an approved student leave is cancelled.
-- WHY:  UD-52 moves the confirmation of unpaid days from the approver to HR, after approval, and payroll waits for it.
--       UD-53 adds the rule for off days between two leave days (staff only, off by default, new requests only).
-- SAFE: only additions. Every existing leave keeps loss_of_pay_confirm_required = false, so old approved leave never waits
--       for HR and never stops a payroll, whether or not it was confirmed. No row of an existing table is changed.
-- Idempotent. Rollback: 174r_v41_leave_features_rollback.sql.
BEGIN;

-- 1. Unpaid days that wait for HR. Only the final approval (from now on) sets this to true.
ALTER TABLE app.leave_request ADD COLUMN IF NOT EXISTS loss_of_pay_confirm_required boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN app.leave_request.loss_of_pay_confirm_required IS
  'True when leave approved after migration 174 has unpaid days that HR must confirm (loss_of_pay_confirmed_at) before payroll [UD-52].';
CREATE INDEX IF NOT EXISTS ix_leave_request_unpaid_to_confirm ON app.leave_request (tenant_id, institution_id, start_date)
  WHERE loss_of_pay_confirm_required AND loss_of_pay_confirmed_at IS NULL AND status = 'APPROVED';

-- 2. Why the leave was cancelled. NULL on leave cancelled before 174 and on student leave cancelled by the student.
ALTER TABLE app.leave_request ADD COLUMN IF NOT EXISTS cancel_reason text;
ALTER TABLE app.leave_request DROP CONSTRAINT IF EXISTS ck_leave_request_cancel_reason;
ALTER TABLE app.leave_request ADD CONSTRAINT ck_leave_request_cancel_reason
  CHECK (cancel_reason IS NULL OR (status = 'CANCELLED' AND char_length(btrim(cancel_reason)) BETWEEN 1 AND 500));
COMMENT ON COLUMN app.leave_request.cancel_reason IS 'The reason written by the person who cancelled the leave.';

-- 3. Staff leave rules of one institution. No row = the switch is off.
CREATE TABLE IF NOT EXISTS app.staff_leave_rule (
  tenant_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  count_days_between boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  updated_by uuid NOT NULL,
  row_version integer NOT NULL DEFAULT 1,
  CONSTRAINT pk_staff_leave_rule PRIMARY KEY (tenant_id, institution_id),
  CONSTRAINT fk_staff_leave_rule_institution FOREIGN KEY (tenant_id, institution_id)
    REFERENCES app.institution (tenant_id, institution_id) ON DELETE RESTRICT,
  CONSTRAINT ck_staff_leave_rule_row_version CHECK (row_version >= 1),
  CONSTRAINT ck_staff_leave_rule_upd CHECK (updated_at >= created_at)
);
COMMENT ON TABLE app.staff_leave_rule IS 'Staff leave rules that belong to the whole institution, not to one leave type [UD-53].';
COMMENT ON COLUMN app.staff_leave_rule.count_days_between IS
  'True: weekly off days and holidays between two working days of one leave request also count as leave. Read when the request is made.';
DROP TRIGGER IF EXISTS trg_touch ON app.staff_leave_rule;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.staff_leave_rule FOR EACH ROW EXECUTE FUNCTION app.fn_touch();
ALTER TABLE app.staff_leave_rule ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.staff_leave_rule FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.staff_leave_rule;
CREATE POLICY p_tenant ON app.staff_leave_rule
  USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
  WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
DROP POLICY IF EXISTS p_institution ON app.staff_leave_rule;
CREATE POLICY p_institution ON app.staff_leave_rule AS RESTRICTIVE
  USING (current_setting('app.institution_scope', true) = 'ALL'
      OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
  WITH CHECK (current_setting('app.institution_scope', true) = 'ALL'
      OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));
GRANT SELECT, INSERT, UPDATE ON app.staff_leave_rule TO edu_app;
GRANT SELECT ON app.staff_leave_rule TO edu_report;

-- 4. The opposite of fn_student_leave_apply_attendance (164). Registers of a locked term are left as they are.
CREATE OR REPLACE FUNCTION app.fn_student_leave_undo_attendance(p_tenant uuid, p_leave_request uuid, p_actor uuid)
RETURNS integer LANGUAGE plpgsql SECURITY INVOKER SET search_path = pg_catalog, app AS $$
DECLARE v_count integer;
BEGIN
  UPDATE app.attendance_entry ae
     SET status = COALESCE(ae.status_before_leave_adjustment, 'ABSENT'), status_before_leave_adjustment = NULL,
         recorded_via = 'MANUAL', leave_request_id = NULL, updated_by = p_actor
    FROM app.leave_request lr, app.attendance_session s
   WHERE lr.tenant_id = p_tenant AND lr.leave_request_id = p_leave_request
     AND lr.status = 'CANCELLED' AND lr.for_enrollment_id IS NOT NULL
     AND ae.tenant_id = lr.tenant_id AND ae.leave_request_id = lr.leave_request_id AND ae.status = 'ON_APPROVED_LEAVE'
     AND s.tenant_id = ae.tenant_id AND s.institution_id = ae.institution_id
     AND s.attendance_session_id = ae.attendance_session_id
     AND NOT app.fn_attendance_scope_is_term_locked(s.tenant_id, s.institution_id, s.section_id, s.subject_group_id);
  GET DIAGNOSTICS v_count = ROW_COUNT;
  RETURN v_count;
END $$;
GRANT EXECUTE ON FUNCTION app.fn_student_leave_undo_attendance(uuid, uuid, uuid) TO edu_app;

COMMIT;
