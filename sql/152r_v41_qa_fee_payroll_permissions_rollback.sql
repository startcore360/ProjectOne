BEGIN;

DELETE FROM app.role_action ra
 USING app.role_definition rd
 WHERE ra.tenant_id = rd.tenant_id
   AND ra.role_definition_id = rd.role_definition_id
   AND rd.role_origin = 'STANDARD'
   AND ( (rd.base_standard_role = 'SCHOOL_ADMIN'      AND ra.action_code = 'PAYMENT_OFFLINE_RECORD')
      OR (rd.base_standard_role = 'SCHOOL_ACCOUNTANT' AND ra.action_code = 'STAFF_RECORD_VIEW') );

DELETE FROM ref.standard_role_action
 WHERE (role_code = 'SCHOOL_ADMIN'      AND action_code = 'PAYMENT_OFFLINE_RECORD')
    OR (role_code = 'SCHOOL_ACCOUNTANT' AND action_code = 'STAFF_RECORD_VIEW');

COMMIT;
