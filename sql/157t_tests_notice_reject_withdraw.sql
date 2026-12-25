-- Tests for 157 (TC-23). Structural checks only; behaviour is covered by the backend tests.
BEGIN;
DO $$
DECLARE def text;
BEGIN
    SELECT pg_get_constraintdef(oid) INTO def FROM pg_constraint
     WHERE conrelid='app.notice_bulletin'::regclass AND conname='ck_notice_status';
    IF def IS NULL OR def NOT LIKE '%REJECTED%' THEN
        RAISE EXCEPTION 'QA_157: notice status must allow REJECTED';
    END IF;

    IF (SELECT count(*) FROM information_schema.columns
         WHERE table_schema='app' AND table_name='notice_bulletin'
           AND column_name IN ('rejected_by_user_id','rejected_at','rejected_reason')) <> 3 THEN
        RAISE EXCEPTION 'QA_157: rejection columns missing';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.notice_bulletin'::regclass AND conname='ck_notice_rejection_fields') THEN
        RAISE EXCEPTION 'QA_157: rejection fields check missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.notice_bulletin'::regclass AND conname='ck_notice_no_self_rejection') THEN
        RAISE EXCEPTION 'QA_157: self-rejection check missing';
    END IF;
END $$;
ROLLBACK;
