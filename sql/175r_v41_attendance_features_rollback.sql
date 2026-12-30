-- Rollback of 175. Refuses while a substitute or a later minimum is in use, so nothing is lost silently.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.substitute_assignment WHERE section_id IS NOT NULL OR ended_at IS NOT NULL)
     OR EXISTS (SELECT 1 FROM app.attendance_session WHERE marked_as='SUBSTITUTE')
     OR EXISTS (SELECT 1 FROM app.notification WHERE trigger_code IN ('SUBSTITUTE_ASSIGNED','SUBSTITUTE_ENDED')) THEN
    RAISE EXCEPTION '175r: substitute teachers are in use; remove them first';
  END IF;
  IF EXISTS (SELECT 1 FROM app.attendance_threshold_policy WHERE is_active AND effective_from>CURRENT_DATE)
     OR EXISTS (SELECT 1 FROM app.setting_value WHERE setting_key='attendance.school_marking_pattern') THEN
    RAISE EXCEPTION '175r: a later minimum attendance or a marking pattern is set; remove it first';
  END IF;
END $$;
DELETE FROM ref.notification_template WHERE trigger_code IN ('SUBSTITUTE_ASSIGNED','SUBSTITUTE_ENDED');
DROP TRIGGER IF EXISTS trg_guard ON app.substitute_assignment;
DROP FUNCTION IF EXISTS app.fn_substitute_assignment_guard();

-- The register guard of 120.
CREATE OR REPLACE FUNCTION app.fn_attendance_session_scope_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $$
DECLARE
 v_session uuid; v_year smallint; v_section uuid; v_group uuid; v_course_offering uuid;
 v_slot_section uuid; v_slot_group uuid; v_slot_allocation uuid; v_slot_status text; v_slot_day smallint;
 v_allocation_staff uuid; v_expected_user uuid; v_section_teacher uuid;
 v_session_start date; v_session_end date; v_teacher_status text; v_date_start date; v_date_end date;
