-- 143: a standalone school's Management and Governing Body Approver can handle confidential grievances.
-- Before this only the Principal (and an Internal Complaints Committee, which a school does not have) could, so a
-- grievance about the Principal had nobody to handle it. Decision TPA-17 (option "Management as the fallback").
-- STANDALONE_SCHOOL tenants only: the grants are per-tenant app.role_action rows (same mechanism as 137/138) and the
-- confidentiality rule below checks the tenant type. Colleges, universities and university-group schools are unchanged.
-- The accused person and the accused's HOD stay excluded (PO-T05). Rollback: 143r_...
BEGIN;

-- Keep the 138 list as the base and add the grievance rows on top, so the long list is not copied again.
DO $$
BEGIN
  IF to_regprocedure('app.fn_standalone_school_grants_base()') IS NULL THEN
    ALTER FUNCTION app.fn_standalone_school_grants() RENAME TO fn_standalone_school_grants_base;
  END IF;
END $$;

CREATE OR REPLACE FUNCTION app.fn_standalone_school_grants() RETURNS TABLE (role_code text, action_code text)
LANGUAGE sql IMMUTABLE AS $$
  SELECT * FROM app.fn_standalone_school_grants_base()
  UNION
  SELECT * FROM (VALUES
    ('MANAGEMENT', 'GRIEVANCE_CASE_VIEW'), ('MANAGEMENT', 'GRIEVANCE_CASE_ASSIGN'),
    ('MANAGEMENT', 'GRIEVANCE_HEARING_MANAGE'), ('MANAGEMENT', 'GRIEVANCE_CASE_RESOLVE'),
    ('MANAGEMENT', 'GRIEVANCE_EVIDENCE_VIEW'), ('MANAGEMENT', 'GRIEVANCE_EVIDENCE_UPLOAD'),
    ('GOVERNING_BODY_APPROVER', 'GRIEVANCE_CASE_VIEW'), ('GOVERNING_BODY_APPROVER', 'GRIEVANCE_CASE_ASSIGN'),
    ('GOVERNING_BODY_APPROVER', 'GRIEVANCE_HEARING_MANAGE'), ('GOVERNING_BODY_APPROVER', 'GRIEVANCE_CASE_RESOLVE'),
    ('GOVERNING_BODY_APPROVER', 'GRIEVANCE_EVIDENCE_VIEW'), ('GOVERNING_BODY_APPROVER', 'GRIEVANCE_EVIDENCE_UPLOAD')
  ) AS v(role_code, action_code)
$$;

CREATE OR REPLACE FUNCTION app.fn_complaint_guard(p_tenant_id uuid,p_accused_user_id uuid,p_institution_id uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER
SET search_path=pg_catalog,app
AS $$
 SELECT CASE
  WHEN p_tenant_id IS NULL OR p_institution_id IS NULL
   OR NULLIF(current_setting('app.tenant_id',true),'') IS NULL
   OR NULLIF(current_setting('app.user_id',true),'') IS NULL
   OR p_tenant_id<>NULLIF(current_setting('app.tenant_id',true),'')::uuid THEN false
  WHEN p_accused_user_id IS NOT NULL AND p_accused_user_id=NULLIF(current_setting('app.user_id',true),'')::uuid THEN false
  WHEN p_accused_user_id IS NOT NULL AND EXISTS(
   SELECT 1
   FROM app.staff_profile accused
   JOIN app.staff_assignment accused_sa ON accused_sa.tenant_id=accused.tenant_id
    AND accused_sa.staff_profile_id=accused.staff_profile_id AND accused_sa.institution_id=p_institution_id
    AND accused_sa.department_id IS NOT NULL AND accused_sa.status='ACTIVE'
    AND accused_sa.effective_from<=current_date AND (accused_sa.effective_to IS NULL OR accused_sa.effective_to>=current_date)
   JOIN app.department d ON d.tenant_id=accused_sa.tenant_id AND d.department_id=accused_sa.department_id
    AND d.hod_staff_assignment_id IS NOT NULL AND d.status='ACTIVE'
   JOIN app.staff_assignment hod_sa ON hod_sa.tenant_id=d.tenant_id
    AND hod_sa.staff_assignment_id=d.hod_staff_assignment_id AND hod_sa.status='ACTIVE'
    AND hod_sa.effective_from<=current_date AND (hod_sa.effective_to IS NULL OR hod_sa.effective_to>=current_date)
   JOIN app.staff_profile hod ON hod.tenant_id=hod_sa.tenant_id AND hod.staff_profile_id=hod_sa.staff_profile_id
   WHERE accused.tenant_id=p_tenant_id AND accused.user_account_id=p_accused_user_id
    AND hod.user_account_id=NULLIF(current_setting('app.user_id',true),'')::uuid
  ) THEN false
  WHEN EXISTS(
   SELECT 1
   FROM app.user_active_role active
   JOIN app.user_role_assignment ura ON ura.tenant_id=active.tenant_id
    AND ura.user_account_id=active.user_account_id AND ura.user_role_assignment_id=active.user_role_assignment_id
   JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
   WHERE active.tenant_id=p_tenant_id
    AND active.user_account_id=NULLIF(current_setting('app.user_id',true),'')::uuid
    AND ura.status='ACTIVE' AND ura.effective_from<=now() AND (ura.effective_to IS NULL OR ura.effective_to>now())
    AND ura.scope_type='INSTITUTION' AND ura.institution_id=p_institution_id AND rd.status='ACTIVE'
    AND rd.role_origin='STANDARD' AND rd.base_standard_role=rd.role_code
    AND rd.is_sensitive_role=true
    AND rd.role_code IN ('INTERNAL_COMPLAINTS_COMMITTEE','PRINCIPAL_COLLEGE','SCHOOL_PRINCIPAL')
  ) THEN true
  -- 143: in a STANDALONE SCHOOL only, Management and the Governing Body Approver (tenant-wide posts) are the
  -- fallback when the Principal cannot handle a case (for example the Principal is the one accused).
  -- The accused and the accused's HOD are already excluded above, so a Management user who is accused sees nothing.
  WHEN app.fn_is_standalone_school(p_tenant_id) AND EXISTS(
   SELECT 1
   FROM app.user_active_role active
   JOIN app.user_role_assignment ura ON ura.tenant_id=active.tenant_id
    AND ura.user_account_id=active.user_account_id AND ura.user_role_assignment_id=active.user_role_assignment_id
   JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
   WHERE active.tenant_id=p_tenant_id
    AND active.user_account_id=NULLIF(current_setting('app.user_id',true),'')::uuid
    AND ura.status='ACTIVE' AND ura.effective_from<=now() AND (ura.effective_to IS NULL OR ura.effective_to>now())
    AND ura.scope_type='TENANT' AND rd.status='ACTIVE'
    AND rd.role_origin='STANDARD' AND rd.base_standard_role=rd.role_code
    AND rd.is_sensitive_role=true
    AND rd.role_code IN ('MANAGEMENT','GOVERNING_BODY_APPROVER')
  ) THEN true
  ELSE false
 END
$$;

SELECT app.fn_apply_standalone_school_actions(rd.tenant_id, rd.role_definition_id, rd.created_by)
  FROM app.role_definition rd
  JOIN app.tenant_local t ON t.tenant_id = rd.tenant_id
 WHERE t.tenant_type = 'STANDALONE_SCHOOL' AND rd.role_origin = 'STANDARD'
   AND COALESCE(rd.base_standard_role, rd.role_code) IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER');

COMMIT;
