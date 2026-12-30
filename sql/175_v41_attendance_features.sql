-- 175: attendance percentage repair, dated minimums, marking pattern, substitute teachers, online periods (batch 3).
-- WHAT: 1) app.v_attendance_percentage is NULL (not 0) when nothing was held, and counts submitted registers from the
--          day the student joined (NB-23). 2) a new minimum may start later without switching off today's (NB-22).
--       3) one source for the minimum: app.attendance_threshold_policy. 4) substitute teachers for one subject or for
--          the class teacher's daily register (UD-55), with an end. 5) notice codes for the two teachers.
-- WHY:  see each part. Online periods (UD-45) use the tables of 01 and 65 and need no change here.
-- SAFE: columns of the view keep their names and order. Rows are only added or repaired, never deleted.
-- Idempotent. Rollback: 175r_v41_attendance_features_rollback.sql.
BEGIN;

-- 1. The percentage. Approved corrections stay an overlay (114); approved leave still counts as absent (UD-31).
CREATE OR REPLACE VIEW app.v_attendance_percentage WITH (security_invoker=true) AS
SELECT e.tenant_id,e.institution_id,e.enrollment_id,e.student_profile_id,e.section_id,e.academic_session_id,
       count(DISTINCT s.attendance_session_id) AS total_valid_sessions,
       count(DISTINCT s.attendance_session_id) FILTER (WHERE COALESCE(correction.new_status,a.status)='PRESENT') AS sessions_attended,
       count(DISTINCT s.attendance_session_id) FILTER (
        WHERE COALESCE(correction.new_status,a.status) IS DISTINCT FROM 'PRESENT'
         AND EXISTS(SELECT 1 FROM app.attendance_medical_exemption m
          WHERE m.tenant_id=e.tenant_id AND m.institution_id=e.institution_id
           AND m.enrollment_id=e.enrollment_id AND m.status='APPROVED'
           AND s.attendance_date BETWEEN m.start_date AND m.end_date)
       ) AS exempted_medical_sessions,
       round(100.0*count(DISTINCT s.attendance_session_id) FILTER (WHERE COALESCE(correction.new_status,a.status)='PRESENT')
          / NULLIF(count(DISTINCT s.attendance_session_id),0),2) AS standard_percentage,
       round(100.0*(count(DISTINCT s.attendance_session_id) FILTER (WHERE COALESCE(correction.new_status,a.status)='PRESENT')
          + count(DISTINCT s.attendance_session_id) FILTER (
             WHERE COALESCE(correction.new_status,a.status) IS DISTINCT FROM 'PRESENT'
              AND EXISTS(SELECT 1 FROM app.attendance_medical_exemption m
               WHERE m.tenant_id=e.tenant_id AND m.institution_id=e.institution_id
                AND m.enrollment_id=e.enrollment_id AND m.status='APPROVED'
                AND s.attendance_date BETWEEN m.start_date AND m.end_date)))
          / NULLIF(count(DISTINCT s.attendance_session_id),0),2) AS adjusted_percentage
FROM app.student_enrollment e
LEFT JOIN app.attendance_session s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id
 AND s.held_status='HELD' AND s.submitted_at IS NOT NULL AND s.attendance_date>=e.started_on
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
COMMENT ON VIEW app.v_attendance_percentage IS
 'Attendance of current enrolments from submitted, held registers since the student joined. Percentages are NULL when no such register exists yet. Migration 175.';

