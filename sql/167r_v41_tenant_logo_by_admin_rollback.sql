-- Rollback of 167. Logos already saved stay; the platform team can still change them.
BEGIN;
DROP FUNCTION IF EXISTS platform.fn_set_own_tenant_logo(uuid,uuid,text,text);
COMMIT;
