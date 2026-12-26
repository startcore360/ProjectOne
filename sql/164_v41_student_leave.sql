BEGIN;

-- EDU 360 V4.1 - student leave for colleges and schools (D1 Part II §7 AP-11/AP-12/AP-13, chains
-- STUDENT_LEAVE_COLLEGE and STUDENT_LEAVE_SCHOOL already in 05_ref_data).
--   1. A default STUDENT leave type per institution (app.leave_request.leave_type_id is NOT NULL).
--      The application also creates it on demand for institutions added later.
--   2. app.fn_student_leave_school_days: the school days in a date range (full weekly-off days and
--      holidays are not counted). The approval chain thresholds (2 / 7 / 3 days) use this count.
--   3. app.fn_student_leave_apply_attendance: once a student leave is APPROVED, every ABSENT entry of
--      that student on those dates becomes ON_APPROVED_LEAVE (term-locked registers are left alone).
--   4. trg_attendance_entry_student_leave: an ABSENT entry written later (manual, bulk upload, offline
--      sync) for a date covered by an APPROVED student leave is stored as ON_APPROVED_LEAVE.
--      A correction (recorded_via = CORRECTION) is never changed.
-- Decision (25 Dec 2026, "Marked, still counts absent"): ON_APPROVED_LEAVE is only a label. It is NOT
-- PRESENT, so app.v_attendance_percentage still counts it as a missed session against the 75% rule.
-- Rollback: 164r_v41_student_leave_rollback.sql.

-- 1. Default student leave type, one per institution.
INSERT INTO app.leave_type (tenant_id, leave_type_id, institution_id, audience, leave_code, leave_name,
                            tracks_balance, is_loss_of_pay, is_default, status, created_by, updated_by)
SELECT i.tenant_id, gen_random_uuid(), i.institution_id, 'STUDENT', 'STUDENT_LEAVE', 'Student leave',
       false, false, true, 'ACTIVE', i.created_by, i.created_by
  FROM app.institution i
ON CONFLICT DO NOTHING;

-- 2. School days in a range: not a full weekly-off day (ALL / ODD / EVEN occurrence) and not a holiday.
CREATE OR REPLACE FUNCTION app.fn_student_leave_school_days(p_tenant uuid, p_institution uuid, p_from date, p_to date)
RETURNS integer LANGUAGE sql STABLE SECURITY INVOKER SET search_path = pg_catalog, app AS $$
  SELECT count(*)::integer
    FROM generate_series(p_from, p_to, interval '1 day') AS g(d)
   WHERE p_from <= p_to
     AND NOT EXISTS (
       SELECT 1 FROM app.weekly_off_rule w
        WHERE w.tenant_id = p_tenant AND w.institution_id = p_institution
          AND w.day_type = 'OFF'
          AND w.day_of_week = extract(isodow FROM g.d)::int
          AND w.effective_from <= g.d::date AND (w.effective_to IS NULL OR w.effective_to >= g.d::date)
          AND (w.occurrence = 'ALL'
               OR (w.occurrence = 'ODD'  AND ((extract(day FROM g.d)::int - 1) / 7 + 1) % 2 = 1)
               OR (w.occurrence = 'EVEN' AND ((extract(day FROM g.d)::int - 1) / 7 + 1) % 2 = 0)))
     AND NOT EXISTS (
       SELECT 1 FROM app.academic_calendar_event e
        WHERE e.tenant_id = p_tenant AND (e.institution_id = p_institution OR e.institution_id IS NULL)
          AND e.event_type LIKE '%HOLIDAY'
          AND g.d::date BETWEEN e.start_date AND e.end_date)
$$;

-- 3. Mark the existing register entries of an approved student leave.
CREATE OR REPLACE FUNCTION app.fn_student_leave_apply_attendance(p_tenant uuid, p_leave_request uuid, p_actor uuid)
RETURNS integer LANGUAGE plpgsql SECURITY INVOKER SET search_path = pg_catalog, app AS $$
DECLARE v_count integer;
BEGIN
  UPDATE app.attendance_entry ae
     SET status = 'ON_APPROVED_LEAVE', status_before_leave_adjustment = 'ABSENT',
         recorded_via = 'LEAVE_ADJUSTMENT', leave_request_id = lr.leave_request_id, updated_by = p_actor
    FROM app.leave_request lr, app.attendance_session s
   WHERE lr.tenant_id = p_tenant AND lr.leave_request_id = p_leave_request
     AND lr.status = 'APPROVED' AND lr.for_enrollment_id IS NOT NULL
     AND ae.tenant_id = lr.tenant_id AND ae.enrollment_id = lr.for_enrollment_id AND ae.status = 'ABSENT'
     AND s.tenant_id = ae.tenant_id AND s.institution_id = ae.institution_id
     AND s.attendance_session_id = ae.attendance_session_id
     AND s.attendance_date BETWEEN lr.start_date AND lr.end_date
     AND NOT app.fn_attendance_scope_is_term_locked(s.tenant_id, s.institution_id, s.section_id, s.subject_group_id);
  GET DIAGNOSTICS v_count = ROW_COUNT;
  RETURN v_count;
END $$;

-- 4. Entries written after the approval.
CREATE OR REPLACE FUNCTION app.fn_attendance_entry_student_leave() RETURNS trigger
LANGUAGE plpgsql SECURITY INVOKER SET search_path = pg_catalog, app AS $$
DECLARE v_leave uuid;
BEGIN
  IF NEW.status <> 'ABSENT' OR NEW.recorded_via NOT IN ('MANUAL', 'BULK_UPLOAD', 'OFFLINE_SYNC') THEN
    RETURN NEW;
  END IF;
  SELECT lr.leave_request_id INTO v_leave
    FROM app.attendance_session s
    JOIN app.leave_request lr ON lr.tenant_id = s.tenant_id AND lr.for_enrollment_id = NEW.enrollment_id
                             AND lr.status = 'APPROVED'
                             AND s.attendance_date BETWEEN lr.start_date AND lr.end_date
   WHERE s.tenant_id = NEW.tenant_id AND s.attendance_session_id = NEW.attendance_session_id
   ORDER BY lr.start_date
   LIMIT 1;
  IF v_leave IS NOT NULL THEN
    NEW.status := 'ON_APPROVED_LEAVE';
    NEW.status_before_leave_adjustment := 'ABSENT';
    NEW.recorded_via := 'LEAVE_ADJUSTMENT';
    NEW.leave_request_id := v_leave;
  END IF;
  RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS trg_attendance_entry_student_leave ON app.attendance_entry;
CREATE TRIGGER trg_attendance_entry_student_leave BEFORE INSERT OR UPDATE ON app.attendance_entry
  FOR EACH ROW EXECUTE FUNCTION app.fn_attendance_entry_student_leave();

GRANT EXECUTE ON FUNCTION app.fn_student_leave_school_days(uuid, uuid, date, date) TO edu_app;
GRANT EXECUTE ON FUNCTION app.fn_student_leave_apply_attendance(uuid, uuid, uuid) TO edu_app;

COMMIT;
