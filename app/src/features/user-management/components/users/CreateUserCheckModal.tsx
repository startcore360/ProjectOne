import { useState } from "react";
import { FormModal, Notice } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { userManagementService, type ActingScope } from "../../api/userManagementService";
import { ScopeFields } from "../common/ScopeFields";

export interface CreateUserCheckModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
}

export function CreateUserCheckModal({ tenantId, isOpen, onClose }: CreateUserCheckModalProps) {
  const [scope, setScope] = useState<ActingScope>({ scopeType: "TENANT" });
  const [allowedMessage, setAllowedMessage] = useState<string | null>(null);
  const [deniedMessage, setDeniedMessage] = useState<string | null>(null);

  const runCheck = async () => {
    setAllowedMessage(null);
    setDeniedMessage(null);
    try {
      const { data } = await userManagementService.checkCreateUserAuthorization(tenantId, scope);
      setAllowedMessage(data.message);
    } catch (error) {
      setDeniedMessage(getApiErrorMessage(error));
    }
  };

  const close = () => {
    setScope({ scopeType: "TENANT" });
    setAllowedMessage(null);
    setDeniedMessage(null);
    onClose();
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={close}
      title="Check if I can create a user"
      description="This only checks whether you are allowed to create a user in the chosen scope. It does not create an account."
      cancelLabel="Close"
      submitLabel="Check authorization"
      onSubmit={runCheck}
      error={deniedMessage}
    >
      <ScopeFields tenantId={tenantId} scope={scope} onChange={setScope} idPrefix="create-check" label="Check for" />
      {allowedMessage && <Notice tone="success" inline>{allowedMessage}</Notice>}
      <p className="app-note">No account is created by this dialog, whatever the result.</p>
    </FormModal>
  );
}

export default CreateUserCheckModal;
