-- EDU 360 V4.1 - a School or College Admin sets their own logo (TPA-28).
-- edu_app stays read-only on platform.tenant. This function changes only the three logo columns, and only of the
-- tenant whose session it runs in. Who may call it is checked by the API (TenantLogoService).
-- Returns the file id of the logo it replaced. All three values null removes the logo.
-- Additive and repeatable. Rollback: 167r_v41_tenant_logo_by_admin_rollback.sql.
BEGIN;

CREATE OR REPLACE FUNCTION platform.fn_set_own_tenant_logo(
  p_tenant_id uuid, p_file_id uuid, p_storage_key text, p_content_type text)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, platform
AS $logo$
DECLARE
  v_old uuid;
BEGIN
  IF p_tenant_id IS NULL
     OR p_tenant_id IS DISTINCT FROM NULLIF(current_setting('app.tenant_id', true), '')::uuid THEN
    RAISE EXCEPTION 'TENANT_LOGO_CONTEXT_MISMATCH' USING ERRCODE = '42501';
  END IF;
  SELECT branding_logo_file_ref INTO v_old FROM platform.tenant WHERE tenant_id = p_tenant_id FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'TENANT_NOT_FOUND' USING ERRCODE = 'P0002';
  END IF;
  UPDATE platform.tenant
     SET branding_logo_file_ref = p_file_id,
         branding_logo_storage_key = p_storage_key,
         branding_logo_content_type = p_content_type
   WHERE tenant_id = p_tenant_id;
  RETURN v_old;
END;
$logo$;

REVOKE ALL ON FUNCTION platform.fn_set_own_tenant_logo(uuid,uuid,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.fn_set_own_tenant_logo(uuid,uuid,text,text) TO edu_app;

COMMIT;
