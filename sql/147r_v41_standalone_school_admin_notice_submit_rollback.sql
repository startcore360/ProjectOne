-- Rollback of 147: the standalone school's School Admin loses NOTICE_SUBMIT.
BEGIN;
DELETE FROM app.role_action ra
 USING app.role_definition rd, app.tenant_local t
 WHERE rd.tenant_id = ra.tenant_id AND rd.role_definition_id = ra.role_definition_id
   AND t.tenant_id = rd.tenant_id AND t.tenant_type = 'STANDALONE_SCHOOL'
   AND COALESCE(rd.base_standard_role, rd.role_code) = 'SCHOOL_ADMIN'
   AND ra.action_code = 'NOTICE_SUBMIT';
DROP FUNCTION IF EXISTS app.fn_standalone_school_grants();
DO $$
BEGIN
  IF to_regprocedure('app.fn_standalone_school_grants_pre147()') IS NOT NULL THEN
    ALTER FUNCTION app.fn_standalone_school_grants_pre147() RENAME TO fn_standalone_school_grants;
  END IF;
END $$;
COMMIT;
