BEGIN;

-- RT-04 (UAT retest 22 Dec): class report cards showed "Fees due: None" for students with two overdue
-- instalments, and the fee hold never triggered.
--
-- Cause: fn_fee_balance (migration 69) summed the fee ledger (DEBIT - CREDIT). Assigning fees creates
-- app.student_installment rows but never posts a DEBIT (charge) to app.ledger_entry; only payments post
-- CREDITs. The ledger balance was therefore never above zero and every student looked paid up.
--
-- Decision (user, 22 Dec 2026, OD-51 for report cards): "fees due" means UNPAID instalments whose due
-- date has passed, at their net due (billed + late fee - scholarship/concession/waiver, the same figure
-- a payment must match, K-045). Instalments not yet due do not hold a report card.
--
-- Deliberate deviation: 69t check T8-DB-07 expects this function to read v_student_fee_balance. That
-- view cannot be right until fee assignment posts charges to the ledger (not built). 69t runs before
-- this migration in run_all.sh, so it still passes there. Revisit when ledger charges are posted.
--
-- Callers (unchanged): the report-card publish gate (migrations 68/119/155) and ReportCardService.
CREATE OR REPLACE FUNCTION app.fn_fee_balance(
    p_tenant_id uuid,
    p_student_profile_id uuid
) RETURNS numeric
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = pg_catalog, app
AS $$
    SELECT COALESCE(SUM(GREATEST(n.net_due, 0)), 0)::numeric
      FROM app.student_fee_account a
      JOIN app.v_installment_net_due n
        ON n.tenant_id = a.tenant_id
       AND n.student_fee_account_id = a.student_fee_account_id
     WHERE a.tenant_id = p_tenant_id
       AND a.student_profile_id = p_student_profile_id
       AND n.status = 'UNPAID'
       AND n.due_date < current_date
$$;

REVOKE ALL ON FUNCTION app.fn_fee_balance(uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app.fn_fee_balance(uuid, uuid) TO edu_app, edu_report;

COMMENT ON FUNCTION app.fn_fee_balance(uuid, uuid) IS
    'Overdue fees owed by a student: net due of UNPAID instalments past their due date (OD-51 decision 22 Dec 2026, migration 158). Used by the fail-closed report-card publication gate.';

COMMIT;
