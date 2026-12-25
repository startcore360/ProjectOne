BEGIN;
DO $$
BEGIN
    IF to_regclass('app.exam_paper_submission') IS NULL THEN
        RAISE EXCEPTION 'QA_156: app.exam_paper_submission missing';
    END IF;
    -- Row security is on and forced, with both the tenant and the institution policy.
    IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid = 'app.exam_paper_submission'::regclass
                    AND relrowsecurity AND relforcerowsecurity) THEN
        RAISE EXCEPTION 'QA_156: row security must be enabled and forced';
    END IF;
    IF (SELECT count(*) FROM pg_policies WHERE schemaname = 'app' AND tablename = 'exam_paper_submission'
          AND policyname IN ('p_tenant','p_institution')) <> 2 THEN
        RAISE EXCEPTION 'QA_156: tenant and institution policies required';
    END IF;
    -- One live submission per paper and section.
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'app' AND indexname = 'ux_exam_paper_submission_live'
                    AND indexdef LIKE '%SUBMITTED%APPROVED%') THEN
        RAISE EXCEPTION 'QA_156: one-live-submission index missing';
    END IF;
    -- A sent-back paper needs its reason; a decided paper needs its time.
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_exam_paper_submission_reason') THEN
        RAISE EXCEPTION 'QA_156: rejection reason check missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_exam_paper_submission_decided') THEN
        RAISE EXCEPTION 'QA_156: decided-at check missing';
    END IF;
    -- The app may insert and update but never delete the approval trail.
    IF NOT has_table_privilege('edu_app', 'app.exam_paper_submission', 'INSERT')
       OR has_table_privilege('edu_app', 'app.exam_paper_submission', 'DELETE') THEN
        RAISE EXCEPTION 'QA_156: edu_app needs insert/update and no delete';
    END IF;
    -- The school marks chain this table feeds exists: Class Teacher review, then the Principal.
    IF (SELECT count(*) FROM ref.approval_chain_step WHERE process_code = 'MARKS_SCHOOL'
          AND action_code IN ('MARKS_REVIEW_CLASS_TEACHER','MARKS_APPROVE_PRINCIPAL')) <> 2 THEN
        RAISE EXCEPTION 'QA_156: MARKS_SCHOOL chain must be Class Teacher then Principal';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM ref.notification_template WHERE trigger_code = 'GRADING_SCHEME_CHANGED') THEN
        RAISE EXCEPTION 'QA_156: GRADING_SCHEME_CHANGED notification missing';
    END IF;
END $$;
ROLLBACK;
