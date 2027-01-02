BEGIN;
-- Refuses to run while any school exam cycle or report card (NULL semester) exists.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM app.exam_cycle WHERE semester_id IS NULL)
       OR EXISTS (SELECT 1 FROM app.report_card WHERE semester_id IS NULL) THEN
        RAISE EXCEPTION 'ROLLBACK_119_BLOCKED: school exam cycles or report cards exist; remove them first';
    END IF;
END $$;

DROP TRIGGER IF EXISTS trg_exam_cycle_semester_type ON app.exam_cycle;
DROP TRIGGER IF EXISTS trg_report_card_semester_type ON app.report_card;
DROP FUNCTION IF EXISTS app.fn_exam_semester_by_institution_type();
DROP INDEX IF EXISTS app.ux_report_card_student_session_school;

-- Migration 68 definitions restored.
CREATE OR REPLACE FUNCTION app.fn_exam_schedule_scope_guard()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_institution_id uuid; v_semester_id uuid; v_start date; v_end date;
BEGIN
    SELECT institution_id, semester_id, start_date, end_date
      INTO v_institution_id, v_semester_id, v_start, v_end
      FROM app.exam_cycle
     WHERE tenant_id = NEW.tenant_id AND exam_cycle_id = NEW.exam_cycle_id;
    IF v_institution_id IS NULL THEN
        RAISE EXCEPTION 'EXAM_CYCLE_NOT_FOUND' USING ERRCODE = '23503';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM app.course_offering co
         WHERE co.tenant_id = NEW.tenant_id
           AND co.course_offering_id = NEW.course_offering_id
           AND co.institution_id = v_institution_id
           AND co.semester_id = v_semester_id
    ) THEN
        RAISE EXCEPTION 'EXAM_COURSE_SCOPE_MISMATCH' USING ERRCODE = '23514';
    END IF;
    IF NEW.exam_date < v_start OR NEW.exam_date > v_end THEN
        RAISE EXCEPTION 'EXAM_DATE_OUTSIDE_CYCLE' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION app.fn_guard_exam_mark_term_lock()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_semester_id uuid;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'EXAM_MARK_DELETE_FORBIDDEN: marks must be corrected through the moderation workflow'
            USING ERRCODE = 'P0001';
    END IF;
    SELECT ec.semester_id INTO v_semester_id
      FROM app.exam_schedule es
      JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
     WHERE es.tenant_id = NEW.tenant_id AND es.exam_schedule_id = NEW.exam_schedule_id;
    IF v_semester_id IS NULL OR app.fn_exam_term_is_locked(NEW.tenant_id, v_semester_id) THEN
        RAISE EXCEPTION 'TERM_LOCKED: academic term is locked or its lock record is unavailable'
            USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION app.fn_publish_gate(p_tenant_id uuid, p_report_card_id uuid)
RETURNS void LANGUAGE plpgsql SECURITY INVOKER AS $$
DECLARE
    v_student_id uuid;
    v_semester_id uuid;
    v_fee_balance numeric;
    v_fee_fn regprocedure;
BEGIN
    SELECT student_profile_id, semester_id
      INTO v_student_id, v_semester_id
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
         WHERE ec.tenant_id = p_tenant_id AND ec.semester_id = v_semester_id
           AND em.status <> 'APPROVED'
    ) OR EXISTS (
        SELECT 1
          FROM app.exam_schedule es
          JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
         WHERE ec.tenant_id = p_tenant_id AND ec.semester_id = v_semester_id
           AND NOT EXISTS (SELECT 1 FROM app.exam_mark em
                            WHERE em.tenant_id = es.tenant_id AND em.exam_schedule_id = es.exam_schedule_id)
    ) THEN
        RAISE EXCEPTION 'PUBLISH_GATE_BLOCKED_MODERATION' USING ERRCODE = 'P0001';
    END IF;
    v_fee_fn := to_regprocedure('app.fn_fee_balance(uuid,uuid)');
    IF v_fee_fn IS NULL THEN
        RAISE EXCEPTION 'PUBLISH_GATE_BLOCKED_FEE_BALANCE_UNAVAILABLE' USING ERRCODE = 'P0001';
    END IF;
    EXECUTE 'SELECT app.fn_fee_balance($1, $2)' INTO v_fee_balance USING p_tenant_id, v_student_id;
    IF v_fee_balance IS NULL OR v_fee_balance < 0 THEN
        RAISE EXCEPTION 'PUBLISH_GATE_BLOCKED_FEE_BALANCE_INVALID' USING ERRCODE = 'P0001';
    END IF;
    IF v_fee_balance > 0 THEN
        RAISE EXCEPTION 'PUBLISH_GATE_BLOCKED_FEE_DUES' USING ERRCODE = 'P0001';
    END IF;
END;
$$;

ALTER TABLE app.exam_cycle ALTER COLUMN semester_id SET NOT NULL;
ALTER TABLE app.report_card ALTER COLUMN semester_id SET NOT NULL;
COMMIT;
