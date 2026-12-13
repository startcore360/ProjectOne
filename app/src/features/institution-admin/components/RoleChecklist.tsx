import { useEffect, useState } from "react";
import { CheckboxField } from "../../../design-system/components";
import { institutionService } from "../api/institutionService";
import { roleAssignmentService, type RoleDefinitionItem } from "../api/roleAssignmentService";
import { selectableRoles } from "../lib/roleOptions";

export interface RoleChecklistProps {
  idPrefix: string;
  legend: string;
  tenantId: string;
  /** Selected role codes. Empty means "everyone". */
  value: string[];
  onChange: (roleCodes: string[]) => void;
  hint?: string;
  /** Optional filters only: when the role list cannot be loaded (a teacher may not list roles), show nothing instead of a warning. */
  hideWhenUnavailable?: boolean;
}

/**
 * Tick the roles an item is for, by NAME. Used where a person used to type a comma-separated list of role codes
 * ("STUDENT, CLASS_TEACHER, PRINCIPAL_COLLEGE"). Students and parents are included because notices reach them.
 */
export function RoleChecklist({
  idPrefix,
  legend,
  tenantId,
  value,
  onChange,
  hint,
  hideWhenUnavailable,
}: RoleChecklistProps) {
  const [roles, setRoles] = useState<RoleDefinitionItem[]>([]);
  // The last finished lookup, keyed by tenant: loading and failure are worked out from it, not reset by hand.
  const [settled, setSettled] = useState<{ tenantId: string; failed: boolean } | null>(null);
  const loading = settled?.tenantId !== tenantId;
  const failed = !loading && settled !== null && settled.failed;

  useEffect(() => {
    if (!tenantId) return undefined;
    let active = true;
    Promise.all([
      // Wrapped so a failing or missing lookup can only mean "no roles listed", never a broken form.
      Promise.resolve().then(() => roleAssignmentService.listRoles(tenantId)),
      Promise.resolve()
        .then(() => institutionService.getHierarchy(tenantId))
        .then((h) => h.tenantType as string)
        .catch(() => null),
    ])
      .then(([list, tenantType]) => {
        if (!active) return;
        setRoles(selectableRoles(list ?? [], tenantType, { includeLearners: true }));
        setSettled({ tenantId, failed: false });
      })
      .catch(() => {
        if (active) {
          setRoles([]);
          setSettled({ tenantId, failed: true });
        }
      });
    return () => {
      active = false;
    };
  }, [tenantId]);

  const toggle = (code: string, checked: boolean) =>
    onChange(checked ? [...value, code] : value.filter((item) => item !== code));

  if (failed && hideWhenUnavailable) return null;

  return (
    <fieldset className="app-checklist">
      <legend>{legend}</legend>
      {loading && <p className="app-field-hint">Loading roles…</p>}
      {failed && (
        <p className="app-field-hint">
          Roles could not be loaded, so this notice will go to everyone.
        </p>
      )}
      {!loading && !failed && (
        <div className="app-checklist__items">
          {roles.map((role) => (
            <CheckboxField
              key={role.roleCode}
              id={`${idPrefix}-${role.roleCode}`}
              label={role.roleName}
              checked={value.includes(role.roleCode)}
              onChange={(event) => toggle(role.roleCode, event.target.checked)}
            />
          ))}
        </div>
      )}
      <p className="app-field-hint">
        {hint ??
          (value.length === 0
            ? "Nothing ticked: everyone is included."
            : `${value.length} selected.`)}
      </p>
    </fieldset>
  );
}
