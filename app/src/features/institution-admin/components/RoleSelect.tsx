import { useEffect, useState } from "react";
import { SelectField } from "../../../design-system/components";
import { institutionService } from "../api/institutionService";
import { roleAssignmentService, type RoleDefinitionItem } from "../api/roleAssignmentService";
import { selectableRoles } from "../lib/roleOptions";

export interface RoleSelectProps {
  id: string;
  label: string;
  tenantId: string;
  /** The selected roleCode ("" = no role yet). */
  value: string;
  onChange: (roleCode: string) => void;
  hint?: string;
  disabled?: boolean;
  required?: boolean;
  emptyLabel?: string;
}

/**
 * Choose a role by its NAME ("Class Teacher"), never by typing its code. The list is the tenant's own roles,
 * so a school never sees college roles. If the list cannot be loaded the only choice is "no role yet" and the
 * person can assign one afterwards; nobody is ever asked to guess a code.
 */
export function RoleSelect({
  id,
  label,
  tenantId,
  value,
  onChange,
  hint,
  disabled,
  required,
  emptyLabel = "No role yet (assign later)",
}: RoleSelectProps) {
  const [roles, setRoles] = useState<RoleDefinitionItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!tenantId) return undefined;
    let active = true;
    setLoading(true);
    setFailed(false);
    Promise.all([
      // Wrapped so a failing or missing lookup can only mean "no roles listed", never a broken form.
      Promise.resolve().then(() => roleAssignmentService.listRoles(tenantId)),
      Promise.resolve()
        .then(() => institutionService.getHierarchy(tenantId))
        .then((h) => h.tenantType as string)
        .catch(() => null),
    ])
      .then(([list, tenantType]) => {
        if (active) setRoles(selectableRoles(list ?? [], tenantType));
      })
      .catch(() => {
        if (active) {
          setRoles([]);
          setFailed(true);
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId]);

  return (
    <SelectField
      id={id}
      label={label}
      required={required}
      disabled={disabled || loading}
      value={value}
      onChange={(event) => onChange(event.target.value)}
      hint={failed ? "Roles could not be loaded. You can assign a role afterwards." : hint}
    >
      <option value="">{loading ? "Loading roles…" : emptyLabel}</option>
      {roles.map((role) => (
        <option key={role.roleCode} value={role.roleCode}>
          {role.roleName}
        </option>
      ))}
    </SelectField>
  );
}
