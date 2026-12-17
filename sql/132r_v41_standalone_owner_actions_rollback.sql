BEGIN;
DROP TRIGGER IF EXISTS trg_standalone_owner_actions ON app.user_role_assignment;
DROP FUNCTION IF EXISTS app.fn_standalone_owner_assigned();
DROP FUNCTION IF EXISTS app.fn_grant_standalone_owner_actions(uuid, uuid, uuid);
-- Grants already given are left in place: some may have been held before this migration.
CREATE OR REPLACE FUNCTION app.fn_validate_merit_approval() RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog,app AS $$
DECLARE v_actor uuid; v_role text;
BEGIN
 IF NEW.status IN('APPROVED','PUBLISHED') AND OLD.status='PROVISIONAL' THEN
  v_actor:=NULLIF(current_setting('app.user_id',true),'')::uuid;
  IF NULLIF(current_setting('app.acting_for_role',true),'') IS NOT NULL THEN
   RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='MERIT_APPROVAL_NON_DELEGABLE';
  END IF;
  IF v_actor IS NULL THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='MERIT_APPROVAL_NON_DELEGABLE'; END IF;
  SELECT rd.role_code INTO v_role FROM app.user_role_assignment ura JOIN app.role_definition rd
   ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
   WHERE ura.tenant_id=NEW.tenant_id AND ura.user_account_id=v_actor AND ura.status='ACTIVE'
    AND ura.effective_from<=now() AND (ura.effective_to IS NULL OR ura.effective_to>now())
    AND rd.status='ACTIVE' AND rd.role_code IN('PRINCIPAL_COLLEGE','SCHOOL_PRINCIPAL','VICE_CHANCELLOR','PRODUCT_OWNER') LIMIT 1;
  IF v_role IS NULL OR EXISTS(SELECT 1 FROM app.delegation d WHERE d.tenant_id=NEW.tenant_id AND d.delegate_user_id=v_actor
    AND d.status='ACTIVE' AND d.starts_at<=now() AND d.ends_at>now()
    AND (d.process_code IS NULL OR d.process_code IN('ALL','MERIT_LIST_APPROVE')))
    OR NEW.approved_by_user_id IS DISTINCT FROM v_actor THEN
   RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='MERIT_APPROVAL_NON_DELEGABLE';
  END IF;
  NEW.approved_at:=now();
 ELSIF OLD.status IN('APPROVED','PUBLISHED')
   AND (NEW.approved_by_user_id IS DISTINCT FROM OLD.approved_by_user_id
        OR NEW.approved_at IS DISTINCT FROM OLD.approved_at) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='MERIT_APPROVAL_IMMUTABLE';
 END IF; RETURN NEW;
END $$;
COMMIT;
