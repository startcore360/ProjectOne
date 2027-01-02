BEGIN;
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM ref.standard_role_action
         WHERE role_code = 'SCHOOL_ADMIN'
           AND action_code = 'STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE'
           AND limited_to = 'Own institution'
    ) THEN
        RAISE EXCEPTION 'SCHOOL_ADMIN_GRANT_GAP_OR_SCOPE: attendance location management';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM ref.standard_role_action
         WHERE role_code = 'SCHOOL_ADMIN'
           AND action_code = 'FEE_STRUCTURE_CREATE'
           AND limited_to = 'Own institution'
    ) THEN
        RAISE EXCEPTION 'SCHOOL_ADMIN_GRANT_GAP_OR_SCOPE: fee structure creation';
    END IF;
    IF EXISTS (
        SELECT 1 FROM ref.standard_role_action
         WHERE role_code = 'SCHOOL_ADMIN'
           AND action_code = 'FEE_STRUCTURE_APPROVE'
    ) THEN
        RAISE EXCEPTION 'SCHOOL_ADMIN_GRANT_LEAK: fee structure approval remains Principal-only';
    END IF;
    IF EXISTS (
        SELECT 1
          FROM app.role_definition rd
          JOIN ref.standard_role_action sra ON sra.role_code = rd.base_standard_role
         WHERE rd.role_origin = 'STANDARD'
           AND rd.base_standard_role = 'SCHOOL_ADMIN'
           AND sra.action_code IN ('STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE', 'FEE_STRUCTURE_CREATE')
           AND NOT EXISTS (
                SELECT 1 FROM app.role_action ra
                 WHERE ra.tenant_id = rd.tenant_id
                   AND ra.role_definition_id = rd.role_definition_id
                   AND ra.action_code = sra.action_code
           )
    ) THEN
        RAISE EXCEPTION 'SCHOOL_ADMIN_BACKFILL_GAP: existing standard roles missing setup actions';
    END IF;
    IF EXISTS (
        SELECT 1 FROM ref.standard_role_action
         WHERE action_code = 'STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE'
           AND role_code NOT IN ('PRINCIPAL_COLLEGE', 'SCHOOL_PRINCIPAL', 'SCHOOL_ADMIN')
    ) THEN
        RAISE EXCEPTION 'ATTENDANCE_LOCATION_GRANT_LEAK: action granted outside approved roles';
    END IF;
END $$;
ROLLBACK;
