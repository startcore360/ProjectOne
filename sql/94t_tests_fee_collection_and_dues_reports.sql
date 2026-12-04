-- C8 database contract tests for migration 94.
DO $$
DECLARE v_def text;
BEGIN
    IF to_regclass('app.v_fee_collection_detail') IS NULL
       OR to_regclass('app.v_fee_dues_detail') IS NULL THEN
        RAISE EXCEPTION 'C8-DB-07: collection and dues reporting projections are required';
    END IF;
    SELECT pg_get_viewdef('app.v_fee_collection_detail'::regclass, true) INTO v_def;
    IF position('payment_allocation' IN v_def)=0
       OR position('payment' IN v_def)=0
       OR position('student_installment' IN v_def)=0 THEN
        RAISE EXCEPTION 'C8-DB-08: collection report must derive from paid canonical allocations';
    END IF;
    IF position('ledger_entry' IN v_def)>0 THEN
        RAISE EXCEPTION 'C8-DB-09: collection report must not duplicate ledger postings';
    END IF;
    SELECT pg_get_viewdef('app.v_fee_dues_detail'::regclass, true) INTO v_def;
    IF position('v_fee_invoice' IN v_def)=0
       OR position('outstanding_amount' IN v_def)=0 THEN
        RAISE EXCEPTION 'C8-DB-10: dues report must derive from canonical invoice balances';
    END IF;
    IF to_regclass('app.ix_payment_paid_report') IS NULL
       OR to_regclass('app.ix_student_installment_due_report') IS NULL THEN
        RAISE EXCEPTION 'C8-DB-11: report query indexes are missing';
    END IF;
    IF to_regclass('app.ledger_entry') IS NULL
       OR to_regclass('app.receipt') IS NULL THEN
        RAISE EXCEPTION 'C8-DB-12: existing ledger and receipt stores must remain canonical';
    END IF;
END $$;
