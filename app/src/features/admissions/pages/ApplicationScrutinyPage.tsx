import { useCallback, useEffect, useRef, useState } from "react";
import api from "../../../services/axios";
import { formatDay } from "../../../utils/dateUtils";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import {
  Button,
  DataTable,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  StatusBadge,
  TextField,
} from "../../../design-system/components";

type AdmissionDocument = { fileId: string; documentType: string; uploadedAt?: string };
type Applicant = {
  id: string;
  application_number: string;
  applicant_name: string;
  qualifying_marks_percent: number;
  verification_status: string;
  status: string;
  defect_notes?: string;
  documents_json?: string | AdmissionDocument[];
  application_fee_receipt_file_id?: string | null;
  fee_status?: string;
  email?: string;
  phone?: string;
  date_of_birth?: string | null;
  category?: string;
  submitted_at?: string | null;
};
type Decision = "VERIFIED" | "DEFECTIVE" | "REJECTED";

const DECISION_COPY: Record<
  Decision,
  { title: string; message: string; label: string; tone: "primary" | "danger"; done: string }
> = {
  VERIFIED: {
    title: "Verify this application?",
    message: "The applicant moves on to merit ranking.",
    label: "Verify",
    tone: "primary",
    done: "Application verified.",
  },
  DEFECTIVE: {
    title: "Ask for corrections?",
    message: "The applicant is told to fix the issues in your defect notes and resubmit.",
    label: "Request correction",
    tone: "primary",
    done: "Correction requested.",
  },
  REJECTED: {
    title: "Reject this application?",
    message: "The applicant is rejected and cannot continue in this cycle.",
    label: "Reject",
    tone: "danger",
    done: "Application rejected.",
  },
};

const DOCUMENT_NAMES: Record<string, string> = {
  PHOTO: "Photo",
  SUPPORTING_DOCUMENT: "Supporting document",
  APPLICATION_FEE_RECEIPT: "Application fee receipt",
  ADMISSION_FEE_RECEIPT: "Admission fee receipt",
};

const documents = (raw: Applicant["documents_json"]): AdmissionDocument[] => {
  try {
    const value = typeof raw === "string" ? JSON.parse(raw) : raw;
    return Array.isArray(value) ? value : [];
  } catch {
    return [];
  }
};

