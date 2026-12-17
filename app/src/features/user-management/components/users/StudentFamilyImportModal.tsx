import { useEffect, useId, useRef, useState, type FormEvent } from "react";
import { Button, DataTable, ErrorState, FileInput, Modal, Notice, SelectField, SkeletonText, TextAreaField } from "../../../../design-system/components";
import { useInstitutions } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { userManagementService, type ImportJobResponse, type ImportRowErrorResponse } from "../../api/userManagementService";
import { humanizeCode } from "../../labels";
import "../../userManagement.css";

export interface StudentFamilyImportModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onImportComplete: () => void;
}

export function StudentFamilyImportModal({ tenantId, isOpen, onClose, onImportComplete }: StudentFamilyImportModalProps) {
  const formId = `student-import-${useId()}`;
  const [institutionId, setInstitutionId] = useState("");
  const {
    institutions,
    loading: institutionsLoading,
    error: institutionsFailure,
    reload: reloadInstitutions,
  } = useInstitutions(tenantId, { enabled: isOpen });
  const [csvContent, setCsvContent] = useState("");
  const [templateLoading, setTemplateLoading] = useState(false);
  const [validating, setValidating] = useState(false);
  const [starting, setStarting] = useState(false);
  const pollerRef = useRef<number | null>(null);
  useEffect(() => () => { if (pollerRef.current !== null) window.clearInterval(pollerRef.current); }, []); // stop polling if the window goes away
  const [error, setError] = useState("");
  const [job, setJob] = useState<ImportJobResponse | null>(null);
  const [rowErrors, setRowErrors] = useState<ImportRowErrorResponse[]>([]);

  const selectedInstitution = institutions.find((item) => item.institutionId === institutionId);
  const templateKind = selectedInstitution?.institutionType === "COLLEGE" ? "College" : "School";

  const downloadTemplate = async () => {
    if (!institutionId) { setError("Choose a school or college first so we can give you the right template."); return; }
    setTemplateLoading(true); setError("");
    try {
      const { data } = await userManagementService.getStudentFamilyTemplate(tenantId, institutionId);
      const blob = new Blob([data.csvTemplate], { type: "text/csv;charset=utf-8;" });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url; link.download = data.filename || "student-family-template.csv";
      document.body.appendChild(link); link.click(); link.remove(); URL.revokeObjectURL(url);
    } catch (cause) { setError(`${getApiErrorMessage(cause)} Ask your institution admin or EDU 360 support if this keeps happening.`); }
    finally { setTemplateLoading(false); }
  };

  const selectFile = (files: File[]) => {
    const file = files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = (loadEvent) => setCsvContent(String(loadEvent.target?.result ?? ""));
    reader.onerror = () => setError("We could not read this file. Choose it again or paste the rows instead.");
    reader.readAsText(file);
  };

  const prevalidate = async (event: FormEvent) => {
    event.preventDefault();
    if (!institutionId) { setError("Choose the school or college these students belong to."); return; }
    if (!csvContent.trim()) { setError("Choose a CSV file or paste the rows before checking them."); return; }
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
    let polling = false; // never start a poll while the last one is still running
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
    if (validating || starting) return;
    setCsvContent(""); setJob(null); setRowErrors([]); setError(""); setInstitutionId("");
    onClose();
  };

  const finished = job?.status === "COMPLETED";
  const busy = validating || starting;

  const footer = finished ? (
    <Button onClick={close}>Done</Button>
  ) : (
    <>
      <Button variant="secondary" onClick={close} disabled={busy}>Cancel</Button>
      {!job ? (
        <Button type="submit" form={formId} busy={validating} disabled={!institutionId || !csvContent.trim()}>Check the rows</Button>
      ) : (
        <Button onClick={() => void startImport()} busy={starting} disabled={job.validRows === 0 || starting}>
          {starting ? `Importing ${job.validRows} ${job.validRows === 1 ? "row" : "rows"}…` : `Import ${job.validRows} valid ${job.validRows === 1 ? "row" : "rows"}`}
        </Button>
      )}
    </>
  );

  return (
    <Modal isOpen={isOpen} onClose={close} kicker="Student onboarding" title="Add students from a file" size="lg"
      closeOnBackdrop={!busy} footer={footer}
      description="Import student profiles, enrolments and up to two guardians per row. Each row is handled on its own, so a bad row does not stop the good ones.">
      <div className="app-stack">
        {institutionsLoading ? <div role="status" aria-busy="true" aria-label="Loading institutions"><SkeletonText lines={2} /></div> : institutionsFailure ? (
          <ErrorState title="Could not load institutions" message={getApiErrorMessage(institutionsFailure)}
            action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
        ) : (
          <SelectField autoSingle id="student-import-institution" label="School or College" required value={institutionId}
            onChange={(event) => { setInstitutionId(event.target.value); setJob(null); setCsvContent(""); setError(""); }}>
            <option value="">Choose an institution</option>
            {institutions.map((item) => <option key={item.institutionId} value={item.institutionId}>{item.institutionName} · {humanizeCode(item.institutionType)}</option>)}
          </SelectField>
        )}
        {selectedInstitution && <Notice tone="info" inline>{templateKind} template selected automatically for {selectedInstitution.institutionName}.</Notice>}
        <div className="um-document__head">
          <div><strong>1. Download the template</strong><p className="um-meta">School: Class and Section. College: Program, Program Year or Semester, and Section.</p></div>
          <Button variant="secondary" onClick={() => void downloadTemplate()} busy={templateLoading} disabled={!institutionId}>Download CSV</Button>
        </div>
        <form id={formId} onSubmit={prevalidate} className="app-stack">
          <FileInput id="student-import-file" label="2. Choose the CSV file" accept=".csv,text/csv" onChange={selectFile} />
          <TextAreaField id="student-family-csv" label="Or paste CSV text" rows={5} value={csvContent}
            onChange={(event) => setCsvContent(event.target.value)} placeholder="Paste the downloaded template with student and guardian rows." />
          {error && <Notice tone="danger" inline>{error}</Notice>}
        </form>
        {job && (
          <section className="app-stack" aria-live="polite">
            <h3>Check results</h3>
            <div className="app-stat-row">
              <div><span>Total</span><strong>{job.totalRows}</strong></div>
              <div><span>Valid</span><strong>{job.validRows}</strong></div>
              <div><span>Errors</span><strong>{job.errorRows}</strong></div>
            </div>
            {rowErrors.length > 0 && <DataTable headers={["Row", "Column", "What happened and what to do"]}>
              {rowErrors.map((item) => <tr key={item.id}><td>{item.rowNumber}</td><td>{item.fieldName || "Row"}</td><td>{item.errorMessage}</td></tr>)}
            </DataTable>}
            {job.status === "IMPORTING" && <Notice tone="info" inline>Importing now. The counts update as each row is saved.</Notice>}
            {finished && <Notice tone="success" inline>Import finished. {job.validRows} rows were created and {job.errorRows} rows need correcting. Read the row messages, fix those rows and import them again.</Notice>}
            <Notice tone="info" inline>Temporary passwords for the new students are not shown here. They are handed over once, on the sign-in sheet.</Notice>
          </section>
        )}
      </div>
    </Modal>
  );
}
