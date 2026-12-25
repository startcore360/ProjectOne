-- Rollback for 155. Refuses (fails) if any exam-cycle publication exists, because exam_id cannot be made
-- NOT NULL again without deleting real publications. Withdraw and remove those first.
BEGIN;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM app.result_publication WHERE exam_cycle_id IS NOT NULL) THEN
        RAISE EXCEPTION 'ROLLBACK_155_BLOCKED: exam-cycle publications exist';
    END IF;
END $$;

CREATE OR REPLACE FUNCTION app.fn_publish_gate() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_type text; v_ext boolean; v_tt text; v_under boolean;
BEGIN
  IF EXISTS (SELECT 1 FROM app.marks_submission m WHERE m.tenant_id = NEW.tenant_id AND m.exam_id = NEW.exam_id
               AND (NEW.section_id IS NULL OR m.section_id = NEW.section_id)
               AND m.status NOT IN ('PRINCIPAL_APPROVED','REJECTED','WITHDRAWN','PUBLISHED')) THEN
    RAISE EXCEPTION 'RESULT_NOT_APPROVED: publish only after final approval [AP-16]' USING ERRCODE = '55000';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM app.marks_submission m WHERE m.tenant_id = NEW.tenant_id AND m.exam_id = NEW.exam_id
               AND (NEW.section_id IS NULL OR m.section_id = NEW.section_id) AND m.status = 'PRINCIPAL_APPROVED') THEN
    RAISE EXCEPTION 'RESULT_NOT_APPROVED: nothing approved to publish' USING ERRCODE = '55000';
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

CREATE OR REPLACE FUNCTION app.fn_publish_gate(p_tenant_id uuid, p_report_card_id uuid)
RETURNS void LANGUAGE plpgsql SECURITY INVOKER AS $$
DECLARE
    v_student_id uuid;
    v_institution_id uuid;
    v_session_id uuid;
    v_semester_id uuid;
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

    IF EXISTS (
        SELECT 1
          FROM app.exam_schedule es
          JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
          JOIN app.exam_mark em ON em.tenant_id = es.tenant_id AND em.exam_schedule_id = es.exam_schedule_id
         WHERE ec.tenant_id = p_tenant_id AND ec.institution_id = v_institution_id
           AND ec.academic_session_id = v_session_id
           AND ec.semester_id IS NOT DISTINCT FROM v_semester_id
           AND em.status <> 'APPROVED'
    ) OR EXISTS (
        SELECT 1
          FROM app.exam_schedule es
          JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
         WHERE ec.tenant_id = p_tenant_id AND ec.institution_id = v_institution_id
           AND ec.academic_session_id = v_session_id
           AND ec.semester_id IS NOT DISTINCT FROM v_semester_id
           AND NOT EXISTS (SELECT 1 FROM app.exam_mark em
                            WHERE em.tenant_id = es.tenant_id AND em.exam_schedule_id = es.exam_schedule_id)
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

DROP INDEX IF EXISTS app.ix_result_publication_exam_cycle_id;
DROP INDEX IF EXISTS app.ux_result_publication_cycle;
DROP INDEX IF EXISTS app.ux_result_publication_1;
CREATE UNIQUE INDEX ux_result_publication_1 ON app.result_publication (tenant_id, exam_id, section_id) NULLS NOT DISTINCT
    WHERE status = 'PUBLISHED';
ALTER TABLE app.result_publication DROP CONSTRAINT IF EXISTS ck_result_publication_one_subject;
ALTER TABLE app.result_publication DROP CONSTRAINT IF EXISTS fk_result_publication_exam_cycle;
ALTER TABLE app.result_publication DROP COLUMN IF EXISTS exam_cycle_id;
ALTER TABLE app.result_publication ALTER COLUMN exam_id SET NOT NULL;
COMMIT;
