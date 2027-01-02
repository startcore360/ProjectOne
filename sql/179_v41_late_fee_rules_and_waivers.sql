-- 179: late fee rules, and waiving a late fee (batch 4, UD-60, UD-63, PO-T03, PO-T04).
-- WHAT: 1. app.late_fee_rule.retired_on: the day a rule was stopped. A rule is never edited, only stopped.
--       2. app.late_fee_waiver_request: one request to waive the late fee of one instalment. It is the subject of one
--          approval (process LATE_FEE_WAIVER) and covers every fine entry that is on the instalment when it is made.
--       3. app.late_fee_waiver: one row per covered fine entry, as before, now linked to its request.
--       4. The approver roles of a fee concession (70) also get LATE_FEE_WAIVER_APPROVE.
-- WHY:  the nightly job posts one LATE_FEE entry per day, and a waiver row covers one entry, so without a request row the
--       approver would have to approve every day of the fine separately.
-- A fine entry can be waived once, but it can be asked for again after a rejection (TPA-16: reject, then submit again).
-- SAFE: only additions, one index replaced by a partial one. No money row is changed. No rule or waiver could be made
--       before this migration (there was no screen and no API), so there is nothing to convert.
-- Idempotent. Rollback: 179r_v41_late_fee_rules_and_waivers_rollback.sql.
BEGIN;

-- 1. Rules -----------------------------------------------------------------------------------------------------------
ALTER TABLE app.late_fee_rule ADD COLUMN IF NOT EXISTS retired_on date;
COMMENT ON COLUMN app.late_fee_rule.retired_on IS
  'Day the rule was stopped (tenant date). Stopped before effective_from: the rule never counted. Otherwise instalments due under it get no more fines, and never fall back to an older rule [UD-63].';
UPDATE app.late_fee_rule SET retired_on = updated_at::date WHERE status = 'RETIRED' AND retired_on IS NULL;
ALTER TABLE app.late_fee_rule DROP CONSTRAINT IF EXISTS ck_late_fee_rule_retired_on;
ALTER TABLE app.late_fee_rule ADD CONSTRAINT ck_late_fee_rule_retired_on CHECK ((status = 'RETIRED') = (retired_on IS NOT NULL));
CREATE UNIQUE INDEX IF NOT EXISTS uq_late_fee_rule_active_start
  ON app.late_fee_rule (tenant_id, institution_id, effective_from) WHERE status = 'ACTIVE';

-- An instalment keeps the rule of its due date. Changing a rule would change old fines in one night, so it is refused.
CREATE OR REPLACE FUNCTION app.fn_late_fee_rule_guard() RETURNS trigger LANGUAGE plpgsql SET search_path = pg_catalog, app AS $$
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'LATE_FEE_RULE_IMMUTABLE: a late fee rule is stopped, never deleted' USING ERRCODE = '42501';
  END IF;
  IF OLD.status <> 'ACTIVE' OR NEW.status <> 'RETIRED'
     OR (to_jsonb(NEW) - 'status' - 'retired_on' - 'updated_at' - 'updated_by' - 'row_version')
        <> (to_jsonb(OLD) - 'status' - 'retired_on' - 'updated_at' - 'updated_by' - 'row_version') THEN
    RAISE EXCEPTION 'LATE_FEE_RULE_IMMUTABLE: a late fee rule can only be stopped' USING ERRCODE = '55000';
  END IF;
  RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_late_fee_rule_guard ON app.late_fee_rule;
CREATE TRIGGER trg_late_fee_rule_guard BEFORE UPDATE OR DELETE ON app.late_fee_rule
  FOR EACH ROW EXECUTE FUNCTION app.fn_late_fee_rule_guard();

