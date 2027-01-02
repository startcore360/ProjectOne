-- Rollback for 158: back to the ledger-based balance of migration 69.
BEGIN;
CREATE OR REPLACE FUNCTION app.fn_fee_balance(
    p_tenant_id uuid,
    p_student_profile_id uuid
) RETURNS numeric
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = pg_catalog, app
AS $$
    SELECT COALESCE(SUM(GREATEST(b.signed_balance, 0)), 0)::numeric
      FROM app.student_fee_account a
      JOIN app.v_student_fee_balance b
        ON b.tenant_id = a.tenant_id
       AND b.student_fee_account_id = a.student_fee_account_id
     WHERE a.tenant_id = p_tenant_id
       AND a.student_profile_id = p_student_profile_id
$$;
REVOKE ALL ON FUNCTION app.fn_fee_balance(uuid, uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app.fn_fee_balance(uuid, uuid) TO edu_app, edu_report;
COMMENT ON FUNCTION app.fn_fee_balance(uuid, uuid) IS
    'T8/T7 contract: positive outstanding balance for a student, used by the fail-closed report-card publication gate.';
COMMIT;
