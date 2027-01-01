import { useState, type FormEvent } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { Form, Button, Modal, Notice, TextAreaField } from "../../../design-system/components";

/**
 * Owner posts (School Admin, College Admin, Management) may not do a teacher's or officer's work,
 * such as marking attendance, unless they "step in" with a written reason (TPA-01..03). The step-in
 * is recorded and lasts about 30 minutes. The server decides; this dialog only collects the reason.
 */
export function StepInDialog({
  isOpen,
  tenantId,
  actionCode,
  workLabel,
  onClose,
  onSteppedIn,
}: {
  isOpen: boolean;
  tenantId: string;
  actionCode: string;
  /** Plain words for the job, for example "marking attendance". */
  workLabel: string;
  onClose: () => void;
  onSteppedIn: () => void;
}) {
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError("");
    try {
      await api.post(`/tenants/${tenantId}/handovers/step-ins`, {
        actionCode,
        reason: reason.trim(),
      });
      setReason("");
      onSteppedIn();
    } catch (cause) {
      setError(`${getApiErrorMessage(cause)} You have not stepped in yet.`);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      kicker="STEP IN"
      title={`Step in for ${workLabel}`}
      titleId="step-in-dialog-title"
      description={`This job normally belongs to a teacher or officer. You can do ${workLabel} yourself for about 30 minutes. Your reason is saved.`}
      size="md"
    >
      <Form onSubmit={submit} className="app-form">
        {error && <Notice tone="danger">{error}</Notice>}
        <TextAreaField
          id="step-in-dialog-reason"
          label="Why are you stepping in?"
          rows={3}
          required
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          hint="At least 5 letters."
          placeholder="For example: The class teacher is absent today."
        />
        <footer className="app-modal__footer">
          <Button type="button" variant="secondary" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button type="submit" busy={busy} disabled={reason.trim().length < 5}>
            Step in and continue
          </Button>
        </footer>
      </Form>
    </Modal>
  );
}

export default StepInDialog;
