BEGIN;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM ref.standard_role_action
                    WHERE role_code = 'SCHOOL_ADMIN' AND action_code = 'TERM_LOCK' AND limited_to = 'Own institution') THEN
        RAISE EXCEPTION 'SCHOOL_ADMIN_TERM_LOCK: School Admin must hold TERM_LOCK for the own institution';
    END IF;
    IF EXISTS (SELECT 1 FROM ref.standard_role_action
                WHERE action_code = 'TERM_LOCK'
                  AND role_code NOT IN ('SCHOOL_ADMIN','SCHOOL_PRINCIPAL','PRINCIPAL_COLLEGE','UNIVERSITY_ADMIN')) THEN
        RAISE EXCEPTION 'TERM_LOCK_LEAK: TERM_LOCK granted outside the approved roles';
    END IF;
    IF EXISTS (
        SELECT 1 FROM app.role_definition rd
         WHERE rd.role_origin = 'STANDARD' AND rd.base_standard_role = 'SCHOOL_ADMIN'
           AND NOT EXISTS (SELECT 1 FROM app.role_action ra
                            WHERE ra.tenant_id = rd.tenant_id AND ra.role_definition_id = rd.role_definition_id
                              AND ra.action_code = 'TERM_LOCK')) THEN
        RAISE EXCEPTION 'SCHOOL_ADMIN_TERM_LOCK: an existing School Admin role definition lacks TERM_LOCK';
    END IF;
END $$;
ROLLBACK;
