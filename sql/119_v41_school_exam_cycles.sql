BEGIN;

-- Schools have classes and academic sessions, not programmes and semesters. Migration 68 made
-- exam_cycle.semester_id and report_card.semester_id NOT NULL, so a School Admin could never create
-- an exam cycle (HTTP 422). Rule after this migration:
--   COLLEGE: the cycle and the report card must name a semester (unchanged behaviour).
--   SCHOOL : they must NOT name a semester; the term is the academic session, and the term lock is
--            the session-level app.term_lock row (semester_id NULL), which migration 55 already allows.

ALTER TABLE app.exam_cycle ALTER COLUMN semester_id DROP NOT NULL;
ALTER TABLE app.report_card ALTER COLUMN semester_id DROP NOT NULL;

-- One school report card per student per academic session. (The existing per-semester unique
-- constraint still covers colleges; NULL semesters do not collide in it.)
CREATE UNIQUE INDEX IF NOT EXISTS ux_report_card_student_session_school
    ON app.report_card (tenant_id, student_profile_id, academic_session_id)
    WHERE semester_id IS NULL;

-- College needs a semester, school must not have one. A CHECK cannot read institution_type, so a trigger.
CREATE OR REPLACE FUNCTION app.fn_exam_semester_by_institution_type()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_type text;
BEGIN
    SELECT institution_type INTO v_type FROM app.institution
     WHERE tenant_id = NEW.tenant_id AND institution_id = NEW.institution_id;
    IF v_type = 'COLLEGE' AND NEW.semester_id IS NULL THEN
        RAISE EXCEPTION 'EXAM_SEMESTER_REQUIRED: a college exam cycle or report card must name a semester'
            USING ERRCODE = '23514';
    END IF;
    IF v_type = 'SCHOOL' AND NEW.semester_id IS NOT NULL THEN
        RAISE EXCEPTION 'EXAM_SEMESTER_NOT_ALLOWED: a school has no semesters; leave the semester empty'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_exam_cycle_semester_type ON app.exam_cycle;
CREATE TRIGGER trg_exam_cycle_semester_type
    BEFORE INSERT OR UPDATE OF semester_id, institution_id ON app.exam_cycle
    FOR EACH ROW EXECUTE FUNCTION app.fn_exam_semester_by_institution_type();

DROP TRIGGER IF EXISTS trg_report_card_semester_type ON app.report_card;
CREATE TRIGGER trg_report_card_semester_type
    BEFORE INSERT OR UPDATE OF semester_id, institution_id ON app.report_card
    FOR EACH ROW EXECUTE FUNCTION app.fn_exam_semester_by_institution_type();

-- A scheduled subject must belong to the cycle: same semester for a college, same class-based
-- offering in the same academic session for a school.
CREATE OR REPLACE FUNCTION app.fn_exam_schedule_scope_guard()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_institution_id uuid; v_session_id uuid; v_semester_id uuid; v_start date; v_end date;
BEGIN
    SELECT institution_id, academic_session_id, semester_id, start_date, end_date
      INTO v_institution_id, v_session_id, v_semester_id, v_start, v_end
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
           AND ( (v_semester_id IS NOT NULL AND co.semester_id = v_semester_id)
              OR (v_semester_id IS NULL AND co.semester_id IS NULL AND co.class_id IS NOT NULL
                  AND co.academic_session_id = v_session_id) )
    ) THEN
        RAISE EXCEPTION 'EXAM_COURSE_SCOPE_MISMATCH' USING ERRCODE = '23514';
    END IF;
    IF NEW.exam_date < v_start OR NEW.exam_date > v_end THEN
        RAISE EXCEPTION 'EXAM_DATE_OUTSIDE_CYCLE' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

-- Marks may only change while the cycle's term lock is open. College: the semester lock row.
-- School: the academic-session lock row (semester NULL). A missing row is treated as locked.
CREATE OR REPLACE FUNCTION app.fn_guard_exam_mark_term_lock()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_institution_id uuid; v_session_id uuid; v_semester_id uuid; v_locked boolean;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'EXAM_MARK_DELETE_FORBIDDEN: marks must be corrected through the moderation workflow'
            USING ERRCODE = 'P0001';
    END IF;
    SELECT ec.institution_id, ec.academic_session_id, ec.semester_id
      INTO v_institution_id, v_session_id, v_semester_id
      FROM app.exam_schedule es
      JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
     WHERE es.tenant_id = NEW.tenant_id AND es.exam_schedule_id = NEW.exam_schedule_id;
    IF v_institution_id IS NULL THEN
        RAISE EXCEPTION 'TERM_LOCKED: academic term is locked or its lock record is unavailable'
            USING ERRCODE = 'P0001';
    END IF;
    SELECT COALESCE((
        SELECT app.is_term_locked(tl.term_lock_id)
          FROM app.term_lock tl
         WHERE tl.tenant_id = NEW.tenant_id
           AND tl.institution_id = v_institution_id
           AND tl.academic_session_id = v_session_id
           AND tl.semester_id IS NOT DISTINCT FROM v_semester_id
    ), true) INTO v_locked;
    IF v_locked THEN
        RAISE EXCEPTION 'TERM_LOCKED: academic term is locked or its lock record is unavailable'
            USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$;

-- Publish gate: same rules as migration 68, but the "cycles of this report card" are matched by
-- semester for a college and by academic session for a school.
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

COMMIT;
