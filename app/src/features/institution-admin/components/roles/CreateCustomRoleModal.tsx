import { useEffect, useState, type FormEvent } from "react";
import { useTenantAccess } from "../../../profile/hooks/useTenantAccess";
import { PermissionPicker } from "./PermissionPicker";
import { Button, Modal, Notice, SelectField, TextField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { customRoleCodeFor } from "../../lib/roleOptions";
import {
  roleAssignmentService,
  type RoleDefinitionItem,
} from "../../api/roleAssignmentService";

export interface CreateCustomRoleModalProps {
  /** Existing roles that can be used as a starting point. */
  templates?: RoleDefinitionItem[];
  /** Permissions to start with, for example when copying a standard role. */
  initialActions?: string[];
  /** A standalone school only has school-level roles. */
  schoolOnly?: boolean;
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onCreated: (newRole: RoleDefinitionItem, inputRoleCode: string) => void;
}

export function CreateCustomRoleModal({
  tenantId,
  isOpen,
  onClose,
  onCreated,
  schoolOnly = false,
  initialActions,
  templates = [],
}: CreateCustomRoleModalProps) {
  const { permissions } = useTenantAccess();
  const [roleName, setRoleName] = useState("");
  const [roleLevel, setRoleLevel] = useState("COLLEGE");
  const [customScope, setCustomScope] = useState("INSTITUTION");
  const [actionCodes, setActionCodes] = useState<string[]>(initialActions?.length ? initialActions : ["USER_VIEW"]);
  useEffect(() => {
    if (isOpen) setActionCodes(initialActions?.length ? initialActions : ["USER_VIEW"]);
  }, [isOpen, initialActions]);
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [templateId, setTemplateId] = useState("");
  const [templateNote, setTemplateNote] = useState("");

  /** Tick the chosen role's permissions. Only those you hold can be given to someone else. */
  const applyTemplate = async (roleDefinitionId: string) => {
    setTemplateId(roleDefinitionId);
    setTemplateNote("");
    setError(null);
    if (!roleDefinitionId) { setActionCodes(["USER_VIEW"]); return; }
    try {
      const wanted = (await roleAssignmentService.getRole(tenantId, roleDefinitionId)).actionCodes ?? [];
      const held = permissions?.allowedActions ?? [];
      const ticked = wanted.filter((code) => held.includes(code));
      setActionCodes(ticked);
      const left = wanted.length - ticked.length;
      setTemplateNote(left > 0 ? `${ticked.length} permissions ticked. ${left} were left out because you do not hold them yourself.` : `${ticked.length} permissions ticked.`);
    } catch (err) {
      setError(getApiErrorMessage(err));
    }
  };

  const resetForm = () => {
    setTemplateId("");
    setTemplateNote("");
    setRoleName("");
    setRoleLevel("COLLEGE");
    setCustomScope("INSTITUTION");
    setActionCodes(["USER_VIEW"]);
    setError(null);
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    // The code is made from the name, so nobody has to invent one.
    const roleCode = customRoleCodeFor(roleName);
    if (!roleName.trim() || !roleCode) {
      setError("Please give the role a name.");
      return;
    }
    setCreating(true);
    setError(null);
    try {
      if (actionCodes.length === 0) {
        setError("Choose at least one permission.");
        setCreating(false);
        return;
      }

      const res = await roleAssignmentService.createCustomRole(tenantId, {
        roleCode: roleCode.trim().toUpperCase(),
        roleName: roleName.trim(),
        roleLevel: schoolOnly ? "SCHOOL" : roleLevel,
        customScope,
        actionCodes,
      });
      const code = roleCode.trim().toUpperCase();
      resetForm();
      onCreated(res, code);
      onClose();
    } catch (err: unknown) {
      setError(getApiErrorMessage(err));
    } finally {
      setCreating(false);
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={() => {
        resetForm();
        onClose();
      }}
      title="Create role"
      titleId="custom-role-modal-title"
      description="Name the role, then tick what it may do. You can only give permissions you hold yourself."
      size="lg"
    >
      {error && (
        <div style={{ marginBottom: "var(--space-3)" }}>
          <Notice tone="danger">{error}</Notice>
        </div>
      )}

      <form onSubmit={handleSubmit}>
        <div style={{ marginBottom: "var(--space-3)" }}>
          <TextField
            id="custom-role-name"
            label="Role name"
            required
            value={roleName}
            onChange={(e) => setRoleName(e.target.value)}
            placeholder="e.g. Lab Coordinator"
          />
        </div>

        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "var(--space-3)", marginBottom: "var(--space-3)" }}>
          <SelectField
            id="custom-role-level"
            label="Role Level"
            value={schoolOnly ? "SCHOOL" : roleLevel}
            onChange={(e) => setRoleLevel(e.target.value)}
          >
            {!schoolOnly && <option value="UNIVERSITY">University</option>}
            {!schoolOnly && <option value="COLLEGE">College</option>}
            <option value="SCHOOL">School</option>
          </SelectField>
          <SelectField
            id="custom-role-scope"
            label="Scope"
            value={customScope}
            onChange={(e) => setCustomScope(e.target.value)}
          >
            <option value="TENANT">Everywhere</option>
            <option value="INSTITUTION">Institution</option>
            <option value="DEPARTMENT">Department</option>
          </SelectField>
        </div>

        {templates.length > 0 && (
          <SelectField id="custom-role-template" label="Start from a template (optional)" value={templateId} onChange={(e) => void applyTemplate(e.target.value)}
            hint={templateNote || "Ticks that role's permissions. You can then add or remove any."}>
            <option value="">No template</option>
            {templates.map((role) => <option key={role.roleDefinitionId} value={role.roleDefinitionId ?? ""}>{role.roleName}</option>)}
          </SelectField>
        )}
        <h3 className="app-form-section__title">What this role may do</h3>
        <PermissionPicker idPrefix="role-new" available={permissions?.allowedActions ?? []} selected={actionCodes} onChange={setActionCodes} />

        <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)" }}>
          <Button
            type="button"
            variant="secondary"
            onClick={() => {
              resetForm();
              onClose();
            }}
            disabled={creating}
          >
            Cancel
          </Button>
          <Button type="submit" busy={creating}>
            Create role
          </Button>
        </div>
      </form>
    </Modal>
  );
}

export default CreateCustomRoleModal;
