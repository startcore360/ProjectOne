BEGIN;
DO $$
DECLARE v_def text;
BEGIN
    -- A publication names exactly one of a legacy exam or an exam cycle.
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                    WHERE table_schema='app' AND table_name='result_publication' AND column_name='exam_cycle_id') THEN
        RAISE EXCEPTION 'RESULT_CYCLE-01: result_publication.exam_cycle_id is missing';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_schema='app' AND table_name='result_publication' AND column_name='exam_id' AND is_nullable='NO') THEN
        RAISE EXCEPTION 'RESULT_CYCLE-02: exam_id must be optional so an exam cycle can be published';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.result_publication'::regclass
                    AND conname='ck_result_publication_one_subject'
                    AND pg_get_constraintdef(oid) LIKE '%num_nonnulls(exam_id, exam_cycle_id) = 1%') THEN
        RAISE EXCEPTION 'RESULT_CYCLE-03: exactly-one-of exam / exam cycle check is missing';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='app.result_publication'::regclass
                    AND conname='fk_result_publication_exam_cycle' AND contype='f') THEN
        RAISE EXCEPTION 'RESULT_CYCLE-04: exam cycle foreign key is missing';
    END IF;

    -- One live publication per exam cycle + section (D5 ALREADY_PUBLISHED), and the legacy rule kept.
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='ux_result_publication_cycle'
                    AND indexdef LIKE '%UNIQUE%exam_cycle_id, section_id%NULLS NOT DISTINCT%PUBLISHED%') THEN
        RAISE EXCEPTION 'RESULT_CYCLE-05: one live publication per exam cycle and section is not enforced';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='app' AND indexname='ux_result_publication_1'
                    AND indexdef LIKE '%UNIQUE%exam_id, section_id%NULLS NOT DISTINCT%exam_id IS NOT NULL%') THEN
        RAISE EXCEPTION 'RESULT_CYCLE-06: legacy one-live-publication rule must remain, limited to legacy rows';
    END IF;

    -- Insert gate: exam-cycle branch added, legacy branch and publisher-mode rule kept.
    SELECT pg_get_functiondef('app.fn_publish_gate()'::regprocedure) INTO v_def;
    IF position('exam_mark' IN v_def) = 0 OR position('marks_submission' IN v_def) = 0
       OR position('RESULT_NOT_APPROVED' IN v_def) = 0 OR position('WRONG_PUBLISHER_FOR_MODE' IN v_def) = 0
       OR position('has no marks yet for a paper' IN v_def) = 0 THEN
        RAISE EXCEPTION 'RESULT_CYCLE-07: publish gate must cover exam cycles and keep legacy and publisher checks';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid='app.result_publication'::regclass
                    AND tgname='trg_rule_1' AND NOT tgisinternal) THEN
        RAISE EXCEPTION 'RESULT_CYCLE-08: publish gate trigger is not bound';
    END IF;

    -- Report-card gate: student's own papers, fee hold kept.
    SELECT pg_get_functiondef('app.fn_publish_gate(uuid,uuid)'::regprocedure) INTO v_def;
    IF position('em.student_profile_id = v_student_id' IN v_def) = 0
       OR position('PUBLISH_GATE_BLOCKED_MODERATION' IN v_def) = 0
       OR position('PUBLISH_GATE_BLOCKED_FEE_DUES' IN v_def) = 0
       OR position('PUBLISH_GATE_BLOCKED_FEE_BALANCE_UNAVAILABLE' IN v_def) = 0 THEN
        RAISE EXCEPTION 'RESULT_CYCLE-09: report-card gate must check the student''s own papers and keep the fee hold';
    END IF;
END $$;
ROLLBACK;