-- No attendance yet is not a shortage. The percentage stays NULL so a screen can say "no attendance yet", and the
-- student is eligible: nobody can be short of classes that were not taken. With 0 instead, or with NULL >= minimum,
-- a student who gets a hall ticket today (minimum 0, or marks only in an unsent register) would lose it.
CREATE OR REPLACE FUNCTION app.fn_attendance_exam_eligibility(p_tenant uuid,p_institution uuid,p_enrollment uuid)
RETURNS TABLE(enrollment_id uuid,attendance_percentage numeric,threshold_percentage numeric,eligible boolean,threshold_scope text)
LANGUAGE sql STABLE SECURITY INVOKER SET search_path=pg_catalog,app AS $$
 WITH target AS (
  SELECT e.tenant_id,e.institution_id,e.enrollment_id,e.academic_session_id,e.section_id,
         v.adjusted_percentage,pr.department_id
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
        COALESCE(t.adjusted_percentage>=p.minimum_attendance_percentage,true),
        CASE WHEN p.department_id IS NULL THEN 'INSTITUTION' ELSE 'DEPARTMENT' END
 FROM target t JOIN LATERAL (
  SELECT q.department_id,q.minimum_attendance_percentage FROM app.attendance_threshold_policy q
   WHERE q.tenant_id=t.tenant_id AND q.institution_id=t.institution_id AND q.is_active
    AND q.effective_from<=CURRENT_DATE AND (q.effective_to IS NULL OR q.effective_to>=CURRENT_DATE)
    AND (q.department_id=t.department_id OR q.department_id IS NULL)
   ORDER BY (q.department_id IS NOT NULL) DESC,q.effective_from DESC LIMIT 1
 ) p ON true
$$;

-- 2. Minimums with dates: today's row and a later one may both be active, never two for the same start day.
DROP INDEX IF EXISTS app.uq_attendance_threshold_scope_active;
CREATE UNIQUE INDEX IF NOT EXISTS uq_attendance_threshold_scope_start
 ON app.attendance_threshold_policy(tenant_id,institution_id,COALESCE(department_id,'00000000-0000-0000-0000-000000000000'::uuid),effective_from)
 WHERE is_active;

-- The institution must have a minimum before a department gets its own. Closing or switching off a row is always allowed.
CREATE OR REPLACE FUNCTION app.fn_attendance_threshold_department_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $$
BEGIN
 IF NOT NEW.is_active THEN RETURN NEW; END IF;
 IF TG_OP='UPDATE' AND NEW.department_id IS NOT DISTINCT FROM OLD.department_id
    AND NEW.effective_from=OLD.effective_from AND OLD.is_active THEN RETURN NEW; END IF;
 IF NEW.department_id IS NOT NULL AND NOT EXISTS(
  SELECT 1 FROM app.attendance_threshold_policy p WHERE p.tenant_id=NEW.tenant_id
   AND p.institution_id=NEW.institution_id AND p.department_id IS NULL AND p.is_active
   AND p.effective_from<=NEW.effective_from) THEN
  RAISE EXCEPTION 'INSTITUTION_ATTENDANCE_THRESHOLD_REQUIRED' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;

-- Repair NB-22: where only a later minimum is left, the one it switched off counts again until the day before.
UPDATE app.attendance_threshold_policy old SET is_active=true,effective_to=next.effective_from-1
  FROM (SELECT DISTINCT ON (p.tenant_id,p.institution_id,p.department_id) p.tenant_id,p.institution_id,p.department_id,p.effective_from
          FROM app.attendance_threshold_policy p
         WHERE p.is_active AND p.effective_from>CURRENT_DATE
           AND NOT EXISTS (SELECT 1 FROM app.attendance_threshold_policy now_row
                WHERE now_row.tenant_id=p.tenant_id AND now_row.institution_id=p.institution_id
                  AND now_row.department_id IS NOT DISTINCT FROM p.department_id AND now_row.is_active
                  AND now_row.effective_from<=CURRENT_DATE)
         ORDER BY p.tenant_id,p.institution_id,p.department_id,p.effective_from) next
 WHERE old.attendance_threshold_policy_id=(
        SELECT o.attendance_threshold_policy_id FROM app.attendance_threshold_policy o
         WHERE o.tenant_id=next.tenant_id AND o.institution_id=next.institution_id
           AND o.department_id IS NOT DISTINCT FROM next.department_id AND NOT o.is_active
           AND o.effective_from<=CURRENT_DATE
         ORDER BY o.updated_at DESC,o.effective_from DESC LIMIT 1)
   AND old.tenant_id=next.tenant_id;

-- 3. The seeded settings of 25 were never read. The minimum lives in app.attendance_threshold_policy only, so these
--    three are closed for tenants. The marking pattern is now used; its start value is what the register offers today.
UPDATE ref.setting_definition SET is_overridable=false
 WHERE setting_key IN ('attendance.minimum_overall_percent','attendance.minimum_subject_percent','attendance.formula');
UPDATE ref.setting_definition
   SET default_value='"TEACHER_CHOICE"'::jsonb,
       validation='{"allowed":["TEACHER_CHOICE","FULL_DAY","TWICE_DAILY"]}'::jsonb
 WHERE setting_key='attendance.school_marking_pattern';

-- 4. Substitute teachers. One row covers one subject (allocation) or one class teacher's daily register (section).
ALTER TABLE app.substitute_assignment ALTER COLUMN subject_allocation_id DROP NOT NULL;
ALTER TABLE app.substitute_assignment ADD COLUMN IF NOT EXISTS section_id uuid;
ALTER TABLE app.substitute_assignment ADD COLUMN IF NOT EXISTS ended_at timestamptz;
ALTER TABLE app.substitute_assignment ADD COLUMN IF NOT EXISTS ended_by uuid;
COMMENT ON COLUMN app.substitute_assignment.section_id IS 'Set instead of subject_allocation_id when the class teacher''s daily register is covered (UD-55).';
COMMENT ON COLUMN app.substitute_assignment.ended_at IS 'When the cover was ended early. Active = NULL.';
ALTER TABLE app.substitute_assignment DROP CONSTRAINT IF EXISTS fk_substitute_assignment_section;
ALTER TABLE app.substitute_assignment ADD CONSTRAINT fk_substitute_assignment_section
    FOREIGN KEY (tenant_id,institution_id,section_id) REFERENCES app.section(tenant_id,institution_id,section_id) ON DELETE RESTRICT;
ALTER TABLE app.substitute_assignment DROP CONSTRAINT IF EXISTS ck_substitute_assignment_target;
ALTER TABLE app.substitute_assignment ADD CONSTRAINT ck_substitute_assignment_target
    CHECK (num_nonnulls(subject_allocation_id,section_id)=1);
ALTER TABLE app.substitute_assignment DROP CONSTRAINT IF EXISTS ck_substitute_assignment_ended;
ALTER TABLE app.substitute_assignment ADD CONSTRAINT ck_substitute_assignment_ended
    CHECK ((ended_at IS NULL)=(ended_by IS NULL));
CREATE INDEX IF NOT EXISTS ix_substitute_assignment_section ON app.substitute_assignment(tenant_id,section_id)
    WHERE section_id IS NOT NULL;
-- One substitute at a time for the same subject or register.
ALTER TABLE app.substitute_assignment DROP CONSTRAINT IF EXISTS ex_substitute_assignment_overlap;
ALTER TABLE app.substitute_assignment ADD CONSTRAINT ex_substitute_assignment_overlap
    EXCLUDE USING gist (tenant_id WITH =, COALESCE(subject_allocation_id,section_id) WITH =,
                        daterange(start_date,end_date,'[]') WITH &&) WHERE (ended_at IS NULL);

CREATE OR REPLACE FUNCTION app.fn_substitute_assignment_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $$
DECLARE v_user uuid; v_profile uuid; v_original_user uuid; v_original_profile uuid; v_from date; v_to date; v_found boolean;
BEGIN
 IF TG_OP='UPDATE' THEN
  IF OLD.ended_at IS NOT NULL AND NEW.ended_at IS DISTINCT FROM OLD.ended_at THEN
   RAISE EXCEPTION 'SUBSTITUTE_ALREADY_ENDED' USING ERRCODE='23514';
  END IF;
  IF (NEW.subject_allocation_id,NEW.section_id,NEW.substitute_staff_assignment_id,NEW.start_date,NEW.end_date,NEW.institution_id)
     IS NOT DISTINCT FROM (OLD.subject_allocation_id,OLD.section_id,OLD.substitute_staff_assignment_id,OLD.start_date,OLD.end_date,OLD.institution_id)
  THEN RETURN NEW; END IF;
 END IF;
 SELECT sp.staff_profile_id,sp.user_account_id INTO v_profile,v_user
   FROM app.staff_assignment st JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
  WHERE st.tenant_id=NEW.tenant_id AND st.staff_assignment_id=NEW.substitute_staff_assignment_id
    AND (st.institution_id IS NULL OR st.institution_id=NEW.institution_id)
    AND st.status='ACTIVE' AND sp.employment_status='ACTIVE' AND sp.user_account_id IS NOT NULL
    AND st.effective_from<=NEW.start_date AND (st.effective_to IS NULL OR st.effective_to>=NEW.end_date);
 IF v_profile IS NULL THEN RAISE EXCEPTION 'SUBSTITUTE_TEACHER_NOT_ACTIVE' USING ERRCODE='23514'; END IF;
 IF NEW.section_id IS NOT NULL THEN
  SELECT true,s.class_teacher_user_id,a.start_date,a.end_date INTO v_found,v_original_user,v_from,v_to
    FROM app.section s JOIN app.academic_session a ON a.tenant_id=s.tenant_id AND a.academic_session_id=s.academic_session_id
   WHERE s.tenant_id=NEW.tenant_id AND s.institution_id=NEW.institution_id AND s.section_id=NEW.section_id AND s.status='ACTIVE';
 ELSE
  SELECT true,st.staff_profile_id,a.start_date,a.end_date INTO v_found,v_original_profile,v_from,v_to
    FROM app.subject_allocation al
    JOIN app.staff_assignment st ON st.tenant_id=al.tenant_id AND st.staff_assignment_id=al.staff_assignment_id
    JOIN app.course_offering co ON co.tenant_id=al.tenant_id AND co.course_offering_id=al.course_offering_id
    JOIN app.academic_session a ON a.tenant_id=co.tenant_id AND a.academic_session_id=co.academic_session_id
   WHERE al.tenant_id=NEW.tenant_id AND al.institution_id=NEW.institution_id
     AND al.subject_allocation_id=NEW.subject_allocation_id AND al.status='ACTIVE';
 END IF;
 IF v_found IS NULL THEN RAISE EXCEPTION 'SUBSTITUTE_TARGET_NOT_ACTIVE' USING ERRCODE='23514'; END IF;
 IF v_original_user=v_user OR v_original_profile=v_profile THEN
  RAISE EXCEPTION 'SUBSTITUTE_IS_ORIGINAL_TEACHER' USING ERRCODE='23514';
 END IF;
 IF NEW.start_date<v_from OR NEW.end_date>v_to THEN
  RAISE EXCEPTION 'SUBSTITUTE_OUTSIDE_SCHOOL_YEAR' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_guard ON app.substitute_assignment;
CREATE TRIGGER trg_guard BEFORE INSERT OR UPDATE ON app.substitute_assignment
    FOR EACH ROW EXECUTE FUNCTION app.fn_substitute_assignment_guard();

-- The register accepts a substitute only on the covered dates and only while the cover is not ended. New against 120:
-- the ended check, and the daily register path. A register the substitute already opened stays valid when the cover
-- ends later, so it can still be sent or corrected.
CREATE OR REPLACE FUNCTION app.fn_attendance_session_scope_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $$
DECLARE
 v_session uuid; v_year smallint; v_section uuid; v_group uuid;
 v_slot_section uuid; v_slot_group uuid; v_slot_allocation uuid; v_slot_status text; v_slot_day smallint;
 v_allocation_staff uuid; v_expected_user uuid; v_section_teacher uuid;
 v_session_start date; v_session_end date; v_date_start date; v_date_end date; v_same_cover boolean := false;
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
 IF NEW.marked_as='SUBSTITUTE' THEN
  IF TG_OP='UPDATE' THEN
   v_same_cover:=(NEW.marked_as,NEW.substitute_assignment_id,NEW.marked_by_user_id,NEW.attendance_date,NEW.section_id,NEW.subject_allocation_id)
     IS NOT DISTINCT FROM (OLD.marked_as,OLD.substitute_assignment_id,OLD.marked_by_user_id,OLD.attendance_date,OLD.section_id,OLD.subject_allocation_id);
  END IF;
  SELECT sp.user_account_id INTO v_expected_user FROM app.substitute_assignment sub
   JOIN app.staff_assignment st ON st.tenant_id=sub.tenant_id AND st.staff_assignment_id=sub.substitute_staff_assignment_id
   JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
   WHERE sub.tenant_id=NEW.tenant_id AND sub.substitute_assignment_id=NEW.substitute_assignment_id
    AND ((NEW.session_kind='PERIOD' AND sub.subject_allocation_id=NEW.subject_allocation_id)
      OR (NEW.session_kind<>'PERIOD' AND sub.section_id=NEW.section_id))
    AND NEW.attendance_date BETWEEN sub.start_date AND sub.end_date
    AND (v_same_cover OR (sub.ended_at IS NULL AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'));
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
  IF NEW.marked_as='ASSIGNED' THEN
   SELECT staff_assignment_id INTO v_allocation_staff FROM app.subject_allocation
    WHERE tenant_id=NEW.tenant_id AND institution_id=NEW.institution_id
     AND subject_allocation_id=NEW.subject_allocation_id AND status='ACTIVE';
   SELECT sp.user_account_id INTO v_expected_user FROM app.staff_assignment st
    JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
    WHERE st.tenant_id=NEW.tenant_id AND st.staff_assignment_id=v_allocation_staff
     AND st.status='ACTIVE' AND sp.employment_status='ACTIVE';
  END IF;
  IF NEW.marked_as<>'STEP_IN' AND v_expected_user IS DISTINCT FROM NEW.marked_by_user_id THEN
   RAISE EXCEPTION 'ATTENDANCE_MARKER_NOT_ASSIGNED' USING ERRCODE='23514';
  END IF;
 ELSE
  IF NEW.session_kind NOT IN ('DAILY','SCHOOL_FIRST_HALF','SCHOOL_SECOND_HALF') OR v_section IS NULL
    OR NEW.timetable_slot_id IS NOT NULL OR NEW.subject_allocation_id IS NOT NULL
    OR NOT ((NEW.marked_as='ASSIGNED' AND v_section_teacher IS NOT DISTINCT FROM NEW.marked_by_user_id)
            OR (NEW.marked_as='SUBSTITUTE' AND v_expected_user IS NOT DISTINCT FROM NEW.marked_by_user_id)
            OR NEW.marked_as='STEP_IN') THEN
   RAISE EXCEPTION 'ATTENDANCE_SCHOOL_HALF_SCOPE_INVALID' USING ERRCODE='23514';
  END IF;
 END IF;
 RETURN NEW;
END $$;

-- 5. Notices to both teachers.
INSERT INTO ref.notification_template (trigger_code, title_template, default_channels, priority_class, is_optional) VALUES
  ('SUBSTITUTE_ASSIGNED', 'Substitute teacher assigned', ARRAY['IN_APP'], 'NORMAL', false),
  ('SUBSTITUTE_ENDED', 'Substitute teacher ended', ARRAY['IN_APP'], 'NORMAL', false)
ON CONFLICT (trigger_code) DO NOTHING;

COMMIT;