-- 2. One request per instalment and approval ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS app.late_fee_waiver_request (
  tenant_id uuid NOT NULL,
  late_fee_waiver_request_id uuid NOT NULL,
  institution_id uuid NOT NULL,
  student_installment_id uuid NOT NULL,
  reason text NOT NULL,
  requested_by uuid NOT NULL,
  approval_request_id uuid NOT NULL,
  status text NOT NULL DEFAULT 'REQUESTED',
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  updated_by uuid NOT NULL,
  row_version integer NOT NULL DEFAULT 1,
  CONSTRAINT pk_late_fee_waiver_request PRIMARY KEY (tenant_id, late_fee_waiver_request_id),
  CONSTRAINT uq_late_fee_waiver_request_tiid UNIQUE (tenant_id, institution_id, late_fee_waiver_request_id),
  CONSTRAINT fk_late_fee_waiver_request_institution FOREIGN KEY (tenant_id, institution_id)
    REFERENCES app.institution (tenant_id, institution_id) ON DELETE RESTRICT,
  CONSTRAINT fk_late_fee_waiver_request_installment FOREIGN KEY (tenant_id, institution_id, student_installment_id)
    REFERENCES app.student_installment (tenant_id, institution_id, student_installment_id) ON DELETE RESTRICT,
  CONSTRAINT fk_late_fee_waiver_request_requested_by FOREIGN KEY (tenant_id, requested_by)
    REFERENCES app.user_account (tenant_id, user_account_id) ON DELETE RESTRICT,
  CONSTRAINT fk_late_fee_waiver_request_approval FOREIGN KEY (tenant_id, approval_request_id)
    REFERENCES app.approval_request (tenant_id, approval_request_id) ON DELETE RESTRICT,
  CONSTRAINT ck_late_fee_waiver_request_reason CHECK (char_length(btrim(reason)) BETWEEN 1 AND 500),
  CONSTRAINT ck_late_fee_waiver_request_status CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'CANCELLED')),
  CONSTRAINT ck_late_fee_waiver_request_row_version CHECK (row_version >= 1),
  CONSTRAINT ck_late_fee_waiver_request_upd CHECK (updated_at >= created_at)
);
COMMENT ON TABLE app.late_fee_waiver_request IS
  'A request to waive the late fee of one instalment: one approval for all fine entries on it when it was made (rows in late_fee_waiver) [FE-19, UD-60].';
CREATE UNIQUE INDEX IF NOT EXISTS uq_late_fee_waiver_request_waiting
  ON app.late_fee_waiver_request (tenant_id, student_installment_id) WHERE status = 'REQUESTED';
CREATE INDEX IF NOT EXISTS ix_late_fee_waiver_request_institution
  ON app.late_fee_waiver_request (tenant_id, institution_id, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_late_fee_waiver_request_installment
  ON app.late_fee_waiver_request (tenant_id, institution_id, student_installment_id);
CREATE INDEX IF NOT EXISTS ix_late_fee_waiver_request_approval ON app.late_fee_waiver_request (tenant_id, approval_request_id);
CREATE INDEX IF NOT EXISTS ix_late_fee_waiver_request_requested_by ON app.late_fee_waiver_request (tenant_id, requested_by);

DROP TRIGGER IF EXISTS trg_touch ON app.late_fee_waiver_request;
CREATE TRIGGER trg_touch BEFORE UPDATE ON app.late_fee_waiver_request FOR EACH ROW EXECUTE FUNCTION app.fn_touch();
ALTER TABLE app.late_fee_waiver_request ENABLE ROW LEVEL SECURITY;
ALTER TABLE app.late_fee_waiver_request FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS p_tenant ON app.late_fee_waiver_request;
CREATE POLICY p_tenant ON app.late_fee_waiver_request
  USING (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)
  WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
DROP POLICY IF EXISTS p_institution ON app.late_fee_waiver_request;
CREATE POLICY p_institution ON app.late_fee_waiver_request AS RESTRICTIVE
  USING (current_setting('app.institution_scope', true) = 'ALL'
      OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]))
  WITH CHECK (current_setting('app.institution_scope', true) = 'ALL'
      OR institution_id = ANY (string_to_array(NULLIF(current_setting('app.institution_ids', true), ''), ',')::uuid[]));
GRANT SELECT, INSERT, UPDATE ON app.late_fee_waiver_request TO edu_app;
GRANT SELECT ON app.late_fee_waiver_request TO edu_report;

-- 3. The covered fine entries ---------------------------------------------------------------------------------------------
ALTER TABLE app.late_fee_waiver ADD COLUMN IF NOT EXISTS late_fee_waiver_request_id uuid;
COMMENT ON COLUMN app.late_fee_waiver.late_fee_waiver_request_id IS 'The request that covers this fine entry.';
ALTER TABLE app.late_fee_waiver DROP CONSTRAINT IF EXISTS fk_late_fee_waiver_request;
ALTER TABLE app.late_fee_waiver ADD CONSTRAINT fk_late_fee_waiver_request
  FOREIGN KEY (tenant_id, institution_id, late_fee_waiver_request_id)
  REFERENCES app.late_fee_waiver_request (tenant_id, institution_id, late_fee_waiver_request_id) ON DELETE RESTRICT;
