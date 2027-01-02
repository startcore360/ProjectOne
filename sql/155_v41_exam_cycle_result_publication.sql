BEGIN;

-- BLK-09 (QA retest 22 Dec): a Principal had no way to publish exam results.
--
-- Two result models exist side by side:
--   * D4/D5 bundle: app.exam + app.marks_submission + app.result_publication (D5 publishResults).
--   * T7 (migrations 68/119): app.exam_cycle + app.exam_schedule + app.exam_mark + app.report_card.
-- The marks screens write app.exam_mark, so the D4 publish gate (which reads marks_submission) could
-- never pass. Decision (user, 22 Dec): keep the yearly report card AND publish each exam separately
-- through D5 publishResults. This migration:
--   1. lets app.result_publication name an exam cycle instead of a legacy exam (exactly one of the two);
--   2. extends the D4 publish gate trigger with the exam-cycle rules (marks in scope all APPROVED,
--      at least one approved, every paper in scope has marks) - the legacy branch is unchanged;
--   3. narrows the report-card gate to the student's OWN papers: before, one mark sent back in any
--      class blocked every report card of the term. The fee-dues hold is unchanged.

-- 1. exam-cycle publication ------------------------------------------------------------------------
ALTER TABLE app.result_publication ADD COLUMN IF NOT EXISTS exam_cycle_id uuid;
ALTER TABLE app.result_publication ALTER COLUMN exam_id DROP NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_result_publication_exam_cycle') THEN
        ALTER TABLE app.result_publication ADD CONSTRAINT fk_result_publication_exam_cycle
            FOREIGN KEY (tenant_id, exam_cycle_id) REFERENCES app.exam_cycle(tenant_id, exam_cycle_id) ON DELETE RESTRICT;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_result_publication_one_subject') THEN
        ALTER TABLE app.result_publication ADD CONSTRAINT ck_result_publication_one_subject
            CHECK (num_nonnulls(exam_id, exam_cycle_id) = 1);
    END IF;
END $$;

COMMENT ON COLUMN app.result_publication.exam_cycle_id IS
    'Exam cycle (T7 marks model) being published; exactly one of exam_id / exam_cycle_id is set (BLK-09, migration 155).';

-- The old "one live publication per exam + section" index treats NULL exam_id as equal, so it would
-- let only one exam-cycle publication exist per section. Rebuild it for legacy rows only and add the
-- same rule for exam cycles (D5 ALREADY_PUBLISHED).
DROP INDEX IF EXISTS app.ux_result_publication_1;
CREATE UNIQUE INDEX ux_result_publication_1 ON app.result_publication (tenant_id, exam_id, section_id) NULLS NOT DISTINCT
    WHERE status = 'PUBLISHED' AND exam_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_result_publication_cycle ON app.result_publication (tenant_id, exam_cycle_id, section_id) NULLS NOT DISTINCT
    WHERE status = 'PUBLISHED' AND exam_cycle_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_result_publication_exam_cycle_id ON app.result_publication (tenant_id, exam_cycle_id);

-- 2. publish gate trigger (D4 K-038 + exam-cycle branch) -------------------------------------------
CREATE OR REPLACE FUNCTION app.fn_publish_gate() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_type text; v_ext boolean; v_under boolean;
        v_cycle_institution uuid; v_cycle_session uuid; v_section_class uuid; v_section_semester uuid;
