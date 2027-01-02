-- 173: who publishes results is chosen per college (NB-16); a standalone college without a Principal can finish marks
--      and result withdrawal (NB-17).
-- WHAT: 1. app.institution.result_publisher: COLLEGE_ADMIN (default) or CONTROLLER (Controller of Examinations).
--       2. The publish gate reads that choice instead of under_university.
--       3. Management and the Governing Body Approver of a STANDALONE COLLEGE get MARKS_APPROVE_PRINCIPAL and
--          RESULT_WITHDRAW_APPROVE, for new and existing tenants (same mechanism as 163).
-- WHY:  under_university is also used for staff leave (LeaveApproverService), so it cannot carry this choice.
-- SAFE: colleges marked under_university keep the Controller; every other college keeps its College Admin. A college
--       that uses an external university always stays with its College Admin. Schools are not touched.
-- NOTE: this replaces app.fn_standalone_college_grants() of 163. If 163 is applied again, apply 173 again after it
--       (docker/postgres/provision-edu-app.ps1 does).
-- Idempotent: the old mark is copied only when the column is first added, so a later choice is never overwritten.
-- Rollback: 173r_v41_result_publisher_rollback.sql.
BEGIN;

-- 1. The choice ------------------------------------------------------------------------------------
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = 'app' AND table_name = 'institution' AND column_name = 'result_publisher') THEN
    ALTER TABLE app.institution ADD COLUMN result_publisher text NOT NULL DEFAULT 'COLLEGE_ADMIN';
    UPDATE app.institution SET result_publisher = 'CONTROLLER' WHERE under_university AND institution_type = 'COLLEGE';
  END IF;
END $$;
ALTER TABLE app.institution DROP CONSTRAINT IF EXISTS ck_institution_result_publisher;
ALTER TABLE app.institution ADD CONSTRAINT ck_institution_result_publisher
    CHECK (result_publisher = 'COLLEGE_ADMIN' OR (result_publisher = 'CONTROLLER' AND institution_type = 'COLLEGE'));
COMMENT ON COLUMN app.institution.result_publisher IS
    'Who publishes and withdraws the results of a college: COLLEGE_ADMIN or CONTROLLER (Controller of Examinations). Not used for a school or for a college with an external university. Migration 173, NB-16.';

-- 2. Publish gate: 155 version, publisher rule reads result_publisher ------------------------------
CREATE OR REPLACE FUNCTION app.fn_publish_gate() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_type text; v_ext boolean; v_publisher text;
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
  SELECT i.institution_type, i.external_university_mode, i.result_publisher INTO v_type, v_ext, v_publisher
    FROM app.institution i WHERE i.tenant_id = NEW.tenant_id AND i.institution_id = NEW.institution_id;
  IF v_type = 'SCHOOL' AND NEW.publisher_basis NOT IN ('SCHOOL_PRINCIPAL','SCHOOL_ADMIN')
     OR v_type = 'COLLEGE' AND v_publisher = 'CONTROLLER' AND NOT v_ext AND NEW.publisher_basis <> 'CONTROLLER'
     OR v_type = 'COLLEGE' AND (v_publisher <> 'CONTROLLER' OR v_ext) AND NEW.publisher_basis <> 'COLLEGE_ADMIN' THEN
    RAISE EXCEPTION 'WRONG_PUBLISHER_FOR_MODE: % cannot publish here [§7.1, HI-10]', NEW.publisher_basis USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END$$;

-- 3. Standalone college: Management and the Governing Body Approver can finish marks and withdrawals ----
--    (163 version + the two actions; the Principal (College) already holds both from the register).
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
    ('CERTIFICATE_APPROVE'), ('APPROVALS_INBOX'),
    -- 173 (NB-17): final step of college marks, and a College Admin's result withdrawal, when there is no Principal
    ('MARKS_APPROVE_PRINCIPAL'), ('RESULT_WITHDRAW_APPROVE')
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

SELECT app.fn_apply_standalone_college_actions(rd.tenant_id, rd.role_definition_id, rd.created_by)
  FROM app.role_definition rd
  JOIN app.tenant_local t ON t.tenant_id = rd.tenant_id
 WHERE t.tenant_type = 'STANDALONE_COLLEGE' AND rd.role_origin = 'STANDARD'
   AND COALESCE(rd.base_standard_role, rd.role_code) IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER');

COMMIT;