BEGIN
 IF TG_OP='DELETE' THEN RETURN OLD; END IF;
 IF NEW.marked_as='STEP_IN' AND NOT EXISTS (
   SELECT 1 FROM app.tenant_step_in si
    WHERE si.tenant_id=NEW.tenant_id AND si.actor_user_id=NEW.marked_by_user_id
      AND si.action_code='ATTENDANCE_MARK' AND si.started_at<=now() AND si.expires_at>now()) THEN
  RAISE EXCEPTION 'ATTENDANCE_STEP_IN_REQUIRED' USING ERRCODE='23514';
 END IF;
 v_section:=NEW.section_id; v_group:=NEW.subject_group_id;
 IF v_section IS NOT NULL THEN
  SELECT academic_session_id,class_teacher_user_id INTO v_session,v_section_teacher
   FROM app.section WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id
    AND section_id=v_section AND status='ACTIVE';
 ELSE
  SELECT co.academic_session_id INTO v_session
   FROM app.subject_group g JOIN app.course_offering co
    ON co.tenant_id=g.tenant_id AND co.institution_id=g.institution_id AND co.course_offering_id=g.course_offering_id
   WHERE g.tenant_id=NEW.tenant_id AND g.institution_id=NEW.institution_id
    AND g.subject_group_id=v_group AND g.status='ACTIVE';
 END IF;
 IF v_session IS NULL THEN RAISE EXCEPTION 'ATTENDANCE_SCOPE_INVALID' USING ERRCODE='23514'; END IF;
 SELECT academic_year,start_date,end_date INTO v_year,v_session_start,v_session_end
  FROM app.academic_session WHERE tenant_id=NEW.tenant_id AND academic_session_id=v_session;
 IF NEW.academic_year<>v_year OR NEW.attendance_date NOT BETWEEN v_session_start AND v_session_end THEN
  RAISE EXCEPTION 'ATTENDANCE_ACADEMIC_YEAR_MISMATCH' USING ERRCODE='23514';
 END IF;
 IF NEW.session_kind='PERIOD' THEN
  IF NEW.timetable_slot_id IS NULL OR NEW.subject_allocation_id IS NULL THEN
   RAISE EXCEPTION 'ATTENDANCE_PERIOD_REQUIRES_SLOT_AND_ALLOCATION' USING ERRCODE='23514';
  END IF;
  SELECT section_id,subject_group_id,subject_allocation_id,status,valid_from,valid_to,day_of_week
   INTO v_slot_section,v_slot_group,v_slot_allocation,v_slot_status,v_date_start,v_date_end,v_slot_day
   FROM app.timetable_slot WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id
    AND timetable_slot_id=NEW.timetable_slot_id AND academic_session_id=v_session;
  IF NOT FOUND OR v_slot_status<>'PUBLISHED' OR v_slot_section IS DISTINCT FROM v_section
    OR v_slot_group IS DISTINCT FROM v_group OR v_slot_allocation IS DISTINCT FROM NEW.subject_allocation_id
    OR NEW.attendance_date<v_date_start OR (v_date_end IS NOT NULL AND NEW.attendance_date>v_date_end)
    OR extract(isodow FROM NEW.attendance_date)::smallint<>v_slot_day THEN
   RAISE EXCEPTION 'ATTENDANCE_SLOT_MISMATCH' USING ERRCODE='23514';
  END IF;
  SELECT staff_assignment_id INTO v_allocation_staff FROM app.subject_allocation
   WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id
    AND subject_allocation_id=NEW.subject_allocation_id AND status='ACTIVE';
  IF NEW.marked_as='ASSIGNED' THEN
   SELECT sp.user_account_id INTO v_expected_user FROM app.staff_assignment st
    JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
    WHERE st.tenant_id=NEW.tenant_id AND st.staff_assignment_id=v_allocation_staff
     AND st.status='ACTIVE' AND sp.employment_status='ACTIVE';
  ELSE
   SELECT sp.user_account_id INTO v_expected_user FROM app.substitute_assignment sub
    JOIN app.staff_assignment st ON st.tenant_id=sub.tenant_id AND st.staff_assignment_id=sub.substitute_staff_assignment_id
    JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
    WHERE sub.tenant_id=NEW.tenant_id AND sub.substitute_assignment_id=NEW.substitute_assignment_id
     AND sub.subject_allocation_id=NEW.subject_allocation_id AND NEW.attendance_date BETWEEN sub.start_date AND sub.end_date
     AND st.status='ACTIVE' AND sp.employment_status='ACTIVE';
  END IF;
  IF NEW.marked_as<>'STEP_IN' AND v_expected_user IS DISTINCT FROM NEW.marked_by_user_id THEN
   RAISE EXCEPTION 'ATTENDANCE_MARKER_NOT_ASSIGNED' USING ERRCODE='23514';
  END IF;
 ELSE
  IF NEW.session_kind NOT IN ('DAILY','SCHOOL_FIRST_HALF','SCHOOL_SECOND_HALF') OR v_section IS NULL
    OR NEW.timetable_slot_id IS NOT NULL OR NEW.subject_allocation_id IS NOT NULL
    OR NOT ((NEW.marked_as='ASSIGNED' AND v_section_teacher IS NOT DISTINCT FROM NEW.marked_by_user_id)
            OR NEW.marked_as='STEP_IN') THEN
   RAISE EXCEPTION 'ATTENDANCE_SCHOOL_HALF_SCOPE_INVALID' USING ERRCODE='23514';
  END IF;
 END IF;
 RETURN NEW;
END $$;

