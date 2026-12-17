-- 147: a standalone school's School Admin can write notices that go to the Principal for approval.
-- 137 took away NOTICE_PUBLISH_INSTITUTION (decision TPA-16: "teachers, staff and the School Admin need the Principal")
-- but gave nothing back, so the School Admin could not create a notice at all. NOTICE_SUBMIT ("Write a notice for
-- Principal approval", ref.action_catalog) is the action TPA-16 implies. The API always sends such a notice for approval
-- and blocks self-approval. STANDALONE_SCHOOL tenants only, per-tenant app.role_action rows (same mechanism as 137/143).
-- Rollback: 147r_...
BEGIN;

-- Keep the current list as the base and add this row on top (143 already used the name ..._base).
DO $$
BEGIN
  IF to_regprocedure('app.fn_standalone_school_grants_pre147()') IS NULL THEN
    ALTER FUNCTION app.fn_standalone_school_grants() RENAME TO fn_standalone_school_grants_pre147;
  END IF;
END $$;

CREATE OR REPLACE FUNCTION app.fn_standalone_school_grants() RETURNS TABLE (role_code text, action_code text)
LANGUAGE sql IMMUTABLE AS $$
  SELECT * FROM app.fn_standalone_school_grants_pre147()
  UNION
  SELECT 'SCHOOL_ADMIN', 'NOTICE_SUBMIT'
$$;

-- Existing standalone schools get the row now; new ones get it when the role is assigned (137 trigger).
SELECT app.fn_apply_standalone_school_actions(rd.tenant_id, rd.role_definition_id, rd.created_by)
  FROM app.role_definition rd
  JOIN app.tenant_local t ON t.tenant_id = rd.tenant_id
 WHERE t.tenant_type = 'STANDALONE_SCHOOL' AND rd.role_origin = 'STANDARD';

COMMIT;
