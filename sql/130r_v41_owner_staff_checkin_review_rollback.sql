BEGIN;
DELETE FROM app.role_action ra USING app.role_definition rd
 WHERE rd.tenant_id = ra.tenant_id AND rd.role_definition_id = ra.role_definition_id
   AND rd.role_origin = 'STANDARD' AND rd.base_standard_role IN ('SCHOOL_ADMIN', 'COLLEGE_ADMIN')
   AND ra.action_code = 'STAFF_ATTENDANCE_CHECKIN_REVIEW';
DELETE FROM ref.standard_role_action
 WHERE role_code IN ('SCHOOL_ADMIN', 'COLLEGE_ADMIN') AND action_code = 'STAFF_ATTENDANCE_CHECKIN_REVIEW';
COMMIT;
