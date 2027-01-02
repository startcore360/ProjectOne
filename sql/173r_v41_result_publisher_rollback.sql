-- Rollback of 173. Refuses to run while it would silently lose a choice or strand a waiting approval.
BEGIN;
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM app.institution WHERE institution_type = 'COLLEGE'
              AND (result_publisher = 'CONTROLLER') <> under_university) THEN
    RAISE EXCEPTION '173r: a college has chosen who publishes its results; that choice would be lost. Change it back first';
  END IF;
  IF EXISTS (SELECT 1 FROM app.approval_request ar
              JOIN app.approval_step st ON st.tenant_id = ar.tenant_id AND st.approval_request_id = ar.approval_request_id
              JOIN app.tenant_local t ON t.tenant_id = ar.tenant_id AND t.tenant_type = 'STANDALONE_COLLEGE'
             WHERE ar.status = 'PENDING' AND st.decision = 'PENDING'
               AND ar.process_code IN ('MARKS_COLLEGE', 'MARKS_EXTERNAL', 'RESULT_WITHDRAW_STANDALONE')
               AND st.approver_role_code IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER')) THEN
    RAISE EXCEPTION '173r: marks or a result withdrawal still wait for Management or the Governing Body; decide them first';
  END IF;
END $$;

-- The two grants. Rights the register gives a role are never touched.
DELETE FROM app.role_action ra
 USING app.role_definition rd, app.tenant_local t
 WHERE rd.tenant_id = ra.tenant_id AND rd.role_definition_id = ra.role_definition_id
   AND t.tenant_id = ra.tenant_id AND t.tenant_type = 'STANDALONE_COLLEGE'
   AND rd.role_origin = 'STANDARD'
   AND COALESCE(rd.base_standard_role, rd.role_code) IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER')
   AND ra.action_code IN ('MARKS_APPROVE_PRINCIPAL', 'RESULT_WITHDRAW_APPROVE')
   AND NOT EXISTS (SELECT 1 FROM ref.standard_role_action s
                    WHERE s.action_code = ra.action_code AND s.role_code IN (rd.role_code, rd.base_standard_role));

-- 163 version of the grant list.
CREATE OR REPLACE FUNCTION app.fn_standalone_college_grants() RETURNS TABLE (role_code text, action_code text)
LANGUAGE sql IMMUTABLE AS $$
  SELECT r.role_code, a.action_code
    FROM (VALUES ('MANAGEMENT'), ('GOVERNING_BODY_APPROVER'), ('PRINCIPAL_COLLEGE')) AS r(role_code)
   CROSS JOIN (VALUES
    -- money final steps
    ('PAYROLL_APPROVE_TOTALS'), ('OWN_SALARY_CHANGE_APPROVE'), ('FEE_STRUCTURE_APPROVE'), ('CONCESSION_APPROVE'),
    ('SCHOLARSHIP_LIST_APPROVE'), ('LATE_FEE_WAIVER_APPROVE'), ('RECEIPT_CANCEL_APPROVE'), ('PERIOD_UNLOCK_APPROVE'),
    -- records items (CERTIFICATE_APPROVE also decides record corrections: CERTIFICATE_REQUEST / RECORD_CORRECTION)
    ('EXAM_SCHEDULE_APPROVE'), ('PROMOTION_APPROVE'), ('GUARDIAN_CHANGE_APPROVE'), ('ATTENDANCE_BULK_UPLOAD_APPROVE'),
    ('CERTIFICATE_APPROVE'), ('APPROVALS_INBOX')
   ) AS a(action_code)
   -- PAYROLL_APPROVE_TOTALS is Decision D locked: the Principal (College) holds it from the register only.
   WHERE NOT (r.role_code = 'PRINCIPAL_COLLEGE' AND a.action_code = 'PAYROLL_APPROVE_TOTALS')
  UNION
  SELECT * FROM (VALUES
    ('MANAGEMENT', 'FEE_EXCEPTION_APPROVE_FIRST'),
    ('PRINCIPAL_COLLEGE', 'COMMUNITY_POST_APPROVE'), ('PRINCIPAL_COLLEGE', 'EVENT_APPROVE'),
    -- payroll run, payroll unlock, salary change and bank change steps are authorised with PAYROLL_APPROVE_TOTALS
    ('HR_MANAGER', 'PAYROLL_APPROVE_TOTALS'),
    ('VICE_PRINCIPAL_COLLEGE', 'EXAM_SCHEDULE_APPROVE')
  ) AS v(role_code, action_code)
$$;

-- 155 version of the publish gate.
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

ALTER TABLE app.institution DROP CONSTRAINT IF EXISTS ck_institution_result_publisher;
ALTER TABLE app.institution DROP COLUMN IF EXISTS result_publisher;
COMMIT;
