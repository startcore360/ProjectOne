-- RT-04 database contract tests for migration 158.
DO $$
DECLARE v_def text;
BEGIN
    IF to_regprocedure('app.fn_fee_balance(uuid,uuid)') IS NULL THEN
        RAISE EXCEPTION 'RT04-DB-01: app.fn_fee_balance(uuid,uuid) is missing';
    END IF;
    SELECT pg_get_functiondef('app.fn_fee_balance(uuid,uuid)'::regprocedure) INTO v_def;
    IF position('v_installment_net_due' IN v_def) = 0 THEN
        RAISE EXCEPTION 'RT04-DB-02: fee balance must use the instalment net due (billed + late fee - concessions)';
    END IF;
    IF position('''UNPAID''' IN v_def) = 0 OR position('current_date' IN v_def) = 0 THEN
        RAISE EXCEPTION 'RT04-DB-03: only UNPAID instalments past their due date count (OD-51, 22 Dec 2026)';
    END IF;
    IF position('SECURITY DEFINER' IN upper(v_def)) > 0 THEN
        RAISE EXCEPTION 'RT04-DB-04: fee balance must stay SECURITY INVOKER so RLS applies';
    END IF;
    IF NOT has_function_privilege('edu_app', 'app.fn_fee_balance(uuid,uuid)', 'EXECUTE') THEN
        RAISE EXCEPTION 'RT04-DB-05: edu_app must be able to call fn_fee_balance';
    END IF;
END $$;