export default function ApplicationScrutinyPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const { institutions } = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [rows, setRows] = useState<Applicant[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [loading, setLoading] = useState(false);
  const [notes, setNotes] = useState<Record<string, string>>({});
  const [feeReferences, setFeeReferences] = useState<Record<string, string>>({});
  const [error, setError] = useState("");
  const [busy, setBusy] = useState("");

  const institutionRef = useRef(institutionId);
  useEffect(() => {
    institutionRef.current = institutionId;
    setRows([]);
    setLoaded(false);
  }, [institutionId]);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    const requested = institutionId;
    setLoading(true);
    setError("");
    try {
      const r = await api.get<Applicant[]>(`/tenants/${tenantId}/admissions/scrutiny`, {
        params: { institutionId },
      });
      if (institutionRef.current !== requested) return;
      setRows(r.data);
      setLoaded(true);
    } catch (e) {
      if (institutionRef.current === requested) setError(getApiErrorMessage(e));
    } finally {
      if (institutionRef.current === requested) setLoading(false);
    }
  }, [tenantId, institutionId]);

  // The queue loads as soon as the school is known, including a standalone school's only institution (QA-012).
  useEffect(() => {
    void load();
  }, [load]);

  const decide = async (a: Applicant, decision: Decision) => {
    const copy = DECISION_COPY[decision];
    if (decision === "DEFECTIVE" && !(notes[a.id] ?? a.defect_notes ?? "").trim()) {
      setError("Write the defect notes first so the applicant knows what to correct.");
      return;
    }
    const ok = await confirm({
      title: copy.title,
      message: `${a.applicant_name} (${a.application_number}). ${copy.message}`,
      confirmLabel: copy.label,
      confirmTone: copy.tone,
    });
    if (!ok) return;
    setBusy(a.id);
    setError("");
    try {
      await api.post(`/tenants/${tenantId}/admissions/applications/${a.id}/scrutiny`, {
        decision,
        defectNotes: notes[a.id] ?? "",
      });
      toast.success(copy.done);
      await load();
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy("");
    }
  };

  const download = async (fileId: string, documentType: string) => {
    setBusy(fileId);
    setError("");
    try {
      const response = await api.get(`/tenants/${tenantId}/files/${fileId}/download`, {
        responseType: "blob",
      });
      const url = window.URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = `${documentType}-${fileId}`;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.URL.revokeObjectURL(url);
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy("");
    }
  };

  const confirmApplicationFee = async (a: Applicant) => {
    const ok = await confirm({
      title: "Confirm the application fee?",
      message: `You are confirming that ${a.applicant_name}'s payment was verified.`,
      confirmLabel: "Confirm fee",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(a.id);
    setError("");
    try {
      await api.post(
        `/tenants/${tenantId}/admissions/applications/${a.id}/application-fee-confirmation`,
        { reference: feeReferences[a.id] ?? "" },
      );
      toast.success("Application fee confirmed.");
      await load();
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy("");
    }
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Application scrutiny"
        description="Check the applications that have been submitted. Review each applicant’s details and documents, then record the result of the verification."
      />
      {error && (
        <Notice tone="danger" onDismiss={() => setError("")}>
          {error}
        </Notice>
      )}
      <Panel title="Institution scope">
        <SelectField
          autoSingle
          id="scrutiny-institution"
          label="Institution"
          required
          value={institutionId}
          onChange={(e) => setInstitutionId(e.target.value)}
        >
          <option value="">Select an institution</option>
          {institutions.map((inst) => (
            <option key={inst.institutionId} value={inst.institutionId}>
              {inst.institutionName} ({inst.institutionCode})
            </option>
          ))}
        </SelectField>
        <div className="app-inline-actions">
          <Button onClick={() => void load()} busy={loading} disabled={!institutionId || loading}>
            Refresh applications
          </Button>
          {!institutionId && <span className="app-hint">Select an institution first.</span>}
        </div>
      </Panel>
      <Panel title="Applicant queue">
        <DataTable
          headers={["Applicant", "Status", "Documents", "Notes and fee", "Actions"]}
          loading={loading}
          loadingLabel="Loading applications"
          pagination={false}
          empty={rows.length === 0}
          emptyMessage={
            loaded
              ? "No applications are waiting for scrutiny."
              : "Select an institution to see its applications."
          }
        >
          {rows.map((a) => (
            <tr key={a.id}>
              <td>
                <strong>{a.applicant_name}</strong>
                <br />
                <span className="app-hint">
                  {a.application_number} · {a.qualifying_marks_percent}%
                </span>
                <details>
                  <summary>Applicant details</summary>
                  <span className="app-hint break-words">
                    {[
                      a.email,
                      a.phone,
                      a.date_of_birth && `Born ${formatDay(a.date_of_birth)}`,
                      a.category && `Category: ${a.category.charAt(0) + a.category.slice(1).toLowerCase()}`,
                      a.submitted_at && `Applied ${formatDay(a.submitted_at.slice(0, 10))}`,
                    ].filter(Boolean).join(" · ") || "No other details were given."}
                  </span>
                </details>
              </td>
              <td>
                <StatusBadge status={a.verification_status} />
                <br />
                <span className="app-hint">
                  Application fee:{" "}
                  {a.fee_status ? <StatusBadge status={a.fee_status} /> : "Pending"}
                </span>
              </td>
              <td>
                <div className="app-inline-actions">
                  {documents(a.documents_json).map((doc) => (
                    <Button
                      key={doc.fileId}
                      size="sm"
                      variant="secondary"
                      busy={busy === doc.fileId}
                      onClick={() => void download(doc.fileId, doc.documentType)}
                    >
                      {DOCUMENT_NAMES[doc.documentType] ?? doc.documentType} · Download
                    </Button>
                  ))}
                </div>
              </td>
              <td>
                <TextField
                  id={`defect-${a.id}`}
                  label="Defect notes"
                  value={notes[a.id] ?? a.defect_notes ?? ""}
                  onChange={(e) => setNotes((v) => ({ ...v, [a.id]: e.target.value }))}
                />
                {a.fee_status !== "CONFIRMED" && a.application_fee_receipt_file_id && (
                  <>
                    <TextField
                      id={`fee-reference-${a.id}`}
                      label="Verified payment reference"
                      required
                      value={feeReferences[a.id] ?? ""}
                      onChange={(e) => setFeeReferences((v) => ({ ...v, [a.id]: e.target.value }))}
                    />
                    <Button
                      size="sm"
                      variant="secondary"
                      busy={busy === a.id}
                      disabled={!feeReferences[a.id]?.trim() || Boolean(busy)}
                      onClick={() => void confirmApplicationFee(a)}
                    >
                      Confirm application fee
                    </Button>
                  </>
                )}
              </td>
              <td>
                <div className="app-inline-actions">
                  <Button
                    size="sm"
                    busy={busy === a.id}
                    disabled={Boolean(busy)}
                    onClick={() => void decide(a, "VERIFIED")}
                  >
                    Verify
                  </Button>
                  <Button
                    size="sm"
                    variant="secondary"
                    disabled={Boolean(busy)}
                    onClick={() => void decide(a, "DEFECTIVE")}
                  >
                    Request correction
                  </Button>
                  <Button
                    size="sm"
                    variant="danger"
                    disabled={Boolean(busy)}
                    onClick={() => void decide(a, "REJECTED")}
                  >
                    Reject
                  </Button>
                </div>
              </td>
            </tr>
          ))}
        </DataTable>
      </Panel>
      {dialog}
    </div>
  );
}
