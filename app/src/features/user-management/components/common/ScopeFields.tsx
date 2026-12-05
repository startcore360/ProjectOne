import { useEffect, useState } from "react";
import { Button, SelectField } from "../../../../design-system/components";
import { useInstitutions } from "../../../../hooks";
import { institutionService, type DepartmentItem } from "../../../institution-admin/api/institutionService";
import type { ActingScope, ScopeType } from "../../api/userManagementService";

export interface ScopeFieldsProps {
  tenantId: string;
  scope: ActingScope;
  onChange: (next: ActingScope) => void;
  idPrefix: string;
}

export function ScopeFields({ tenantId, scope, onChange, idPrefix }: ScopeFieldsProps) {
  const [departments, setDepartments] = useState<DepartmentItem[]>([]);
  const [departmentsLoading, setDepartmentsLoading] = useState(false);
  const [departmentsError, setDepartmentsError] = useState("");
  // The institution list is shared and cached for the whole tab, so several pickers on one screen make one request.
  const {
    institutions,
    loading: institutionsLoading,
    error: institutionsFailure,
    reload: reloadInstitutions,
  } = useInstitutions(tenantId, { enabled: scope.scopeType !== "TENANT" });
  const lookupError = institutionsFailure
    ? "Institutions could not be loaded. Check your access and try again."
    : departmentsError;

  useEffect(() => {
    if (!tenantId || scope.scopeType !== "DEPARTMENT" || !scope.institutionId) {
      setDepartments([]);
      return;
    }
    let active = true;
    setDepartmentsLoading(true);
    setDepartmentsError("");
    institutionService.listDepartments(tenantId, scope.institutionId)
      .then((rows) => {
        if (active) setDepartments(Array.isArray(rows) ? rows : []);
      })
      .catch(() => {
        if (active) {
          setDepartments([]);
          setDepartmentsError("Departments could not be loaded for this institution. Check your access and try again.");
        }
      })
      .finally(() => {
        if (active) setDepartmentsLoading(false);
      });
    return () => { active = false; };
  }, [tenantId, scope.scopeType, scope.institutionId]);

  const handleScopeTypeChange = (scopeType: ScopeType) => {
    setDepartmentsError("");
    onChange({ scopeType });
  };

  const handleInstitutionChange = (institutionId: string) => {
    setDepartmentsError("");
    setDepartments([]);
    onChange({ ...scope, institutionId, departmentId: undefined });
  };

  return (
    <div className="app-form-grid">
      <SelectField
        id={`${idPrefix}-scope-type`}
        label="Acting scope"
        value={scope.scopeType}
        onChange={(e) => handleScopeTypeChange(e.target.value as ScopeType)}
      >
        <option value="TENANT">Everyone (all institutions)</option>
        <option value="INSTITUTION">Institution</option>
        <option value="DEPARTMENT">Department</option>
      </SelectField>
      {scope.scopeType !== "TENANT" && (
        <SelectField autoSingle
          id={`${idPrefix}-institution-id`}
          label="Institution"
          required
          value={scope.institutionId ?? ""}
          disabled={institutionsLoading || institutions.length === 0}
          onChange={(e) => handleInstitutionChange(e.target.value)}
        >
          <option value="">
            {institutionsLoading ? "Loading institutions…" : "Choose an institution"}
          </option>
          {institutions.map((institution) => (
            <option key={institution.institutionId} value={institution.institutionId}>
              {institution.institutionName} · {institution.institutionCode}
            </option>
          ))}
        </SelectField>
      )}
      {scope.scopeType === "DEPARTMENT" && (
        <SelectField
          id={`${idPrefix}-department-id`}
          label="Department"
          required
          value={scope.departmentId ?? ""}
          disabled={!scope.institutionId || departmentsLoading || departments.length === 0}
          onChange={(e) => onChange({ ...scope, departmentId: e.target.value || undefined })}
        >
          <option value="">
            {!scope.institutionId
              ? "Choose an institution first"
              : departmentsLoading
                ? "Loading departments…"
                : "Choose a department"}
          </option>
          {departments.map((department) => (
            <option key={department.departmentId} value={department.departmentId}>
              {department.departmentName} · {department.departmentCode}
            </option>
          ))}
        </SelectField>
      )}
      {lookupError && (
        <p className="app-note" role="alert">
          {lookupError}{" "}
          {institutionsFailure ? (
            <Button size="sm" variant="secondary" onClick={() => void reloadInstitutions()}>Try again</Button>
          ) : null}
        </p>
      )}
      {!lookupError && scope.scopeType !== "TENANT" && !institutionsLoading && institutions.length === 0 && (
        <p className="app-note" role="status">No institutions are available in your current access scope.</p>
      )}
      {!lookupError && scope.scopeType === "DEPARTMENT" && scope.institutionId && !departmentsLoading && departments.length === 0 && (
        <p className="app-note" role="status">No departments are available for this institution.</p>
      )}
    </div>
  );
}

export default ScopeFields;
