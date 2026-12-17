import { useState } from "react";
import { useTenantAccess } from "../../../profile/hooks/useTenantAccess";
import { PermissionPicker } from "./PermissionPicker";
import { FormModal, SelectField, TextField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { customRoleCodeFor } from "../../lib/roleOptions";
import { roleAssignmentService, type RoleDefinitionItem } from "../../api/roleAssignmentService";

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
  const [actionCodes, setActionCodes] = useState<string[]>(
    initialActions?.length ? initialActions : ["USER_VIEW"],
  );
  // Opening the form (or opening it from another template) starts from those actions. Done while
  // rendering, so the form never shows the previous ticks for a frame.
  const [seenOpening, setSeenOpening] = useState<{ isOpen: boolean; initialActions: typeof initialActions }>({
    isOpen,
    initialActions,
  });
  if (seenOpening.isOpen !== isOpen || seenOpening.initialActions !== initialActions) {
    setSeenOpening({ isOpen, initialActions });
    if (isOpen) setActionCodes(initialActions?.length ? initialActions : ["USER_VIEW"]);
  }
  const [error, setError] = useState<string | null>(null);

  const [templateId, setTemplateId] = useState("");
  const [templateNote, setTemplateNote] = useState("");

  /** Tick the chosen role's permissions. Only those you hold can be given to someone else. */
  const applyTemplate = async (roleDefinitionId: string) => {
    setTemplateId(roleDefinitionId);
    setTemplateNote("");
    setError(null);
    if (!roleDefinitionId) {
      setActionCodes(["USER_VIEW"]);
      return;
    }
    try {
      const wanted =
        (await roleAssignmentService.getRole(tenantId, roleDefinitionId)).actionCodes ?? [];
      const held = permissions?.allowedActions ?? [];
      const ticked = wanted.filter((code) => held.includes(code));
      setActionCodes(ticked);
      const left = wanted.length - ticked.length;
      setTemplateNote(
        left > 0
          ? `${ticked.length} permissions ticked. ${left} were left out because you do not hold them yourself.`
          : `${ticked.length} permissions ticked.`,
      );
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

  const handleSubmit = async () => {
    // The code is made from the name, so nobody has to invent one.
    const roleCode = customRoleCodeFor(roleName);
    if (!roleName.trim() || !roleCode) {
      setError("Please give the role a name.");
      return;
    }
    if (actionCodes.length === 0) {
      setError("Choose at least one permission.");
      return;
    }
    setError(null);
    try {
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
    }
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={() => {
        resetForm();
        onClose();
      }}
      title="Create role"
      description="Name the role, then tick what it may do. You can only give permissions you hold yourself."
      size="lg"
      onSubmit={handleSubmit}
      submitLabel="Create role"
      error={error}
    >
      <TextField
        id="custom-role-name"
        label="Role name"
        required
        value={roleName}
        onChange={(e) => setRoleName(e.target.value)}
        placeholder="e.g. Lab Coordinator"
      />

      <div className="app-form-grid">
        <SelectField
          id="custom-role-level"
          label="Role level"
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
          {/* The server accepts only these two values; "Everywhere" and "Department" were refused (HTTP 400). */}
          <option value="INSTITUTION">{schoolOnly ? "This school" : "Institution"}</option>
          {!schoolOnly && <option value="UNIVERSITY_OFFICE">University office</option>}
        </SelectField>
      </div>

      {templates.length > 0 && (
        <SelectField
          id="custom-role-template"
          label="Start from a template (optional)"
          value={templateId}
          onChange={(e) => void applyTemplate(e.target.value)}
          hint={templateNote || "Ticks that role's permissions. You can then add or remove any."}
        >
          <option value="">No template</option>
          {templates.map((role) => (
            <option key={role.roleDefinitionId} value={role.roleDefinitionId ?? ""}>
              {role.roleName}
            </option>
          ))}
        </SelectField>
      )}
      <h3 className="app-form-section__title">What this role may do</h3>
      <PermissionPicker
        idPrefix="role-new"
        available={permissions?.allowedActions ?? []}
        selected={actionCodes}
        onChange={setActionCodes}
      />
    </FormModal>
  );
}

export default CreateCustomRoleModal;
