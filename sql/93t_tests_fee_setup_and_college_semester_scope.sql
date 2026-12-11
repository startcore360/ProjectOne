-- C8 database contract tests for migration 93.
DO $$
DECLARE v_def text;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema='app' AND table_name='fee_policy'
           AND column_name='policy_name' AND is_nullable='NO'
    ) THEN
        RAISE EXCEPTION 'C8-DB-01: fee policy display name is required';
    END IF;
    IF to_regclass('app.uq_fee_policy_name_scope') IS NULL THEN
        RAISE EXCEPTION 'C8-DB-02: fee policy names must be unique within tenant/institution';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema='app' AND table_name='fee_structure'
           AND column_name='semester_id'
    ) THEN
        RAISE EXCEPTION 'C8-DB-03: fee structure semester targeting is missing';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname='fk_fee_structure_semester'
           AND conrelid='app.fee_structure'::regclass
    ) THEN
        RAISE EXCEPTION 'C8-DB-04: semester must be institution-scoped';
    END IF;
    SELECT pg_get_constraintdef(oid) INTO v_def
      FROM pg_constraint
     WHERE conname='ck_fee_structure_r1'
       AND conrelid='app.fee_structure'::regclass;
    IF v_def IS NULL OR position('semester_id' IN v_def)=0 THEN
        RAISE EXCEPTION 'C8-DB-05: exactly one school class, program year or semester is required';
    END IF;
    IF to_regclass('app.ledger_entry') IS NULL
       OR to_regclass('app.payment') IS NULL
       OR to_regclass('app.payment_allocation') IS NULL THEN
        RAISE EXCEPTION 'C8-DB-06: C8 must reuse the canonical ledger and payment tables';
    END IF;
END $$;
