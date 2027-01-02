import { useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { Form, Button, DateField, Modal, Notice } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { FileDrop } from "../../../components/common/FileDrop";

type Props = {
  tenantId: string;
  institutionId: string;
  enrollmentId: string;
  onClose: () => void;
  onSubmitted: () => void;
};

export default function MedicalExemptionModal({
  tenantId,
  institutionId,
  enrollmentId,
  onClose,
  onSubmitted,
}: Props) {
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!file || !startDate || !endDate) {
      setError("Choose the medical certificate and exemption dates.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      const data = new FormData();
      data.append("file", file);
      data.append("purpose", "ATTENDANCE_MEDICAL_EXEMPTION");
      data.append("institutionId", institutionId);
      const uploaded = await api.post("/api/tenants/" + tenantId + "/files", data, {
        headers: { "Content-Type": "multipart/form-data" },
      });
      if (uploaded.data.scanStatus !== "CLEAN" || uploaded.data.status !== "ACTIVE") {
        throw new Error(
          "The certificate must pass the file security scan before it can be submitted.",
        );
      }
      await api.post("/api/tenants/" + tenantId + "/attendance/medical-exemptions", {
        institutionId,
        enrollmentId,
        startDate,
        endDate,
        documentRef: uploaded.data.fileId,
      });
      onSubmitted();
      onClose();
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      isOpen
      onClose={onClose}
      size="md"
      title="Request a medical attendance exemption"
      description="Attach a scanned doctor's certificate. The request stays pending until it is reviewed."
    >
      <Form onSubmit={submit} className="app-form">
        {error && <Notice tone="danger">{error}</Notice>}
        <div className="app-form-grid">
          <DateField
            id="medical-from"
            label="From date"
            required
            value={startDate}
            onChange={(e) => setStartDate(e.target.value)}
          />
          <DateField
            id="medical-to"
            label="To date"
            required
            min={startDate || undefined}
            value={endDate}
            onChange={(e) => setEndDate(e.target.value)}
          />
        </div>
        <FileDrop
          label="Doctor's certificate"
          accept=".pdf,image/png,image/jpeg"
          onFile={setFile}
        />
        <footer className="app-modal__footer">
          <Button type="button" variant="secondary" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button type="submit" busy={busy}>
            Submit request
          </Button>
        </footer>
      </Form>
    </Modal>
  );
}
