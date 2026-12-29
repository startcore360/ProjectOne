import { useState } from "react";
import type { FormEvent } from "react";
import { Button, FileInput, Form, Modal, Notice } from "../../../design-system/components";
import { useFeedback } from "../../../hooks";
import api from "../../../services/axios";
import type { HomeworkItem } from "./HomeworkList";

/** The server's limits (FileService and FileContentInspector). */
const MAX_BYTES = 10 * 1024 * 1024;
const ACCEPT = ".pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.jpg,.jpeg,.png,.txt";
const FORM_ID = "homework-hand-in-form";

/** College students hand in one file for a piece of homework. It cannot be replaced afterwards. */
export function HandInModal({ tenantId, row, onClose, onDone }: {
  tenantId: string;
  row: HomeworkItem;
  onClose: () => void;
  onDone: () => void;
}) {
  const toast = useFeedback();
  const [file, setFile] = useState<File | null>(null);
  const [fileError, setFileError] = useState("");
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (busy) return;
    if (!file) {
      setFileError("Choose a file to hand in.");
      return;
    }
    setBusy(true);
    setFormError("");
    try {
      const body = new FormData();
      body.append("file", file);
      await api.post(`/api/tenants/${tenantId}/academic/assignments/${row.assignment_id}/submissions`, body, {
        params: { studentProfileId: row.student_profile_id, institutionId: row.institution_id },
        headers: { "Content-Type": "multipart/form-data" },
      });
      toast.success("Your homework is handed in.");
      onDone();
    } catch (cause) {
      setFormError(toast.formError(cause, "Your file could not be handed in. Try again."));
      setBusy(false);
    }
  }

  return (
    <Modal
      isOpen
      onClose={busy ? () => undefined : onClose}
      closeOnBackdrop={false}
      title={`Hand in: ${row.title}`}
      description="Check your file first. You can hand in only once."
      footer={
        <>
          <Button variant="secondary" disabled={busy} onClick={onClose}>Cancel</Button>
          <Button type="submit" form={FORM_ID} busy={busy} disabled={busy}>Hand in file</Button>
        </>
      }
    >
      <Form id={FORM_ID} onSubmit={submit} className="app-form" noValidate>
        {formError && <Notice tone="danger" onDismiss={() => setFormError("")}>{formError}</Notice>}
        <FileInput
          id="homework-file"
          label="Your file"
          required
          accept={ACCEPT}
          maxSizeBytes={MAX_BYTES}
          disabled={busy}
          hint="PDF, Word, Excel, PowerPoint, picture or text file, up to 10 MB."
          error={fileError || null}
          onChange={(files) => {
            setFile(files[0] ?? null);
            setFileError("");
          }}
        />
      </Form>
    </Modal>
  );
}
