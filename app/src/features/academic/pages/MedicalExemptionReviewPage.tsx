import { useCallback, useEffect, useRef, useState } from "react";
import api from "../../../services/axios";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useAppSelector } from "../../../store/hooks";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import {
  Button,
  DataTable,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAcademicLookups } from "../hooks/useAcademicLookups";

type Exemption = {
  attendance_medical_exemption_id: string;
  enrollment_id: string;
  student_profile_id: string;
  full_name: string;
  student_code: string;
  section_name: string;
  start_date: string;
  end_date: string;
  document_ref: string;
  status: "PENDING" | "APPROVED" | "REJECTED";
  requested_at: string;
  decision_note: string | null;
};

function formatDay(value: string): string {
  const parsed = new Date(`${value}T00:00:00`);
  return Number.isNaN(parsed.getTime()) ? value : parsed.toLocaleDateString();
}

export default function MedicalExemptionReviewPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const { institutions } = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [departmentId, setDepartmentId] = useState("");
  const { departments } = useAcademicLookups(tenantId, institutionId, ["departments"]);
  const [rows, setRows] = useState<Exemption[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [notes, setNotes] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const [actingId, setActingId] = useState("");
  const [error, setError] = useState("");

  const loadRef = useRef(0);
  useEffect(() => {
    loadRef.current++;
    setRows([]);
    setLoaded(false);
  }, [institutionId, departmentId]); // SEC-012: drop the previous scope at once
  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    const requestId = ++loadRef.current;
    setBusy(true);
    setError("");
    try {
      const response = await api.get<Exemption[]>(
        "/api/tenants/" + tenantId + "/attendance/medical-exemptions",
        {
          params: { institutionId, departmentId: departmentId || undefined },
        },
      );
      if (requestId !== loadRef.current) return;
      setRows(response.data);
      setLoaded(true);
    } catch (cause: unknown) {
      if (requestId !== loadRef.current) return;
      setError(getApiErrorMessage(cause));
    } finally {
      if (requestId === loadRef.current) setBusy(false);
    }
  }, [tenantId, institutionId, departmentId]);

  async function downloadCertificate(row: Exemption) {
    if (!tenantId) return;
    setActingId(row.attendance_medical_exemption_id);
    try {
      const response = await api.get<Blob>(
        "/api/tenants/" + tenantId + "/files/" + row.document_ref + "/download",
        {
          responseType: "blob",
        },
      );
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = "medical-certificate-" + row.attendance_medical_exemption_id;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
    } catch (cause: unknown) {
      toast.error(cause, { title: "Could not download the certificate" });
    } finally {
      setActingId("");
    }
  }

  async function decide(row: Exemption, decision: "APPROVED" | "REJECTED") {
    if (!tenantId) return;
    const approving = decision === "APPROVED";
    const ok = await confirm({
      title: approving ? "Approve this medical exemption?" : "Reject this medical exemption?",
      message: approving
        ? `${row.full_name}'s absence from ${formatDay(row.start_date)} to ${formatDay(row.end_date)} will count in the adjusted attendance percentage.`
        : `${row.full_name}'s request will be rejected and the absence stays counted.`,
      confirmLabel: approving ? "Approve" : "Reject",
      confirmTone: approving ? "primary" : "danger",
    });
    if (!ok) return;
    setActingId(row.attendance_medical_exemption_id);
    try {
      await api.post(
        "/api/tenants/" +
          tenantId +
          "/attendance/medical-exemptions/" +
          row.attendance_medical_exemption_id +
          "/decision",
        {
          institutionId,
          decision,
          note: notes[row.attendance_medical_exemption_id]?.trim() || null,
        },
      );
      toast.success(approving ? "Medical exemption approved." : "Medical exemption rejected.");
      await load();
    } catch (cause: unknown) {
      toast.error(cause, { title: "Could not save the decision" });
    } finally {
      setActingId("");
    }
  }

  if (!tenantId)
    return (
      <div className="app-page">
        <SkeletonCard />
      </div>
    );
  const needsInstitution = !institutionId ? "Choose an institution first." : "";
  return (
    <div className="app-page">
      <PageHeader
        title="Medical exemption review"
        description="Review doctor’s certificates and approve or reject each request. A decision cannot be made if the academic term is locked."
      />
      <Panel title="Which requests?" description="Choose where to look, then load the requests.">
        <div className="app-form-grid">
          <InstitutionPicker
            id="medical-review-institution"
            institutions={institutions}
            value={institutionId}
            onChange={(next) => {
              setInstitutionId(next);
              setDepartmentId("");
            }}
          />
          <SelectField
            id="medical-review-department"
            label="Department"
            value={departmentId}
            disabled={!institutionId || departments.length === 0}
            hint="Leave blank to see the whole institution."
            onChange={(event) => setDepartmentId(event.target.value)}
          >
            <option value="">Whole institution</option>
            {departments.map((item) => (
              <option key={item.departmentId} value={item.departmentId}>
                {item.departmentName}
              </option>
            ))}
          </SelectField>
        </div>
        <div className="app-inline-actions">
          <Button
            type="button"
            busy={busy && !actingId}
            disabled={busy || !institutionId}
            onClick={() => void load()}
          >
            Load requests
          </Button>
          {needsInstitution && <span className="app-hint">{needsInstitution}</span>}
        </div>
      </Panel>
      {error && (
        <ErrorState
          title="Requests could not be loaded"
          message={error}
          action={
            <Button variant="secondary" onClick={() => void load()}>
              Try again
            </Button>
          }
        />
      )}
      {!error && (
        <Panel title="Requests">
          {!loaded && !busy && (
            <Notice tone="info" inline>
              Choose where to look and select Load requests.
            </Notice>
          )}
          {(loaded || busy) && (
            <DataTable
              headers={[
                "Student",
                "Section",
                "Absence period",
                "Certificate",
                "Status",
                "Decision note",
                "Actions",
              ]}
              loading={busy && !loaded}
              loadingLabel="Loading medical exemption requests"
              empty={rows.length === 0}
              emptyMessage="No medical exemption requests for this selection."
            >
              {rows.map((row) => {
                const id = row.attendance_medical_exemption_id;
                const working = actingId === id;
                return (
                  <tr key={id}>
                    <td>
                      {row.full_name} ({row.student_code})
                    </td>
                    <td>{row.section_name}</td>
                    <td>
                      {formatDay(row.start_date)} – {formatDay(row.end_date)}
                    </td>
                    <td>
                      <Button
                        size="sm"
                        variant="secondary"
                        busy={working}
                        disabled={Boolean(actingId)}
                        onClick={() => void downloadCertificate(row)}
                      >
                        Download certificate
                      </Button>
                    </td>
                    <td>
                      <StatusBadge status={row.status} />
                    </td>
                    <td>
                      {row.status === "PENDING" ? (
                        <TextField
                          id={`medical-note-${id}`}
                          label="Note (optional)"
                          value={notes[id] ?? ""}
                          maxLength={1000}
                          onChange={(event) =>
                            setNotes((current) => ({ ...current, [id]: event.target.value }))
                          }
                        />
                      ) : (
                        (row.decision_note ?? "—")
                      )}
                    </td>
                    <td>
                      {row.status === "PENDING" && (
                        <div className="app-inline-actions">
                          <Button
                            size="sm"
                            busy={working}
                            disabled={Boolean(actingId)}
                            onClick={() => void decide(row, "APPROVED")}
                          >
                            Approve
                          </Button>
                          <Button
                            size="sm"
                            variant="danger"
                            disabled={Boolean(actingId)}
                            onClick={() => void decide(row, "REJECTED")}
                          >
                            Reject
                          </Button>
                        </div>
                      )}
                    </td>
                  </tr>
                );
              })}
            </DataTable>
          )}
        </Panel>
      )}
      {dialog}
    </div>
  );
}