CREATE INDEX IF NOT EXISTS ix_late_fee_waiver_request_id ON app.late_fee_waiver (tenant_id, institution_id, late_fee_waiver_request_id);
-- Waived once, asked again after a rejection.
DROP INDEX IF EXISTS app.ux_late_fee_waiver_1;
CREATE UNIQUE INDEX IF NOT EXISTS uq_late_fee_waiver_open_entry
  ON app.late_fee_waiver (tenant_id, late_fee_ledger_entry_id) WHERE status <> 'REJECTED';
CREATE UNIQUE INDEX IF NOT EXISTS uq_ledger_entry_late_fee_waiver_once
  ON app.ledger_entry (tenant_id, late_fee_waiver_id) WHERE entry_type = 'LATE_FEE_WAIVER';

CREATE OR REPLACE FUNCTION app.fn_late_fee_waiver_guard() RETURNS trigger LANGUAGE plpgsql SET search_path = pg_catalog, app AS $$
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'LATE_FEE_WAIVER_IMMUTABLE: waivers are never deleted' USING ERRCODE = '42501';
  END IF;
  IF TG_OP = 'INSERT' THEN
    IF NEW.status <> 'REQUESTED' OR NOT EXISTS (
        SELECT 1 FROM app.late_fee_waiver_request r
          JOIN app.ledger_entry fine ON fine.tenant_id = r.tenant_id AND fine.student_installment_id = r.student_installment_id
         WHERE r.tenant_id = NEW.tenant_id AND r.late_fee_waiver_request_id = NEW.late_fee_waiver_request_id
           AND r.status = 'REQUESTED' AND fine.ledger_entry_id = NEW.late_fee_ledger_entry_id AND fine.entry_type = 'LATE_FEE') THEN
      RAISE EXCEPTION 'LATE_FEE_WAIVER_INVALID: a waiver covers a late fee of the instalment in its request' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
  END IF;
  IF OLD.status <> 'REQUESTED' OR NEW.status NOT IN ('APPROVED', 'REJECTED')
     OR (to_jsonb(NEW) - 'status' - 'updated_at' - 'updated_by' - 'row_version')
        <> (to_jsonb(OLD) - 'status' - 'updated_at' - 'updated_by' - 'row_version') THEN
    RAISE EXCEPTION 'LATE_FEE_WAIVER_TRANSITION_INVALID: only REQUESTED to APPROVED or REJECTED is allowed' USING ERRCODE = '55000';
  END IF;
  IF (NEW.status = 'APPROVED') IS DISTINCT FROM EXISTS (
      SELECT 1 FROM app.ledger_entry credit
        JOIN app.ledger_entry fine ON fine.tenant_id = credit.tenant_id AND fine.ledger_entry_id = NEW.late_fee_ledger_entry_id
       WHERE credit.tenant_id = NEW.tenant_id AND credit.late_fee_waiver_id = NEW.late_fee_waiver_id
         AND credit.entry_type = 'LATE_FEE_WAIVER' AND credit.direction = 'CREDIT' AND credit.amount = fine.amount
         AND credit.student_installment_id = fine.student_installment_id) THEN
    RAISE EXCEPTION 'LATE_FEE_WAIVER_CREDIT_MISMATCH: an approved waiver has one ledger credit of the same amount, a rejected one has none'
      USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_late_fee_waiver_guard ON app.late_fee_waiver;
CREATE TRIGGER trg_late_fee_waiver_guard BEFORE INSERT OR UPDATE OR DELETE ON app.late_fee_waiver
  FOR EACH ROW EXECUTE FUNCTION app.fn_late_fee_waiver_guard();

