BEGIN;
-- Restores "no lock row means locked" (migrations 66 and 119).
CREATE OR REPLACE FUNCTION app.is_term_locked(
 p_tenant_id uuid,p_institution_id uuid,p_academic_session_id uuid,p_semester_id uuid
)
RETURNS boolean
LANGUAGE sql STABLE SECURITY INVOKER SET search_path=pg_catalog,app AS $T6$
 SELECT CASE
  WHEN p_tenant_id IS NULL OR p_institution_id IS NULL OR p_academic_session_id IS NULL
    OR NULLIF(current_setting('app.tenant_id',true),'')::uuid IS DISTINCT FROM p_tenant_id
   THEN true
  ELSE COALESCE((
   SELECT bool_or(app.is_term_locked(l.term_lock_id))
    FROM app.term_lock l
   WHERE l.tenant_id=p_tenant_id AND l.institution_id=p_institution_id
    AND l.academic_session_id=p_academic_session_id
    AND (l.semester_id IS NULL OR l.semester_id IS NOT DISTINCT FROM p_semester_id)
  ),true)
 END
$T6$;
CREATE OR REPLACE FUNCTION app.fn_exam_term_is_locked(p_tenant_id uuid, p_semester_id uuid)
RETURNS boolean LANGUAGE sql STABLE AS $$
    SELECT COALESCE((
        SELECT app.is_term_locked(tl.term_lock_id)
          FROM app.term_lock tl
         WHERE tl.tenant_id = p_tenant_id AND tl.semester_id = p_semester_id
    ), true)
$$;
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
COMMIT;
