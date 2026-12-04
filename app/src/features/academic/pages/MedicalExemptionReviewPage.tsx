import { useCallback, useState, useEffect, useRef } from "react";
import api from "../../../services/axios";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";
import { useAppSelector } from "../../../store/hooks";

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

export default function MedicalExemptionReviewPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const schoolTenant = useAppSelector((state) => state.auth.user?.tenantId);
  useEffect(() => {
    if (!schoolTenant) return;
    let active = true;
    institutionService.listInstitutions(schoolTenant).then((response) => { if (active) setInstitutions(response.items ?? []); }).catch(() => undefined);
    return () => { active = false; };
  }, [schoolTenant]);
  const [departmentId, setDepartmentId] = useState("");
  const [rows, setRows] = useState<Exemption[]>([]);
  const [notes, setNotes] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  const loadRef = useRef(0);
  useEffect(() => { loadRef.current++; setRows([]); }, [institutionId, departmentId]); // SEC-012: drop the previous scope at once
  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    const requestId = ++loadRef.current;
    setBusy(true);
    setError("");
    try {
      const response = await api.get<Exemption[]>("/api/tenants/" + tenantId + "/attendance/medical-exemptions", {
        params: { institutionId, departmentId: departmentId || undefined },
      });
      if (requestId !== loadRef.current) return;
      setRows(response.data);
    } catch (cause: unknown) {
      if (requestId !== loadRef.current) return;
      setError(cause instanceof Error ? cause.message : "Unable to load medical exemption requests.");
    } finally {
      if (requestId === loadRef.current) setBusy(false);
    }
  }, [tenantId, institutionId, departmentId]);

  async function downloadCertificate(row: Exemption) {
    if (!tenantId) return;
    setBusy(true);
    setError("");
    try {
      const response = await api.get<Blob>("/api/tenants/" + tenantId + "/files/" + row.document_ref + "/download", {
        responseType: "blob",
      });
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = "medical-certificate-" + row.attendance_medical_exemption_id;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
    } catch (cause: unknown) {
      setError(cause instanceof Error ? cause.message : "Unable to download the medical certificate.");
    } finally {
      setBusy(false);
    }
  }

  async function decide(row: Exemption, decision: "APPROVED" | "REJECTED") {
    if (!tenantId) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await api.post("/api/tenants/" + tenantId + "/attendance/medical-exemptions/" +
        row.attendance_medical_exemption_id + "/decision", {
        institutionId,
        decision,
        note: notes[row.attendance_medical_exemption_id]?.trim() || null,
      });
      setMessage("Medical exemption " + decision.toLowerCase() + ".");
      await load();
    } catch (cause: unknown) {
      setError(cause instanceof Error ? cause.message : "Unable to decide the medical exemption request.");
    } finally {
      setBusy(false);
    }
  }

  if (!tenantId) return <main className="app-page"><p>Loading account…</p></main>;
  return <main className="app-page">
    <header>
      <h1>Medical exemption review</h1>
      <p>Review doctor’s certificates and approve or reject each request. A decision cannot be made if the academic term is locked.</p>
    </header>
    <div className="form-grid">
      <InstitutionPicker id="academic-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
      <label>Department ID (blank for institution scope)<input value={departmentId} onChange={(event) => setDepartmentId(event.target.value)} /></label>
      <button type="button" disabled={busy || !institutionId} onClick={() => void load()}>Load requests</button>
    </div>
    {error && <p role="alert">{error}</p>}
    {message && <p role="status">{message}</p>}
    <div style={{ overflowX: "auto" }}>
      <table>
        <thead><tr><th>Student</th><th>Section</th><th>Absence period</th><th>Certificate reference</th><th>Status</th><th>Decision note</th><th>Actions</th></tr></thead>
        <tbody>
          {rows.map((row) => <tr key={row.attendance_medical_exemption_id}>
            <td>{row.full_name} ({row.student_code})</td>
            <td>{row.section_name}</td>
            <td>{row.start_date} – {row.end_date}</td>
            <td><button type="button" disabled={busy} onClick={() => void downloadCertificate(row)}>Download certificate</button></td>
            <td>{row.status}</td>
            <td>{row.status === "PENDING"
              ? <textarea value={notes[row.attendance_medical_exemption_id] ?? ""}
                  onChange={(event) => setNotes((current) => ({ ...current, [row.attendance_medical_exemption_id]: event.target.value }))}
                  maxLength={1000} />
              : row.decision_note ?? "—"}</td>
            <td>{row.status === "PENDING" && <>
              <button type="button" disabled={busy} onClick={() => void decide(row, "APPROVED")}>Approve</button>
              <button type="button" disabled={busy} onClick={() => void decide(row, "REJECTED")}>Reject</button>
            </>}</td>
          </tr>)}
          {rows.length === 0 && <tr><td colSpan={7}>No medical exemption requests loaded.</td></tr>}
        </tbody>
      </table>
    </div>
  </main>;
}
