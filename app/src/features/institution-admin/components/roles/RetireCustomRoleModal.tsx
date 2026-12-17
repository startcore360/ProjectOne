import { useState } from "react";
import { Button, Modal, Notice } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { roleAssignmentService, type RoleDefinitionItem } from "../../api/roleAssignmentService";

export interface RetireCustomRoleModalProps {
  tenantId: string;
  role: RoleDefinitionItem | null;
  onClose: () => void;
  onRetired: (retiredRole: RoleDefinitionItem) => void;
}

export function RetireCustomRoleModal({
  tenantId,
  role,
  onClose,
  onRetired,
}: RetireCustomRoleModalProps) {
  const [retiring, setRetiring] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (!role) return null;

  const close = () => {
    if (retiring) return;
    setError(null);
    onClose();
  };

  const handleRetire = async () => {
    if (!role.roleDefinitionId) return;
    setRetiring(true);
    setError(null);
    try {
      const res = await roleAssignmentService.retireCustomRole(tenantId, role.roleDefinitionId);
      onRetired(res);
      onClose();
    } catch (err: unknown) {
      setError(getApiErrorMessage(err));
    } finally {
      setRetiring(false);
    }
  };

  return (
    <Modal
      isOpen={!!role}
      onClose={close}
      kicker="Retire role"
      title={`Retire ${role.roleName}?`}
      description="Nobody new can be given this role. People who already hold it keep their history."
      titleId="retire-role-modal-title"
      size="sm"
      footer={
        <>
          <Button type="button" variant="secondary" onClick={close} disabled={retiring}>
            Cancel
          </Button>
          <Button type="button" variant="danger" onClick={handleRetire} busy={retiring}>
            Confirm retirement
          </Button>
        </>
      }
    >
      <div className="app-form">
        <p className="app-panel__status-label">
          Custom roles cannot be deleted, so the audit trail stays complete. Retiring the role stops
          new assignments and keeps every past assignment.
        </p>
        {error && (
          <Notice tone="danger" inline>
            {error}
          </Notice>
        )}
      </div>
    </Modal>
  );
}

export default RetireCustomRoleModal;