BEGIN
  IF NEW.exam_cycle_id IS NOT NULL THEN
    SELECT ec.institution_id, ec.academic_session_id INTO v_cycle_institution, v_cycle_session
      FROM app.exam_cycle ec WHERE ec.tenant_id = NEW.tenant_id AND ec.exam_cycle_id = NEW.exam_cycle_id;
    IF v_cycle_institution IS DISTINCT FROM NEW.institution_id THEN
      RAISE EXCEPTION 'REFERENCE_NOT_FOUND: exam cycle is not in this institution' USING ERRCODE = '23503';
    END IF;
    IF NEW.section_id IS NOT NULL THEN
      SELECT s.class_id, s.semester_id INTO v_section_class, v_section_semester
        FROM app.section s WHERE s.tenant_id = NEW.tenant_id AND s.institution_id = NEW.institution_id
         AND s.section_id = NEW.section_id;
    END IF;
    -- Papers in scope: the whole cycle, or only the papers of the section's class (school) / semester (college).
    -- Marks in scope: on those papers, and (with a section) only for students enrolled in that section.
    IF EXISTS (
        SELECT 1 FROM app.exam_schedule es
          JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
          JOIN app.exam_mark em ON em.tenant_id = es.tenant_id AND em.exam_schedule_id = es.exam_schedule_id
         WHERE es.tenant_id = NEW.tenant_id AND es.exam_cycle_id = NEW.exam_cycle_id
           AND (NEW.section_id IS NULL OR co.class_id = v_section_class OR co.semester_id = v_section_semester)
           AND (NEW.section_id IS NULL OR EXISTS (
                 SELECT 1 FROM app.student_enrollment e
                  WHERE e.tenant_id = em.tenant_id AND e.student_profile_id = em.student_profile_id
                    AND e.section_id = NEW.section_id AND e.academic_session_id = v_cycle_session))
           AND em.status <> 'APPROVED') THEN
      RAISE EXCEPTION 'RESULT_NOT_APPROVED: every mark must be approved before publishing [AP-16]' USING ERRCODE = '55000';
    END IF;
    -- Every active student of a paper's class (or semester) must have a mark on it (absent counts),
    -- so a published result is never silently missing a subject for a child.
    IF EXISTS (
        SELECT 1 FROM app.exam_schedule es
          JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
          JOIN app.section s ON s.tenant_id = co.tenant_id AND s.institution_id = co.institution_id
           AND (s.class_id = co.class_id OR s.semester_id = co.semester_id)
          JOIN app.student_enrollment e ON e.tenant_id = s.tenant_id AND e.institution_id = s.institution_id
           AND e.section_id = s.section_id AND e.academic_session_id = v_cycle_session
           AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
          JOIN app.student_profile sp ON sp.tenant_id = e.tenant_id AND sp.institution_id = e.institution_id
           AND sp.student_profile_id = e.student_profile_id AND sp.status = 'ACTIVE'
         WHERE es.tenant_id = NEW.tenant_id AND es.exam_cycle_id = NEW.exam_cycle_id
           AND (NEW.section_id IS NULL OR s.section_id = NEW.section_id)
           AND NOT EXISTS (SELECT 1 FROM app.exam_mark em
                            WHERE em.tenant_id = es.tenant_id AND em.exam_schedule_id = es.exam_schedule_id
                              AND em.student_profile_id = e.student_profile_id)) THEN
      RAISE EXCEPTION 'RESULT_NOT_APPROVED: a student has no marks yet for a paper in this exam [AP-16]' USING ERRCODE = '55000';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM app.exam_schedule es
          JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
          JOIN app.exam_mark em ON em.tenant_id = es.tenant_id AND em.exam_schedule_id = es.exam_schedule_id
         WHERE es.tenant_id = NEW.tenant_id AND es.exam_cycle_id = NEW.exam_cycle_id
           AND (NEW.section_id IS NULL OR co.class_id = v_section_class OR co.semester_id = v_section_semester)
           AND em.status = 'APPROVED') THEN
      RAISE EXCEPTION 'RESULT_NOT_APPROVED: nothing approved to publish' USING ERRCODE = '55000';
    END IF;
  ELSE
    IF EXISTS (SELECT 1 FROM app.marks_submission m WHERE m.tenant_id = NEW.tenant_id AND m.exam_id = NEW.exam_id
                 AND (NEW.section_id IS NULL OR m.section_id = NEW.section_id)
                 AND m.status NOT IN ('PRINCIPAL_APPROVED','REJECTED','WITHDRAWN','PUBLISHED')) THEN
      RAISE EXCEPTION 'RESULT_NOT_APPROVED: publish only after final approval [AP-16]' USING ERRCODE = '55000';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM app.marks_submission m WHERE m.tenant_id = NEW.tenant_id AND m.exam_id = NEW.exam_id
                 AND (NEW.section_id IS NULL OR m.section_id = NEW.section_id) AND m.status = 'PRINCIPAL_APPROVED') THEN
      RAISE EXCEPTION 'RESULT_NOT_APPROVED: nothing approved to publish' USING ERRCODE = '55000';
    END IF;
  END IF;
  SELECT i.institution_type, i.external_university_mode, i.under_university INTO v_type, v_ext, v_under
    FROM app.institution i WHERE i.tenant_id = NEW.tenant_id AND i.institution_id = NEW.institution_id;
  IF v_type = 'SCHOOL' AND NEW.publisher_basis NOT IN ('SCHOOL_PRINCIPAL','SCHOOL_ADMIN')
     OR v_type = 'COLLEGE' AND v_under AND NOT v_ext AND NEW.publisher_basis <> 'CONTROLLER'
     OR v_type = 'COLLEGE' AND (NOT v_under OR v_ext) AND NEW.publisher_basis <> 'COLLEGE_ADMIN' THEN
    RAISE EXCEPTION 'WRONG_PUBLISHER_FOR_MODE: % cannot publish here [§7.1, HI-10]', NEW.publisher_basis USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END$$;

