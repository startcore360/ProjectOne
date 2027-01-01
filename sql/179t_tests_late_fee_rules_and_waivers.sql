-- 179: rules can only be stopped; a waiver is one approval, one credit per fine entry, once. Leaves no rows.
\set ON_ERROR_STOP on
BEGIN;
DO $$
BEGIN
  IF (SELECT count(*) FROM pg_policies WHERE schemaname = 'app' AND tablename = 'late_fee_waiver_request' AND policyname IN ('p_tenant', 'p_institution')) <> 2
     OR NOT (SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE oid = 'app.late_fee_waiver_request'::regclass) THEN
    RAISE EXCEPTION '179t-01: tenant and institution row security must be forced';
  END IF;
  IF has_table_privilege('edu_app', 'app.late_fee_waiver_request', 'DELETE') OR NOT has_table_privilege('edu_app', 'app.late_fee_waiver_request', 'INSERT') THEN
    RAISE EXCEPTION '179t-02: edu_app adds and decides requests, it never deletes them';
  END IF;
  IF EXISTS (SELECT 1 FROM ref.standard_role_action c JOIN ref.action_catalog a ON a.action_code = 'LATE_FEE_WAIVER_APPROVE'
              WHERE c.action_code = 'CONCESSION_APPROVE' AND NOT EXISTS (SELECT 1 FROM ref.standard_role_action w
                    WHERE w.role_code = c.role_code AND w.action_code = 'LATE_FEE_WAIVER_APPROVE')) THEN
    RAISE EXCEPTION '179t-03: every role that approves concessions must be able to approve late fee waivers';
  END IF;
END $$;
-- The short fixture has no parents: only the three guards run, not the foreign keys. All of it is rolled back.
SET LOCAL session_replication_role = replica;
CREATE TEMP TABLE t179 ON COMMIT DROP AS SELECT gen_random_uuid() AS t, gen_random_uuid() AS i, gen_random_uuid() AS a, gen_random_uuid() AS y,
  gen_random_uuid() AS acc, gen_random_uuid() AS inst, gen_random_uuid() AS inst2, gen_random_uuid() AS e1, gen_random_uuid() AS e2, gen_random_uuid() AS other,
  gen_random_uuid() AS req, gen_random_uuid() AS req2, gen_random_uuid() AS w1, gen_random_uuid() AS w2, gen_random_uuid() AS rule;
INSERT INTO app.tenant_local (tenant_id, tenant_type) SELECT t, 'STANDALONE_SCHOOL' FROM t179;
INSERT INTO app.student_installment (tenant_id, student_installment_id, institution_id, student_fee_account_id, fee_assignment_id, installment_no, due_date, billed_amount, status, created_by, updated_by)
  SELECT t, x.id, i, acc, gen_random_uuid(), 1, '2026-12-01', 1000, 'UNPAID', a, a FROM t179, LATERAL (VALUES (inst), (inst2)) x(id);
INSERT INTO app.ledger_entry (tenant_id, ledger_entry_id, institution_id, student_fee_account_id, academic_session_id, financial_year, posting_date, entry_type, direction, amount, student_installment_id, created_by, updated_by)
  SELECT t, x.id, i, acc, y, 2026, x.d, 'LATE_FEE', 'DEBIT', 10, x.si, a, a
    FROM t179, LATERAL (VALUES (e1, date '2026-12-02', inst), (e2, date '2026-12-03', inst), (other, date '2026-12-02', inst2)) x(id, d, si);
INSERT INTO app.late_fee_waiver_request (tenant_id, late_fee_waiver_request_id, institution_id, student_installment_id, reason, requested_by, approval_request_id, created_by, updated_by)
  SELECT t, req, i, inst, 'Hospital stay', a, gen_random_uuid(), a, a FROM t179;
INSERT INTO app.late_fee_rule (tenant_id, late_fee_rule_id, institution_id, calculation_mode, amount_or_percent, effective_from, created_by, updated_by)
  SELECT t, rule, i, 'FLAT_DAILY', 10, '2026-12-01', a, a FROM t179;

ALTER TABLE app.late_fee_rule ENABLE ALWAYS TRIGGER trg_late_fee_rule_guard;
ALTER TABLE app.late_fee_waiver ENABLE ALWAYS TRIGGER trg_late_fee_waiver_guard;
ALTER TABLE app.late_fee_waiver_request ENABLE ALWAYS TRIGGER trg_late_fee_waiver_request_guard;
CREATE PROCEDURE pg_temp.refused(p_sql text, p_error text, p_test text) LANGUAGE plpgsql AS $$
BEGIN
  EXECUTE p_sql;
  RAISE EXCEPTION '% was not refused', p_test USING ERRCODE = 'P0004';
EXCEPTION WHEN assert_failure THEN RAISE;
  WHEN others THEN IF position(p_error IN SQLERRM) = 0 THEN RAISE EXCEPTION '%: %', p_test, SQLERRM; END IF;
