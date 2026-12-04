import { useEffect, useRef, useState, type FormEvent } from "react";
import { Badge, Button, DataTable, Modal, Notice, SelectField, SkeletonText, TextAreaField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type InstitutionItem } from "../../../institution-admin/api/institutionService";
import { userManagementService, type ImportJobResponse, type ImportRowErrorResponse } from "../../api/userManagementService";

export interface StudentFamilyImportModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onImportComplete: () => void;
}

export function StudentFamilyImportModal({ tenantId, isOpen, onClose, onImportComplete }: StudentFamilyImportModalProps) {
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [institutionsLoading, setInstitutionsLoading] = useState(false);
  const [institutionsError, setInstitutionsError] = useState("");
  const [csvContent, setCsvContent] = useState("");
  const [templateLoading, setTemplateLoading] = useState(false);
  const [validating, setValidating] = useState(false);
  const [starting, setStarting] = useState(false);
  const pollerRef = useRef<number | null>(null);
  useEffect(() => () => { if (pollerRef.current !== null) window.clearInterval(pollerRef.current); }, []); // FE-UX-003: stop polling if the window goes away
  const [error, setError] = useState("");
  const [job, setJob] = useState<ImportJobResponse | null>(null);
  const [rowErrors, setRowErrors] = useState<ImportRowErrorResponse[]>([]);

  useEffect(() => {
    if (!isOpen) return;
    let active = true;
    setInstitutionsLoading(true);
    setInstitutionsError("");
    institutionService.listInstitutions(tenantId)
      .then((result) => { if (active) setInstitutions(result.items ?? []); })
      .catch((cause: unknown) => { if (active) setInstitutionsError(getApiErrorMessage(cause)); })
      .finally(() => { if (active) setInstitutionsLoading(false); });
    return () => { active = false; };
  }, [tenantId, isOpen]);

  const selectedInstitution = institutions.find((item) => item.institutionId === institutionId);
  const templateKind = selectedInstitution?.institutionType === "COLLEGE" ? "College" : "School";

  const downloadTemplate = async () => {
    if (!institutionId) { setError("Choose a School or College first so the correct template is selected."); return; }
    setTemplateLoading(true); setError("");
    try {
      const { data } = await userManagementService.getStudentFamilyTemplate(tenantId, institutionId);
      const blob = new Blob([data.csvTemplate], { type: "text/csv;charset=utf-8;" });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url; link.download = data.filename || "student-family-template.csv";
      document.body.appendChild(link); link.click(); link.remove(); URL.revokeObjectURL(url);
    } catch (cause) { setError(`${getApiErrorMessage(cause)} Contact your Institution Admin or EDU 360 support if the problem continues.`); }
    finally { setTemplateLoading(false); }
  };

  const selectFile = (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = (loadEvent) => setCsvContent(String(loadEvent.target?.result ?? ""));
    reader.onerror = () => setError("We could not read this CSV file. Choose it again or paste the CSV text, then retry; contact EDU 360 support if it continues.");
    reader.readAsText(file);
  };

  const prevalidate = async (event: FormEvent) => {
    event.preventDefault();
    if (!institutionId) { setError("Choose the institution for these students. The institution determines School or College placement."); return; }
    if (!csvContent.trim()) { setError("Choose a CSV file or paste CSV content before pre-validating."); return; }
    setValidating(true); setError(""); setJob(null); setRowErrors([]);
    try {
      const { data } = await userManagementService.createUserImport(tenantId, csvContent, institutionId, "STUDENT_FAMILIES");
      setJob(data);
      if (data.errorRows > 0) {
        const result = await userManagementService.listImportErrors(tenantId, data.importJobId);
        setRowErrors(result.data);
      }
    } catch (cause) { setError(getApiErrorMessage(cause)); }
    finally { setValidating(false); }
  };

  const startImport = async () => {
    if (!job) return;
    setStarting(true); setError("");
    let polling = false; // FE-UX-003: never start a poll while the last one is still running
    const poller = window.setInterval(() => {
      if (polling) return;
      polling = true;
      void userManagementService.getImportJob(tenantId, job.importJobId)
        .then(({ data }) => setJob(data))
        .catch(() => { /* The import request remains authoritative; final failure is shown below. */ })
        .finally(() => { polling = false; });
    }, 1200);
    pollerRef.current = poller;
    try {
      const { data } = await userManagementService.startImport(tenantId, job.importJobId, "GOOD_ROWS_ONLY");
      setJob(data); onImportComplete();
    } catch (cause) { setError(getApiErrorMessage(cause)); }
    finally { window.clearInterval(poller); pollerRef.current = null; setStarting(false); }
  };

  const close = () => {
    setCsvContent(""); setJob(null); setRowErrors([]); setError("");
    onClose();
  };

  return (
    <Modal isOpen={isOpen} onClose={close} kicker="STUDENT ONBOARDING" title="Add students from a file" size="lg"
      description="Import student profiles, enrolments and up to two guardians per row. Each row is processed independently; invalid rows do not stop valid rows.">
      <div className="app-stack">
        {institutionsLoading ? <div role="status" aria-busy="true"><SkeletonText lines={2} /></div> : (
          <SelectField autoSingle id="student-import-institution" label="School or College *" required value={institutionId}
            onChange={(event) => { setInstitutionId(event.target.value); setJob(null); setCsvContent(""); setError(""); }}>
            <option value="">Choose institution</option>
            {institutions.map((item) => <option key={item.institutionId} value={item.institutionId}>{item.institutionName} · {item.institutionType}</option>)}
          </SelectField>
        )}
        {institutionsError && <Notice tone="danger">{institutionsError} Contact your Tenant Admin if the institution list remains unavailable.</Notice>}
        {selectedInstitution && <Notice tone="info" inline>{templateKind} template selected automatically for {selectedInstitution.institutionName}.</Notice>}
        <div className="app-row app-row--between">
          <div><strong>1. Download the correct template</strong><p className="app-muted">School: Class and Section. College: Program, Program Year or Semester, and Section.</p></div>
          <Button variant="secondary" onClick={() => void downloadTemplate()} busy={templateLoading} disabled={!institutionId}>Download CSV</Button>
        </div>
        <form onSubmit={prevalidate} className="app-stack">
          <label className="eds-field"><span>2. Choose CSV file</span><input type="file" accept=".csv,text/csv" onChange={selectFile} /></label>
          <TextAreaField id="student-family-csv" label="Or paste CSV text" rows={5} value={csvContent}
            onChange={(event) => setCsvContent(event.target.value)} placeholder="Paste the downloaded template with student and guardian rows." />
          {error && <Notice tone="danger">{error}</Notice>}
          {!job && <div className="app-row app-row--end"><Button type="submit" busy={validating} disabled={!institutionId || !csvContent.trim()}>Pre-validate rows</Button></div>}
        </form>
        {job && (
          <section className="app-stack" aria-live="polite">
            <h3>Import validation</h3>
            <div className="app-stat-row">
              <div><span>Total</span><strong>{job.totalRows}</strong></div>
              <div><span>Valid</span><strong>{job.validRows}</strong></div>
              <div><span>Errors</span><strong>{job.errorRows}</strong></div>
            </div>
            {rowErrors.length > 0 && <DataTable headers={["Row", "Column", "What happened and what to do"]}>
              {rowErrors.map((item) => <tr key={item.id}><td>{item.rowNumber}</td><td>{item.fieldName || "Row"}</td><td>{item.errorMessage}</td></tr>)}
            </DataTable>}
            {job.status === "IMPORTING" && <Notice tone="info" inline>Import in progress. The counts refresh as each independent row is committed.</Notice>}
            {job.status === "COMPLETED" ? <Notice tone="success">Import completed. {job.validRows} rows were created and {job.errorRows} rows need correction. Review the row messages and contact EDU 360 support if a row continues to fail.</Notice> : (
              <div className="app-row app-row--between">
                <Badge tone="neutral">GOOD ROWS ONLY</Badge>
                <Button onClick={() => void startImport()} busy={starting} disabled={job.validRows === 0 || starting}>Import {job.validRows} valid rows</Button>
              </div>
            )}
            <Notice tone="info" inline>Temporary student credentials are available through the one-time in-memory C1 sign-in-sheet handoff. The C1 sheet must consume that handoff; passwords are not shown here or stored in this screen.</Notice>
          </section>
        )}
      </div>
    </Modal>
  );
}