-- 3. report-card gate: the student's own papers only ------------------------------------------------
CREATE OR REPLACE FUNCTION app.fn_publish_gate(p_tenant_id uuid, p_report_card_id uuid)
RETURNS void LANGUAGE plpgsql SECURITY INVOKER AS $$
DECLARE
    v_student_id uuid;
    v_institution_id uuid;
    v_session_id uuid;
    v_semester_id uuid;
    v_class_id uuid;
    v_section_semester uuid;
    v_fee_balance numeric;
    v_fee_fn regprocedure;
BEGIN
    SELECT student_profile_id, institution_id, academic_session_id, semester_id
      INTO v_student_id, v_institution_id, v_session_id, v_semester_id
      FROM app.report_card
     WHERE tenant_id = p_tenant_id AND report_card_id = p_report_card_id
     FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'REPORT_CARD_NOT_FOUND' USING ERRCODE = 'P0002';
    END IF;

    -- The student's class (school) or semester (college) in this session.
    SELECT s.class_id, s.semester_id INTO v_class_id, v_section_semester
      FROM app.student_enrollment e
      JOIN app.section s ON s.tenant_id = e.tenant_id AND s.institution_id = e.institution_id AND s.section_id = e.section_id
     WHERE e.tenant_id = p_tenant_id AND e.institution_id = v_institution_id
       AND e.student_profile_id = v_student_id AND e.academic_session_id = v_session_id
     ORDER BY e.started_on DESC
     LIMIT 1;
    IF v_class_id IS NULL AND v_section_semester IS NULL THEN
        RAISE EXCEPTION 'PUBLISH_GATE_BLOCKED_MODERATION: the student has no class in this session' USING ERRCODE = 'P0001';
    END IF;

    -- Every paper of the student's class in this term needs an APPROVED mark for this student.
    IF EXISTS (
        SELECT 1
          FROM app.exam_schedule es
          JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
          JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
         WHERE ec.tenant_id = p_tenant_id AND ec.institution_id = v_institution_id
           AND ec.academic_session_id = v_session_id
           AND ec.semester_id IS NOT DISTINCT FROM v_semester_id
           AND (co.class_id = v_class_id OR co.semester_id = v_section_semester)
           AND NOT EXISTS (SELECT 1 FROM app.exam_mark em
                            WHERE em.tenant_id = es.tenant_id AND em.exam_schedule_id = es.exam_schedule_id
                              AND em.student_profile_id = v_student_id AND em.status = 'APPROVED')
    ) THEN
        RAISE EXCEPTION 'PUBLISH_GATE_BLOCKED_MODERATION' USING ERRCODE = 'P0001';
    END IF;

    v_fee_fn := to_regprocedure('app.fn_fee_balance(uuid,uuid)');
    IF v_fee_fn IS NULL THEN
        RAISE EXCEPTION 'PUBLISH_GATE_BLOCKED_FEE_BALANCE_UNAVAILABLE'
            USING ERRCODE = 'P0001';
    END IF;
    EXECUTE 'SELECT app.fn_fee_balance($1, $2)' INTO v_fee_balance USING p_tenant_id, v_student_id;
    IF v_fee_balance IS NULL OR v_fee_balance < 0 THEN
        RAISE EXCEPTION 'PUBLISH_GATE_BLOCKED_FEE_BALANCE_INVALID'
            USING ERRCODE = 'P0001';
    END IF;
    IF v_fee_balance > 0 THEN
        RAISE EXCEPTION 'PUBLISH_GATE_BLOCKED_FEE_DUES' USING ERRCODE = 'P0001';
    END IF;
END;
$$;

COMMIT;
