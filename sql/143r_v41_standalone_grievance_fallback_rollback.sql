-- Rollback of 143: Management and the Governing Body Approver lose grievance access in standalone schools.
BEGIN;
DELETE FROM app.role_action ra
 USING app.role_definition rd, app.tenant_local t
 WHERE rd.tenant_id = ra.tenant_id AND rd.role_definition_id = ra.role_definition_id
   AND t.tenant_id = rd.tenant_id AND t.tenant_type = 'STANDALONE_SCHOOL'
   AND COALESCE(rd.base_standard_role, rd.role_code) IN ('MANAGEMENT', 'GOVERNING_BODY_APPROVER')
   AND ra.action_code IN ('GRIEVANCE_CASE_VIEW','GRIEVANCE_CASE_ASSIGN','GRIEVANCE_HEARING_MANAGE',
                          'GRIEVANCE_CASE_RESOLVE','GRIEVANCE_EVIDENCE_VIEW','GRIEVANCE_EVIDENCE_UPLOAD');
DROP FUNCTION IF EXISTS app.fn_standalone_school_grants();
DO $$
BEGIN
  IF to_regprocedure('app.fn_standalone_school_grants_base()') IS NOT NULL THEN
    ALTER FUNCTION app.fn_standalone_school_grants_base() RENAME TO fn_standalone_school_grants;
  END IF;
END $$;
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
  ELSE false
 END
$$;
COMMIT;
