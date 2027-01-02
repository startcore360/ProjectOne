-- Tests for 160 (FN-10). Structure, plus the guard function on a fake row (no data needed).
BEGIN;
DO $$
BEGIN
    IF (SELECT count(*) FROM information_schema.columns
         WHERE table_schema='app' AND table_name='report_card'
           AND column_name IN ('withdrawn_at','withdrawn_by_user_id','withdrawn_reason')) <> 3 THEN
        RAISE EXCEPTION 'QA_160: withdrawal columns missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.report_card'::regclass AND conname='ck_report_card_withdrawn_fields') THEN
        RAISE EXCEPTION 'QA_160: withdrawal fields check missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.report_card'::regclass AND conname='ck_report_card_withdrawn_reason') THEN
        RAISE EXCEPTION 'QA_160: withdrawal reason check missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid='app.report_card'::regclass
                    AND tgname='trg_report_card_withdraw_guard' AND NOT tgisinternal) THEN
        RAISE EXCEPTION 'QA_160: withdraw guard trigger missing';
    END IF;
END $$;

-- The guard refuses PUBLISHED -> DRAFT without a new withdrawal, and allows it with one.
CREATE TEMP TABLE t160 (status text, withdrawn_at timestamptz);
CREATE TRIGGER t160_guard BEFORE UPDATE OF status ON t160 FOR EACH ROW EXECUTE FUNCTION app.fn_report_card_withdraw_guard();
INSERT INTO t160 VALUES ('PUBLISHED', NULL);
DO $$
BEGIN
    BEGIN
        UPDATE t160 SET status='DRAFT';
        RAISE EXCEPTION 'QA_160: unpublish without a withdrawal record was allowed';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    UPDATE t160 SET status='DRAFT', withdrawn_at=now();
    IF (SELECT status FROM t160) <> 'DRAFT' THEN RAISE EXCEPTION 'QA_160: withdrawal with a record was refused'; END IF;
END $$;
ROLLBACK;
