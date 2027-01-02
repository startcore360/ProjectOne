BEGIN;

DELETE FROM app.role_action ra
 USING app.role_definition rd
 WHERE ra.tenant_id = rd.tenant_id
   AND ra.role_definition_id = rd.role_definition_id
   AND rd.role_origin = 'STANDARD'
   AND rd.base_standard_role = 'SCHOOL_ADMIN'
   AND ra.action_code IN ('CATALOG_MANAGE', 'LIBRARY_CARD_ISSUE', 'BOOK_ISSUE_RETURN', 'RESERVATION_MANAGE',
        'FINE_COLLECT', 'FINE_WAIVE', 'INVENTORY_AUDIT', 'CERTIFICATE_APPROVE', 'CERTIFICATE_PREPARE', 'CERTIFICATE_REVOKE');

DELETE FROM ref.standard_role_action
 WHERE role_code = 'SCHOOL_ADMIN'
   AND action_code IN ('CATALOG_MANAGE', 'LIBRARY_CARD_ISSUE', 'BOOK_ISSUE_RETURN', 'RESERVATION_MANAGE',
        'FINE_COLLECT', 'FINE_WAIVE', 'INVENTORY_AUDIT', 'CERTIFICATE_APPROVE', 'CERTIFICATE_PREPARE', 'CERTIFICATE_REVOKE');

COMMIT;
