BEGIN;
DO $$
DECLARE
    wanted text[] := ARRAY['CATALOG_MANAGE', 'LIBRARY_CARD_ISSUE', 'BOOK_ISSUE_RETURN', 'RESERVATION_MANAGE',
        'FINE_COLLECT', 'FINE_WAIVE', 'INVENTORY_AUDIT', 'CERTIFICATE_APPROVE', 'CERTIFICATE_PREPARE', 'CERTIFICATE_REVOKE'];
BEGIN
    IF (SELECT count(*) FROM ref.standard_role_action
         WHERE role_code = 'SCHOOL_ADMIN' AND action_code = ANY(wanted) AND limited_to = 'Own institution') <> 10 THEN
        RAISE EXCEPTION 'SCHOOL_ADMIN_LIBRARY_CERTIFICATE_GAP: all ten actions must be granted for the own institution';
    END IF;
    IF EXISTS (SELECT 1 FROM ref.standard_role_action
                WHERE role_code = 'SCHOOL_ADMIN'
                  AND action_code IN ('CERTIFICATE_REQUEST', 'LIBRARY_VIEW_OWN', 'SALARY_INDIVIDUAL_VIEW', 'PAYROLL_APPROVE_TOTALS')) THEN
        RAISE EXCEPTION 'SCHOOL_ADMIN_GRANT_LEAK: personal or locked action granted';
    END IF;
    IF EXISTS (SELECT 1 FROM ref.standard_role_action
                WHERE role_code = 'COLLEGE_ADMIN'
                  AND action_code IN ('CATALOG_MANAGE', 'BOOK_ISSUE_RETURN', 'CERTIFICATE_APPROVE', 'CERTIFICATE_PREPARE')) THEN
        RAISE EXCEPTION 'COLLEGE_ADMIN_CHANGED: College Admin must not gain these actions';
    END IF;
    IF EXISTS (
        SELECT 1 FROM app.role_definition rd
          CROSS JOIN unnest(wanted) AS w(action_code)
         WHERE rd.role_origin = 'STANDARD' AND rd.base_standard_role = 'SCHOOL_ADMIN'
           AND NOT EXISTS (SELECT 1 FROM app.role_action ra
                            WHERE ra.tenant_id = rd.tenant_id AND ra.role_definition_id = rd.role_definition_id
                              AND ra.action_code = w.action_code)) THEN
        RAISE EXCEPTION 'SCHOOL_ADMIN_BACKFILL_GAP: an existing School Admin role definition lacks a new action';
    END IF;
END $$;
ROLLBACK;
