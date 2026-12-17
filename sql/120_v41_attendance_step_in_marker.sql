BEGIN;

-- An owner post (School Admin, College Admin, Management) may mark attendance only by stepping in
-- with a recorded reason (TPA-01..03, 30 minutes). Migration 66 allowed only the assigned teacher,
-- the class teacher or a recorded substitute, so a valid step-in still ended in HTTP 422.
-- A third marker type, STEP_IN, is accepted only while the marker holds an open step-in record for
-- ATTENDANCE_MARK (app.tenant_step_in). Every other marker rule is unchanged.
ALTER TABLE app.attendance_session DROP CONSTRAINT IF EXISTS ck_attendance_session_marked_as;
ALTER TABLE app.attendance_session ADD CONSTRAINT ck_attendance_session_marked_as
    CHECK (marked_as IN ('ASSIGNED', 'SUBSTITUTE', 'STEP_IN'));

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

COMMIT;
