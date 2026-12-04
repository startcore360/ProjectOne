import { useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { Button, EmptyState, Notice, PageHeader, Panel, SelectField, TextField } from "../../../design-system/components";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";

type UploadResult = {
  attendance_bulk_upload_id: string;
  status: string;
  row_count: number;
  error_count: number;
  approval_request_id: string | null;
  rowErrors: Array<{ row: number; field: string; message: string }>;
};

function uploadStatusLabel(status: string) {
  return ({ STAGED: "Ready to apply", PENDING_APPROVAL: "Awaiting Principal approval", FAILED: "Needs correction", APPLIED: "Applied", REJECTED: "Rejected" } as Record<string,string>)[status] ?? status;
}

export default function AttendanceBulkUploadPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [csvContent, setCsvContent] = useState("");
  const [filename, setFilename] = useState("");
  const [result, setResult] = useState<UploadResult | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!tenantId) return;
    institutionService.listInstitutions(tenantId)
      .then((response) => setInstitutions(response?.items ?? []))
      .catch(() => setError("Institutions could not be loaded. Refresh or contact your institution administrator."));
  }, [tenantId]);

  async function downloadTemplate() {
    if (!tenantId || !institutionId) return;
    setBusy(true); setError(""); setMessage("");
    try {
      const response = await api.get(`/api/tenants/${tenantId}/academic/attendance/uploads/template`, { params: { institutionId } });
      const blob = new Blob([response.data.csv], { type: "text/csv;charset=utf-8" });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url; link.download = response.data.filename || "attendance_upload_template.csv"; link.click();
      URL.revokeObjectURL(url);
      setMessage("Attendance template downloaded. Fill in class/program, section/semester, date, student admission number and status.");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "The attendance template could not be downloaded. Contact your institution administrator.");
    } finally { setBusy(false); }
  }

  async function validate() {
    if (!tenantId || !institutionId || !csvContent.trim()) return;
    setBusy(true); setError(""); setMessage(""); setResult(null);
    try {
      const response = await api.post(`/api/tenants/${tenantId}/academic/attendance/uploads/validate`, { institutionId, csvContent });
      setResult(response.data);
      if (response.data.error_count > 0) setMessage("The whole file was checked. No attendance was applied; correct the listed rows and upload a clean file.");
      else if (response.data.status === "PENDING_APPROVAL") setMessage("The file passed validation and was sent to the Principal for approval. Attendance will be applied only after approval.");
      else setMessage("The file passed validation. Review the row count, then apply it to the open attendance registers.");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "The file could not be validated. Check the template and contact your institution administrator.");
    } finally { setBusy(false); }
  }

  async function apply() {
    if (!tenantId || !result) return;
    setBusy(true); setError(""); setMessage("");
    try {
      const response = await api.post(`/api/tenants/${tenantId}/academic/attendance/uploads/${result.attendance_bulk_upload_id}/apply`);
      setResult({ ...result, status: response.data.status });
      setMessage("Attendance upload applied to the validated registers. Contact your institution administrator if a student’s record still needs correction.");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "The upload was not applied. Refresh the validation and contact your institution administrator.");
    } finally { setBusy(false); }
  }

  return <main className="app-page">
    <PageHeader title="Bulk attendance upload" description="Use the shared import workflow. The whole CSV is validated first; a file with errors is not applied. Admin uploads go to the existing approval inbox." />
    {error && <Notice tone="danger">{error}</Notice>}
    {message && <Notice tone="success">{message}</Notice>}
    <Panel title="Choose an institution and template" description="Use the names shown in the downloaded template, not internal record IDs.">
      <div className="app-form-grid">
        <SelectField autoSingle id="attendance-upload-institution" label="School or college" required value={institutionId} onChange={(event) => { setInstitutionId(event.target.value); setResult(null); }}>
          <option value="">Choose an institution</option>
          {institutions.map((item) => <option key={item.institutionId} value={item.institutionId}>{item.institutionName}</option>)}
        </SelectField>
        <Button type="button" variant="secondary" disabled={!institutionId || busy} busy={busy} onClick={() => void downloadTemplate()}>Download CSV template</Button>
      </div>
    </Panel>
    <Panel title="Validate attendance CSV" description="Required columns: class, section, date, student_admission_number and status.">
      <div className="app-form">
        <TextField id="attendance-upload-csv" label="CSV file" type="file" accept=".csv,text/csv" disabled={busy}
          hint={filename || "Choose the completed CSV template."}
          onChange={async (event) => {
            const file = event.target.files?.[0];
            setFilename(file?.name ?? ""); setResult(null); setError(""); setMessage("");
            if (file && file.size > 10_485_760) { // FE-UX-011: same 10 MiB limit as the shared file box
              setCsvContent(""); setFilename(""); event.target.value = ""; setError("That file is too large. Choose a CSV no larger than 10 MB.");
              return;
            }
            setCsvContent(file ? await file.text() : "");
          }} />
        <div className="app-inline-actions"><Button type="button" disabled={!csvContent.trim() || !institutionId || busy} busy={busy} onClick={() => void validate()}>Validate whole file</Button></div>
      </div>
    </Panel>
    {result && <Panel title="Validation result" description="No rows are applied while validation errors remain.">
      <p>{result.row_count} rows checked · {result.error_count} rows with errors · Status: {uploadStatusLabel(result.status)}</p>
      {result.rowErrors.length > 0 ? <div role="alert"><h3>Rows to correct</h3><ul>{result.rowErrors.map((item, index) => <li key={index}>Row {item.row}: {item.message}</li>)}</ul></div>
        : <EmptyState title="No row errors" description="The file passed validation." />}
      {result.status === "STAGED" && result.error_count === 0 && <Button type="button" disabled={busy} busy={busy} onClick={() => void apply()}>Apply attendance upload</Button>}
      {result.status === "PENDING_APPROVAL" && <p>Awaiting the Principal’s decision in the shared Approvals inbox. You cannot approve your own upload.</p>}
    </Panel>}
  </main>;
}
