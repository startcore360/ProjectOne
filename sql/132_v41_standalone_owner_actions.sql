BEGIN;

-- Product Owner decision TPA-14 (2026-12-03): the owner of a STANDALONE school or college (a tenant-scoped
-- School Admin or College Admin) also holds these actions. University groups are not changed, so this is not
-- added to ref.standard_role_action: university College Admins copy that template too.
CREATE OR REPLACE FUNCTION app.fn_grant_standalone_owner_actions(p_tenant uuid, p_role_definition uuid, p_actor uuid)
RETURNS void LANGUAGE sql SECURITY INVOKER SET search_path = pg_catalog, app, ref AS $$
  INSERT INTO app.role_action (tenant_id, role_action_id, role_definition_id, action_code, created_by, updated_by)
  SELECT p_tenant, gen_random_uuid(), p_role_definition, c.action_code, p_actor, p_actor
    FROM ref.action_catalog c
   WHERE c.action_code IN ('APPROVALS_INBOX', 'APPROVAL_DELEGATE', 'MESSAGE_SEND', 'CLASS_BROADCAST',
                           'APPLICATION_VERIFY', 'MERIT_LIST_GENERATE', 'MERIT_LIST_APPROVE', 'SEAT_ALLOCATE',
                           'PROGRAM_RULES_SET', 'GRADING_SCHEME_SET', 'SUBJECT_ALLOCATE', 'PROMOTION_RUN',
                           'PROMOTION_APPROVE', 'ROLLDOWN_VIEW')
     AND NOT EXISTS (SELECT 1 FROM app.role_action x
                      WHERE x.tenant_id = p_tenant AND x.role_definition_id = p_role_definition AND x.action_code = c.action_code);
$$;

CREATE OR REPLACE FUNCTION app.fn_standalone_owner_assigned() RETURNS trigger
LANGUAGE plpgsql SECURITY INVOKER SET search_path = pg_catalog, app AS $$
BEGIN
  IF NEW.scope_type = 'TENANT' AND NEW.status = 'ACTIVE'
     AND EXISTS (SELECT 1 FROM app.role_definition rd JOIN app.tenant_local t ON t.tenant_id = rd.tenant_id
                  WHERE rd.tenant_id = NEW.tenant_id AND rd.role_definition_id = NEW.role_definition_id
                    AND rd.role_origin = 'STANDARD' AND rd.role_code IN ('SCHOOL_ADMIN', 'COLLEGE_ADMIN')
                    AND t.tenant_type IN ('STANDALONE_SCHOOL', 'STANDALONE_COLLEGE')) THEN
    PERFORM app.fn_grant_standalone_owner_actions(NEW.tenant_id, NEW.role_definition_id, NEW.created_by);
  END IF;
  RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS trg_standalone_owner_actions ON app.user_role_assignment;
CREATE TRIGGER trg_standalone_owner_actions AFTER INSERT ON app.user_role_assignment
  FOR EACH ROW EXECUTE FUNCTION app.fn_standalone_owner_assigned();

-- Owners that already exist.
SELECT app.fn_grant_standalone_owner_actions(rd.tenant_id, rd.role_definition_id, rd.created_by)
  FROM app.role_definition rd
  JOIN app.tenant_local t ON t.tenant_id = rd.tenant_id
 WHERE rd.role_origin = 'STANDARD' AND rd.role_code IN ('SCHOOL_ADMIN', 'COLLEGE_ADMIN')
   AND t.tenant_type IN ('STANDALONE_SCHOOL', 'STANDALONE_COLLEGE')
   AND EXISTS (SELECT 1 FROM app.user_role_assignment u
                WHERE u.tenant_id = rd.tenant_id AND u.role_definition_id = rd.role_definition_id AND u.scope_type = 'TENANT');

-- The merit list guard also accepts that standalone owner. Everything else in it is unchanged.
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
    AND rd.status='ACTIVE' AND (rd.role_code IN('PRINCIPAL_COLLEGE','SCHOOL_PRINCIPAL','VICE_CHANCELLOR','PRODUCT_OWNER')
         OR (rd.role_code IN('SCHOOL_ADMIN','COLLEGE_ADMIN') AND ura.scope_type='TENANT')) LIMIT 1;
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
