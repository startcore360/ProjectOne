import { useState } from "react";
import {
  FormModal,
  SelectField,
  TextAreaField,
  TextField,
} from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { rolldownService, type RolldownOverride } from "../../api/rolldownService";
import { useTenantAccess } from "../../../profile/hooks/useTenantAccess";
import { useResetOnChange } from "../../../../lib/useLoadStatus";

export interface RolldownOverrideModalProps {
  tenantId: string;
  isOpen: boolean;
  initialMissingRoleCode?: string;
  initialPermissionKind?: string;
  onClose: () => void;
  onCreated: (override: RolldownOverride) => void;
}

function toRoleCode(value: string): string {
  return value
    .trim()
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, "_")
    .replace(/^_+|_+$/g, "");
}

function formatRoleLabel(value: string): string {
  return value
    .replaceAll("_", " ")
    .toLowerCase()
    .replace(/\b\w/g, (letter) => letter.toUpperCase());
}

export function RolldownOverrideModal({
  tenantId,
  isOpen,
  initialMissingRoleCode,
  initialPermissionKind,
  onClose,
  onCreated,
}: RolldownOverrideModalProps) {
  const [missingRoleCode, setMissingRoleCode] = useState("VICE_CHANCELLOR");
  const [permissionKind, setPermissionKind] = useState("APPROVE");
  const [mode, setMode] = useState("ASSIGN");
  const [targetRoleCode, setTargetRoleCode] = useState("CONTROLLER_OF_EXAMINATIONS");
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const { permissions } = useTenantAccess();
  const activeRoleCode = permissions?.activeRoleCode;

  // Opening the form (or opening it for another missing role) fills in what it was opened for.
  useResetOnChange(isOpen ? `${initialMissingRoleCode ?? ""}|${initialPermissionKind ?? ""}` : null, () => {
    if (initialMissingRoleCode) setMissingRoleCode(initialMissingRoleCode);
    if (initialPermissionKind) setPermissionKind(initialPermissionKind);
  });

  const resetForm = () => {
    setMissingRoleCode("VICE_CHANCELLOR");
    setPermissionKind("APPROVE");
    setMode("ASSIGN");
    setTargetRoleCode("CONTROLLER_OF_EXAMINATIONS");
    setReason("");
    setError(null);
  };

  const handleSubmit = async () => {
    if (!activeRoleCode) {
      setError("Choose an active role before saving this override.");
      return;
    }
    if (!reason.trim() || reason.trim().length < 5 || reason.trim().length > 500) {
      setError("Enter a reason between 5 and 500 characters.");
      return;
    }
    setError(null);
    try {
      const res = await rolldownService.createOverride(tenantId, activeRoleCode, {
        missingRoleCode: missingRoleCode.trim().toUpperCase(),
        permissionKind,
        mode,
        targetRoleCode: mode === "ASSIGN" ? targetRoleCode.trim().toUpperCase() : undefined,
        reason: reason.trim(),
      });
      resetForm();
      onCreated(res);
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
      kicker="Role coverage settings"
      title="Set role coverage override"
      description="Approval responsibilities must always be assigned to an eligible role. Only eligible operational work can be withheld until a role is filled."
      size="md"
      onSubmit={handleSubmit}
      submitLabel="Save override"
      error={error}
    >
      <TextField
        id="missing-role-code"
        label="Role without a current holder"
        required
        value={formatRoleLabel(missingRoleCode)}
        onChange={(e) => setMissingRoleCode(toRoleCode(e.target.value))}
      />

      <div className="app-form-grid">
        <SelectField
          id="override-work-type"
          label="Work type"
          value={permissionKind}
          onChange={(e) => setPermissionKind(e.target.value)}
        >
          <option value="APPROVE">Approval</option>
          <option value="OTHER">Operational work</option>
        </SelectField>
        <SelectField
          id="override-handling-mode"
          label="Handling mode"
          value={mode}
          onChange={(e) => setMode(e.target.value)}
        >
          <option value="ASSIGN">Assign to a stand-in role</option>
          <option value="WITHHOLD" disabled={permissionKind === "APPROVE"}>
            Withhold operational work
          </option>
        </SelectField>
      </div>

      {mode === "ASSIGN" && (
        <TextField
          id="target-standin-role"
          label="Stand-in role"
          required
          value={formatRoleLabel(targetRoleCode)}
          onChange={(e) => setTargetRoleCode(toRoleCode(e.target.value))}
        />
      )}

      <TextAreaField
        id="override-statutory-reason"
        label="Reason for this change (5–500 characters)"
        required
        rows={3}
        maxLength={500}
        value={reason}
        onChange={(e) => setReason(e.target.value)}
        placeholder="Explain why this temporary role coverage change is necessary."
      />
    </FormModal>
  );
}

export default RolldownOverrideModal;
