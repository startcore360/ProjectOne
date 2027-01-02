import type { FormEvent } from "react";
import { Form, Button, Modal, Notice, TextField } from "../../../../design-system/components";

const BLANK_MESSAGE = "Enter a value. Spaces alone are not allowed.";

// Spaces-only input is not a value: show an inline error, and the parent never sends it.
function isBlankOnly(value: string): boolean {
  return value.length > 0 && value.trim().length === 0;
}

export interface CreateIntegrationTypeDraft {
  integrationTypeCode: string;
  description: string;
  allowedProviders: string;
}

export interface CreateIntegrationTypeModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (e: FormEvent<HTMLFormElement>) => void;
  createDraft: CreateIntegrationTypeDraft;
  setCreateDraft: React.Dispatch<React.SetStateAction<CreateIntegrationTypeDraft>>;
  creating: boolean;
  createError: string;
}

export function CreateIntegrationTypeModal({
  isOpen,
  onClose,
  onSubmit,
  createDraft,
  setCreateDraft,
  creating,
  createError,
}: CreateIntegrationTypeModalProps) {
  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      kicker="NEW INTEGRATION TYPE"
      title="Add integration type"
      titleId="integration-create-title"
      description="Adds a new allowed category to the platform catalogue."
      size="sm"
    >
      <Form onSubmit={onSubmit}>
        <TextField
          id="integration-code"
          label="Integration type code"
          required
          value={createDraft.integrationTypeCode}
          onChange={(e) => setCreateDraft({ ...createDraft, integrationTypeCode: e.target.value })}
          placeholder="e.g. SMS_DLT"
          error={isBlankOnly(createDraft.integrationTypeCode) ? BLANK_MESSAGE : undefined}
        />
        <TextField
          id="integration-description"
          label="Description"
          required
          value={createDraft.description}
          onChange={(e) => setCreateDraft({ ...createDraft, description: e.target.value })}
          placeholder="What this integration type covers"
          error={isBlankOnly(createDraft.description) ? BLANK_MESSAGE : undefined}
        />
        <TextField
          id="integration-providers"
          label="Allowed providers (comma-separated)"
          value={createDraft.allowedProviders}
          onChange={(e) => setCreateDraft({ ...createDraft, allowedProviders: e.target.value })}
          placeholder="e.g. TWILIO, MSG91"
        />
        {createError && <Notice tone="danger">{createError}</Notice>}
        <footer>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" busy={creating}>
            Create integration type
          </Button>
        </footer>
      </Form>
    </Modal>
  );
}