ALTER TABLE app.substitute_assignment DROP CONSTRAINT IF EXISTS ex_substitute_assignment_overlap;
ALTER TABLE app.substitute_assignment DROP CONSTRAINT IF EXISTS ck_substitute_assignment_ended;
ALTER TABLE app.substitute_assignment DROP CONSTRAINT IF EXISTS ck_substitute_assignment_target;
ALTER TABLE app.substitute_assignment DROP CONSTRAINT IF EXISTS fk_substitute_assignment_section;
DROP INDEX IF EXISTS app.ix_substitute_assignment_section;
ALTER TABLE app.substitute_assignment DROP COLUMN IF EXISTS ended_by;
ALTER TABLE app.substitute_assignment DROP COLUMN IF EXISTS ended_at;
ALTER TABLE app.substitute_assignment DROP COLUMN IF EXISTS section_id;
ALTER TABLE app.substitute_assignment ALTER COLUMN subject_allocation_id SET NOT NULL;

UPDATE ref.setting_definition SET is_overridable=true
 WHERE setting_key IN ('attendance.minimum_overall_percent','attendance.minimum_subject_percent','attendance.formula');
UPDATE ref.setting_definition SET default_value='"TWICE_DAILY"'::jsonb, validation='{"allowed":["TWICE_DAILY"]}'::jsonb
 WHERE setting_key='attendance.school_marking_pattern';

-- Only the minimum in force today stays active, as before 175.
UPDATE app.attendance_threshold_policy SET is_active=false WHERE is_active AND effective_to<CURRENT_DATE;
DROP INDEX IF EXISTS app.uq_attendance_threshold_scope_start;
CREATE UNIQUE INDEX IF NOT EXISTS uq_attendance_threshold_scope_active
 ON app.attendance_threshold_policy(tenant_id,institution_id,COALESCE(department_id,'00000000-0000-0000-0000-000000000000'::uuid))
 WHERE is_active;

-- The department guard and the eligibility rule of 66.
CREATE OR REPLACE FUNCTION app.fn_attendance_threshold_department_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $$
BEGIN
 IF NEW.department_id IS NOT NULL AND NOT EXISTS(
  SELECT 1 FROM app.attendance_threshold_policy p WHERE p.tenant_id=NEW.tenant_id
   AND p.institution_id=NEW.institution_id AND p.department_id IS NULL AND p.is_active
   AND p.effective_from<=NEW.effective_from) THEN
  RAISE EXCEPTION 'INSTITUTION_ATTENDANCE_THRESHOLD_REQUIRED' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION app.fn_attendance_exam_eligibility(p_tenant uuid,p_institution uuid,p_enrollment uuid)
RETURNS TABLE(enrollment_id uuid,attendance_percentage numeric,threshold_percentage numeric,eligible boolean,threshold_scope text)
LANGUAGE sql STABLE SECURITY INVOKER SET search_path=pg_catalog,app AS $$
 WITH target AS (
  SELECT e.tenant_id,e.institution_id,e.enrollment_id,e.academic_session_id,e.section_id,
         COALESCE(v.adjusted_percentage,0) AS adjusted_percentage,pr.department_id
   FROM app.student_enrollment e
   LEFT JOIN app.v_attendance_percentage v ON v.tenant_id=e.tenant_id AND v.institution_id=e.institution_id AND v.enrollment_id=e.enrollment_id
   LEFT JOIN app.section s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id AND s.section_id=e.section_id
   LEFT JOIN app.semester sm ON sm.tenant_id=s.tenant_id AND sm.semester_id=s.semester_id
   LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
   LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
  WHERE e.tenant_id=p_tenant AND e.institution_id=p_institution AND e.enrollment_id=p_enrollment
   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
 )
 SELECT t.enrollment_id,t.adjusted_percentage,p.minimum_attendance_percentage,
        t.adjusted_percentage>=p.minimum_attendance_percentage,
        CASE WHEN p.department_id IS NULL THEN 'INSTITUTION' ELSE 'DEPARTMENT' END
 FROM target t JOIN LATERAL (
  SELECT q.department_id,q.minimum_attendance_percentage FROM app.attendance_threshold_policy q
   WHERE q.tenant_id=t.tenant_id AND q.institution_id=t.institution_id AND q.is_active
    AND q.effective_from<=CURRENT_DATE AND (q.effective_to IS NULL OR q.effective_to>=CURRENT_DATE)
    AND (q.department_id=t.department_id OR q.department_id IS NULL)
   ORDER BY (q.department_id IS NOT NULL) DESC,q.effective_from DESC LIMIT 1
 ) p ON true
