-- C15 database contract tests for migration 103. Reviewer runs this against the migrated PostgreSQL schema.
DO $$
DECLARE v_status text; v_decision text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='app' AND table_name='promotion_run' AND column_name='undo_until') THEN
        RAISE EXCEPTION 'C15-DB-01: promotion undo deadline is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='app' AND table_name='promotion_run' AND column_name='approved_by') THEN
        RAISE EXCEPTION 'C15-DB-02: approver identity is not persisted';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.promotion_run'::regclass AND conname='ck_promotion_run_approved_actor_required') THEN
        RAISE EXCEPTION 'C15-DB-12: approved runs must persist a distinct approver';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.promotion_run_item'::regclass AND conname='ck_promotion_run_item_target_section') THEN
        RAISE EXCEPTION 'C15-DB-13: promote and detain decisions require a target section';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='promotion_run_item' AND column_name='result_percentage')
       OR NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='promotion_run_item' AND column_name='decision_reason')
       OR NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='app' AND table_name='promotion_run_item' AND column_name='overridden') THEN
        RAISE EXCEPTION 'C15-DB-15: preview result and student override columns are missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='app' AND table_name='promotion_run_item' AND column_name='execution_status') THEN
        RAISE EXCEPTION 'C15-DB-03: per-student execution status is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='app' AND table_name='promotion_run_item' AND column_name='decision_reason') THEN
        RAISE EXCEPTION 'C15-DB-10: per-student override reason is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='app' AND table_name='promotion_run_item' AND column_name='result_percentage') THEN
        RAISE EXCEPTION 'C15-DB-11: per-student result snapshot is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='app' AND table_name='promotion_run_item' AND column_name='new_enrollment_id') THEN
        RAISE EXCEPTION 'C15-DB-04: created enrollment reference is missing';
    END IF;
    SELECT pg_get_constraintdef(oid) INTO v_status FROM pg_constraint
      WHERE conrelid='app.promotion_run'::regclass AND conname='ck_promotion_run_status';
    IF v_status IS NULL OR position('PARTIAL_EXECUTED' IN v_status)=0
       OR position('REVERTED' IN v_status)=0 THEN
        RAISE EXCEPTION 'C15-DB-05: partial and reverted run states are not constrained';
    END IF;
    SELECT pg_get_constraintdef(oid) INTO v_decision FROM pg_constraint
      WHERE conrelid='app.promotion_run_item'::regclass AND conname='ck_promotion_run_item_decision';
    IF v_decision IS NULL OR position('DETAIN' IN v_decision)=0
       OR position('GRADUATE' IN v_decision)=0 THEN
        RAISE EXCEPTION 'C15-DB-06: detained and graduating outcomes are not supported';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
        WHERE conrelid='app.promotion_run'::regclass
          AND conname='ck_promotion_run_approver_separation') THEN
        RAISE EXCEPTION 'C15-DB-09: database must reject self-approval';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
        WHERE conrelid='app.promotion_run_item'::regclass
          AND conname='ck_promotion_run_item_execution_status') THEN
        RAISE EXCEPTION 'C15-DB-07: per-student status domain is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.promotion_run'::regclass AND relrowsecurity AND relforcerowsecurity)
       OR NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='app.promotion_run_item'::regclass AND relrowsecurity AND relforcerowsecurity) THEN
        RAISE EXCEPTION 'C15-DB-14: promotion run and student items must enforce tenant row-level security';
    END IF;
    IF to_regclass('app.student_enrollment') IS NULL
       OR to_regclass('app.promotion_run_item') IS NULL THEN
        RAISE EXCEPTION 'C15-DB-08: promotion must reuse the existing enrollment and run-item tables';
    END IF;
END $$;
