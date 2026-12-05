import { useEffect, useState } from "react";
import {
  Button,
  ConfirmDialog,
  EmptyState,
  Modal,
  Notice,
  SkeletonText,
} from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { useTenantAccess } from "../../../profile/hooks/useTenantAccess";
import {
  roleAssignmentService,
  type RoleDefinitionItem,
  type StandardRoleDetail,
} from "../../api/roleAssignmentService";
import { PermissionPicker } from "./PermissionPicker";

type Props = {
  tenantId: string;
  role: RoleDefinitionItem | null;
  canManage: boolean;
  onClose: () => void;
  onSaved: (roleName: string) => void;
  onCopy: (actionCodes: string[]) => void;
};

const people = (count: number) => (count === 1 ? "1 person has" : `${count} people have`);

/**
 * What one role may do. Custom roles can be changed. A standard role can be changed by the admin of a
 * standalone school or college (not their own role) and put back to default; otherwise it is view-only.
 */
export function RolePermissionsModal({
  tenantId,
  role,
  canManage,
  onClose,
  onSaved,
  onCopy,
}: Props) {
  const { permissions } = useTenantAccess();
  const [selected, setSelected] = useState<string[] | null>(null);
  const [standard, setStandard] = useState<StandardRoleDetail | null>(null);
  const [confirm, setConfirm] = useState<"save" | "reset" | null>(null);
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  const roleId = role?.roleDefinitionId ?? "";
  const roleCode = role?.roleCode ?? "";
  const isStandard = role?.roleOrigin === "STANDARD";

  useEffect(() => {
    if (!roleId && !roleCode) return;
    let active = true;
    setSelected(null);
    setStandard(null);
    setConfirm(null);
    setError("");
    const request =
      isStandard && canManage
        ? roleAssignmentService.getStandardRole(tenantId, roleCode).then((detail) => {
            if (!active) return;
            setStandard(detail);
            setSelected(detail.actionCodes);
          })
        : roleAssignmentService.getRole(tenantId, roleId).then((detail) => {
            if (active) setSelected(detail.actionCodes ?? []);
          });
    request.catch((cause) => {
      if (active) setError(getApiErrorMessage(cause));
    });
    return () => {
      active = false;
    };
  }, [tenantId, roleId, roleCode, isStandard, canManage]);

  if (!role) return null;
  const editCustom = canManage && role.roleOrigin === "CUSTOM" && role.status !== "RETIRED";
  const editStandard = Boolean(standard?.editable);
  const editable = editCustom || editStandard;
  const ownRole = Boolean(standard?.reason?.includes("your own role"));
  const changed = Boolean(
    standard && selected && [...selected].sort().join() !== [...standard.actionCodes].sort().join(),
  );
  const description = editStandard
    ? "Tick or untick what this role may do. The change is only for your school."
    : editCustom
      ? "Tick what this role may do. You can only give permissions you hold yourself."
      : (standard?.reason ?? "You can view this role but not change it.");

  const run = async (work: () => Promise<unknown>) => {
    setSaving(true);
    setError("");
    try {
      await work();
      onSaved(role.roleName);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setSaving(false);
      setConfirm(null);
    }
  };

  if (confirm) {
    const reset = confirm === "reset";
    return (
      <ConfirmDialog
        isOpen
        onClose={() => setConfirm(null)}
        onConfirm={() =>
          void run(() =>
            reset
              ? roleAssignmentService.resetStandardRole(tenantId, role.roleCode)
              : roleAssignmentService.updateStandardRole(tenantId, role.roleCode, selected ?? []),
          )
        }
        title={reset ? `Reset ${role.roleName} to default?` : `Save changes to ${role.roleName}?`}
        message={`${reset ? "The role goes back to its standard permissions." : "The change applies straight away."} ${people(standard?.holderCount ?? 0)} this role.`}
        confirmLabel={reset ? "Reset to default" : "Save changes"}
        confirmTone={reset ? "danger" : "primary"}
        busy={saving}
      />
    );
  }

  return (
    <Modal
      isOpen
      onClose={onClose}
      title={`Permissions: ${role.roleName}`}
      size="lg"
      description={description}
    >
      <div className="app-form">
        {error && <Notice tone="danger">{error}</Notice>}
        {!selected && !error && <SkeletonText lines={5} />}
        {selected && editCustom && (
          <PermissionPicker
            idPrefix="role-edit"
            available={permissions?.allowedActions ?? []}
            selected={selected}
            onChange={setSelected}
          />
        )}
        {selected && editStandard && (
          <PermissionPicker
            idPrefix="role-standard"
            lockUnavailable
            available={standard?.editableActionCodes ?? []}
            selected={selected}
            onChange={setSelected}
          />
        )}
        {selected &&
          !editable &&
          (selected.length === 0 ? (
            <EmptyState title="No permissions" description="This role cannot do anything yet." />
          ) : (
            <PermissionPicker idPrefix="role-view" readOnly available={[]} selected={selected} />
          ))}
      </div>
      <footer className="app-modal__footer">
        <Button type="button" variant="secondary" onClick={onClose} disabled={saving}>
          Close
        </Button>
        {editStandard && (
          <Button
            type="button"
            variant="secondary"
            onClick={() => setConfirm("reset")}
            disabled={saving || !standard?.changedFromDefault}
          >
            Reset to default
          </Button>
        )}
        {editStandard && (
          <Button type="button" onClick={() => setConfirm("save")} disabled={saving || !changed}>
            Save changes
          </Button>
        )}
        {editCustom && (
          <Button
            type="button"
            onClick={() =>
              void run(() =>
                roleAssignmentService.updateRoleActions(tenantId, roleId, selected ?? []),
              )
            }
            busy={saving}
            disabled={!selected || selected.length === 0}
          >
            Save permissions
          </Button>
        )}
        {!editable && !ownRole && canManage && isStandard && selected && (
          <Button
            type="button"
            onClick={() =>
              onCopy(selected.filter((code) => (permissions?.allowedActions ?? []).includes(code)))
            }
          >
            Copy into a new role
          </Button>
        )}
      </footer>
    </Modal>
  );
}