$$;

-- The percentage of 114.
CREATE OR REPLACE VIEW app.v_attendance_percentage WITH (security_invoker=true) AS
SELECT e.tenant_id,e.institution_id,e.enrollment_id,e.student_profile_id,e.section_id,e.academic_session_id,
       count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD') AS total_valid_sessions,
       count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD' AND COALESCE(correction.new_status,a.status)='PRESENT') AS sessions_attended,
       count(DISTINCT s.attendance_session_id) FILTER (
        WHERE s.held_status='HELD' AND COALESCE(correction.new_status,a.status) IS DISTINCT FROM 'PRESENT'
         AND EXISTS(SELECT 1 FROM app.attendance_medical_exemption m
          WHERE m.tenant_id=e.tenant_id AND m.institution_id=e.institution_id
           AND m.enrollment_id=e.enrollment_id AND m.status='APPROVED'
           AND s.attendance_date BETWEEN m.start_date AND m.end_date)
       ) AS exempted_medical_sessions,
       CASE WHEN count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD')=0 THEN 0
        ELSE round(100.0*count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD' AND COALESCE(correction.new_status,a.status)='PRESENT')
          / count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD'),2) END AS standard_percentage,
       CASE WHEN count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD')=0 THEN 0
        ELSE round(100.0*(count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD' AND COALESCE(correction.new_status,a.status)='PRESENT')
          + count(DISTINCT s.attendance_session_id) FILTER (
             WHERE s.held_status='HELD' AND COALESCE(correction.new_status,a.status) IS DISTINCT FROM 'PRESENT'
              AND EXISTS(SELECT 1 FROM app.attendance_medical_exemption m
               WHERE m.tenant_id=e.tenant_id AND m.institution_id=e.institution_id
                AND m.enrollment_id=e.enrollment_id AND m.status='APPROVED'
                AND s.attendance_date BETWEEN m.start_date AND m.end_date)))
          / count(DISTINCT s.attendance_session_id) FILTER (WHERE s.held_status='HELD'),2) END AS adjusted_percentage
FROM app.student_enrollment e
LEFT JOIN app.attendance_session s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id
 AND (s.section_id=e.section_id OR EXISTS(SELECT 1 FROM app.subject_group_member gm
   WHERE gm.tenant_id=s.tenant_id AND gm.institution_id=s.institution_id
    AND gm.subject_group_id=s.subject_group_id AND gm.enrollment_id=e.enrollment_id))
LEFT JOIN app.attendance_entry a ON a.tenant_id=s.tenant_id AND a.institution_id=s.institution_id
 AND a.attendance_session_id=s.attendance_session_id AND a.enrollment_id=e.enrollment_id
 AND a.academic_year=s.academic_year
LEFT JOIN LATERAL (
    SELECT c.new_status
      FROM app.attendance_correction c
      JOIN app.attendance_correction_request r
        ON r.tenant_id=c.tenant_id
       AND r.attendance_correction_request_id=c.attendance_correction_request_id
     WHERE c.tenant_id=a.tenant_id AND c.institution_id=a.institution_id
       AND c.attendance_entry_id=a.attendance_entry_id AND c.academic_year=a.academic_year
       AND r.status='APPROVED' AND r.applied_at IS NOT NULL
     ORDER BY r.applied_at DESC,c.created_at DESC
     LIMIT 1
) correction ON true
WHERE e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
GROUP BY e.tenant_id,e.institution_id,e.enrollment_id,e.student_profile_id,e.section_id,e.academic_session_id;
COMMENT ON VIEW app.v_attendance_percentage IS NULL;

COMMIT;