CREATE OR REPLACE FUNCTION app.fn_late_fee_waiver_request_guard() RETURNS trigger LANGUAGE plpgsql SET search_path = pg_catalog, app AS $$
DECLARE v_lines text := CASE WHEN NEW.status = 'APPROVED' THEN 'APPROVED' ELSE 'REJECTED' END;
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'LATE_FEE_WAIVER_IMMUTABLE: waiver requests are never deleted' USING ERRCODE = '42501';
  END IF;
  IF OLD.status <> 'REQUESTED' OR NEW.status = 'REQUESTED'
     OR (to_jsonb(NEW) - 'status' - 'updated_at' - 'updated_by' - 'row_version')
        <> (to_jsonb(OLD) - 'status' - 'updated_at' - 'updated_by' - 'row_version') THEN
    RAISE EXCEPTION 'LATE_FEE_WAIVER_TRANSITION_INVALID: a decided waiver request cannot change' USING ERRCODE = '55000';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM app.late_fee_waiver w WHERE w.tenant_id = NEW.tenant_id AND w.late_fee_waiver_request_id = NEW.late_fee_waiver_request_id)
     OR EXISTS (SELECT 1 FROM app.late_fee_waiver w WHERE w.tenant_id = NEW.tenant_id
                   AND w.late_fee_waiver_request_id = NEW.late_fee_waiver_request_id AND w.status <> v_lines) THEN
    RAISE EXCEPTION 'LATE_FEE_WAIVER_LINES_OPEN: decide every fine entry of the request first' USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_late_fee_waiver_request_guard ON app.late_fee_waiver_request;
CREATE TRIGGER trg_late_fee_waiver_request_guard BEFORE UPDATE OR DELETE ON app.late_fee_waiver_request
  FOR EACH ROW EXECUTE FUNCTION app.fn_late_fee_waiver_request_guard();
GRANT EXECUTE ON FUNCTION app.fn_late_fee_rule_guard(), app.fn_late_fee_waiver_guard(), app.fn_late_fee_waiver_request_guard() TO edu_app;

-- 4. Same approvers as a fee concession (70). The joins skip roles and actions a reduced test catalogue does not have. ------
WITH wanted (role_code, limited_to) AS (VALUES
    ('MANAGEMENT', 'Own tenant; primary late fee waiver authority under PO-T04'),
    ('GOVERNING_BODY_APPROVER', 'Own tenant; Trustee authority when no active Management assignment exists (PO-T04 / TPA-04)'),
    ('FINANCE_DIRECTOR', 'Own university scope; only when designated by the Management approval roll-down'))
INSERT INTO ref.standard_role_action (standard_role_action_id, role_code, action_code, limited_to)
SELECT (SELECT COALESCE(max(standard_role_action_id), 0) FROM ref.standard_role_action) + row_number() OVER (ORDER BY w.role_code),
       w.role_code, 'LATE_FEE_WAIVER_APPROVE', w.limited_to
  FROM wanted w
  JOIN ref.standard_role r ON r.role_code = w.role_code
  JOIN ref.action_catalog a ON a.action_code = 'LATE_FEE_WAIVER_APPROVE'
 WHERE NOT EXISTS (SELECT 1 FROM ref.standard_role_action s WHERE s.role_code = w.role_code AND s.action_code = 'LATE_FEE_WAIVER_APPROVE');

INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
SELECT rd.tenant_id, gen_random_uuid(), rd.role_definition_id, 'LATE_FEE_WAIVER_APPROVE',
       COALESCE(system_actor.user_account_id, rd.created_by), COALESCE(system_actor.user_account_id, rd.updated_by)
  FROM app.role_definition rd
  JOIN ref.action_catalog a ON a.action_code = 'LATE_FEE_WAIVER_APPROVE'
  LEFT JOIN LATERAL (SELECT ua.user_account_id FROM app.user_account ua
                      WHERE ua.tenant_id = rd.tenant_id AND ua.user_type = 'SYSTEM' ORDER BY ua.created_at LIMIT 1) system_actor ON true
 WHERE rd.role_origin = 'STANDARD' AND rd.role_code IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER', 'FINANCE_DIRECTOR')
   AND NOT EXISTS (SELECT 1 FROM app.role_action ra WHERE ra.tenant_id = rd.tenant_id
                      AND ra.role_definition_id = rd.role_definition_id AND ra.action_code = 'LATE_FEE_WAIVER_APPROVE');

UPDATE ref.approval_chain_step
   SET approver_rule = 'Same as a fee concession: Management first; if absent, active Governing Body Approver (Trustees); otherwise Principal or designated financial approver through V4-PD-01 roll-down (PO-T04)',
       skip_if_role_absent = false
 WHERE process_code = 'LATE_FEE_WAIVER' AND step_no = 1;

COMMIT;
