DO $$
BEGIN
  IF (SELECT count(*) FROM ref.standard_role_action
       WHERE role_code IN ('SCHOOL_ADMIN', 'COLLEGE_ADMIN') AND action_code = 'STAFF_ATTENDANCE_CHECKIN_REVIEW') <> 2 THEN
    RAISE EXCEPTION '130: both standalone owner roles must hold STAFF_ATTENDANCE_CHECKIN_REVIEW';
  END IF;
END $$;