END $$;
CALL pg_temp.refused('UPDATE app.late_fee_rule SET amount_or_percent = 20 WHERE late_fee_rule_id = (SELECT rule FROM t179)', 'LATE_FEE_RULE_IMMUTABLE', '179t-04 change a rule');
CALL pg_temp.refused('DELETE FROM app.late_fee_rule WHERE late_fee_rule_id = (SELECT rule FROM t179)', 'LATE_FEE_RULE_IMMUTABLE', '179t-05 delete a rule');
CALL pg_temp.refused('UPDATE app.late_fee_rule SET status = ''RETIRED'' WHERE late_fee_rule_id = (SELECT rule FROM t179)', 'ck_late_fee_rule_retired_on', '179t-06 stop without a day');
UPDATE app.late_fee_rule SET status = 'RETIRED', retired_on = '2026-12-05' WHERE late_fee_rule_id = (SELECT rule FROM t179);
CALL pg_temp.refused('UPDATE app.late_fee_rule SET status = ''ACTIVE'', retired_on = NULL WHERE late_fee_rule_id = (SELECT rule FROM t179)', 'LATE_FEE_RULE_IMMUTABLE', '179t-07 start a stopped rule again');

CALL pg_temp.refused('INSERT INTO app.late_fee_waiver (tenant_id, late_fee_waiver_id, institution_id, late_fee_ledger_entry_id, late_fee_waiver_request_id, reason, requested_by, created_by, updated_by) SELECT t, gen_random_uuid(), i, other, req, ''x'', a, a, a FROM t179',
  'LATE_FEE_WAIVER_INVALID', '179t-08 a fine of another instalment');
INSERT INTO app.late_fee_waiver (tenant_id, late_fee_waiver_id, institution_id, late_fee_ledger_entry_id, late_fee_waiver_request_id, reason, requested_by, approval_request_id, created_by, updated_by)
  SELECT t, x.w, i, x.e, req, 'Hospital stay', a, gen_random_uuid(), a, a FROM t179, LATERAL (VALUES (w1, e1), (w2, e2)) x(w, e);
CALL pg_temp.refused('UPDATE app.late_fee_waiver SET status = ''APPROVED'' WHERE late_fee_waiver_id = (SELECT w1 FROM t179)', 'LATE_FEE_WAIVER_CREDIT_MISMATCH', '179t-09 approve without a credit');
INSERT INTO app.ledger_entry (tenant_id, ledger_entry_id, institution_id, student_fee_account_id, academic_session_id, financial_year, posting_date, entry_type, direction, amount, student_installment_id, late_fee_waiver_id, created_by, updated_by)
  SELECT t, gen_random_uuid(), i, acc, y, 2026, '2026-12-04', 'LATE_FEE_WAIVER', 'CREDIT', 10, inst, w1, a, a FROM t179;
CALL pg_temp.refused('UPDATE app.late_fee_waiver SET status = ''REJECTED'' WHERE late_fee_waiver_id = (SELECT w1 FROM t179)', 'LATE_FEE_WAIVER_CREDIT_MISMATCH', '179t-10 reject after the credit');
UPDATE app.late_fee_waiver SET status = 'APPROVED' WHERE late_fee_waiver_id = (SELECT w1 FROM t179);
CALL pg_temp.refused('UPDATE app.late_fee_waiver_request SET status = ''APPROVED'' WHERE late_fee_waiver_request_id = (SELECT req FROM t179)', 'LATE_FEE_WAIVER_LINES_OPEN', '179t-11 decide with an open line');
CALL pg_temp.refused('INSERT INTO app.late_fee_waiver_request (tenant_id, late_fee_waiver_request_id, institution_id, student_installment_id, reason, requested_by, approval_request_id, created_by, updated_by) SELECT t, req2, i, inst, ''again'', a, gen_random_uuid(), a, a FROM t179',
  'uq_late_fee_waiver_request_waiting', '179t-12 two waiting requests');
INSERT INTO app.ledger_entry (tenant_id, ledger_entry_id, institution_id, student_fee_account_id, academic_session_id, financial_year, posting_date, entry_type, direction, amount, student_installment_id, late_fee_waiver_id, created_by, updated_by)
  SELECT t, gen_random_uuid(), i, acc, y, 2026, '2026-12-04', 'LATE_FEE_WAIVER', 'CREDIT', 10, inst, w2, a, a FROM t179;
UPDATE app.late_fee_waiver SET status = 'APPROVED' WHERE late_fee_waiver_id = (SELECT w2 FROM t179);
UPDATE app.late_fee_waiver_request SET status = 'APPROVED' WHERE late_fee_waiver_request_id = (SELECT req FROM t179);
DO $$
BEGIN
  IF (SELECT net_due FROM app.v_installment_net_due d, t179 WHERE d.tenant_id = t AND d.student_installment_id = inst) <> 1000 THEN
    RAISE EXCEPTION '179t-13: the waived fine must leave the amount to pay';
  END IF;
END $$;
ROLLBACK;
