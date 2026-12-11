BEGIN;

DELETE FROM app.role_action ra
 USING app.role_definition rd
 WHERE ra.tenant_id = rd.tenant_id
   AND ra.role_definition_id = rd.role_definition_id
   AND rd.role_origin = 'STANDARD'
   AND rd.base_standard_role = 'SCHOOL_ADMIN'
   AND ra.action_code IN ('STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE', 'FEE_STRUCTURE_CREATE');

DELETE FROM ref.standard_role_action
 WHERE role_code = 'SCHOOL_ADMIN'
   AND action_code IN ('STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE', 'FEE_STRUCTURE_CREATE');

COMMIT;
