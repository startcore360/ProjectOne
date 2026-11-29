import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Button, DataTable, Modal, Notice, SelectField, TextAreaField } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";
import {
  userManagementService,
  type ImportJobResponse,
  type ImportRowErrorResponse,
} from "../../user-management/api/userManagementService";

const KIND = "STUDENT_FAMILIES";

export interface StudentImportModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onImportComplete: () => void;
}

/** Plain-words wrapper: what happened, whether anything was saved, what to do, who to ask. */
function friendlyFailure(action: "check" | "import", cause: unknown): string {
  const detail = getApiErrorMessage(cause);
  const saved = action === "check" ? "Nothing was added to your school yet." : "Some rows may already have been added. Open the Students list to see them before you try again.";
  return `${detail} ${saved} Try again in a minute. If it keeps happening, ask your School Admin, or contact EDU 360 support from the Support page and tell them what you were doing and the time.`;
}

export function StudentImportModal({ tenantId, isOpen, onClose, onImportComplete }: StudentImportModalProps) {
  const [csvContent, setCsvContent] = useState("");
  const [fileName, setFileName] = useState("");
  const [institutionId, setInstitutionId] = useState("");
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [institutionsError, setInstitutionsError] = useState("");
  const [busy, setBusy] = useState<"" | "template" | "check" | "import">("");
  const [error, setError] = useState<string | null>(null);
  const [job, setJob] = useState<ImportJobResponse | null>(null);
  const [rowErrors, setRowErrors] = useState<ImportRowErrorResponse[]>([]);
  const [finished, setFinished] = useState<ImportJobResponse | null>(null);

  useEffect(() => {
    if (!isOpen) return;
    let cancelled = false;
    setInstitutionsError("");
    institutionService.listInstitutions(tenantId)
      .then((response) => {
        if (cancelled) return;
        const items = response.items ?? [];
        setInstitutions(items);
        // A school or college has exactly one institution: no need to ask.
        if (items.length === 1) setInstitutionId(items[0].institutionId);
      })
      .catch((cause: unknown) => {
        if (!cancelled) {
          setInstitutionsError(
            `We could not load your institutions (${getApiErrorMessage(cause)}). Refresh the page. If this stays, contact EDU 360 support from the Support page.`,
          );
        }
      });
    return () => { cancelled = true; };
  }, [tenantId, isOpen]);

  const reset = () => {
    setJob(null);
    setRowErrors([]);
    setError(null);
    setFinished(null);
  };

  const downloadTemplate = async () => {
    setBusy("template");
    setError(null);
    try {
      const { data } = await userManagementService.getImportTemplate(tenantId, KIND);
      const blob = new Blob([data.csvTemplate], { type: "text/csv;charset=utf-8;" });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.setAttribute("download", "students_and_guardians_template.csv");
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
      URL.revokeObjectURL(url);
    } catch (cause) {
      setError(`We could not prepare the template. ${getApiErrorMessage(cause)} Try again. If it keeps happening, contact EDU 360 support from the Support page.`);
    } finally {
      setBusy("");
    }
  };

  const onFile = (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    if (!file) return;
    reset();
    setFileName(file.name);
    const reader = new FileReader();
    reader.onload = (e) => setCsvContent((e.target?.result as string) || "");
    reader.onerror = () => setError("We could not read this file. Save it again as CSV from Excel (File > Save As > CSV) and choose it again.");
    reader.readAsText(file);
  };

  const check = async () => {
    if (!institutionId) {
      setError("Choose the school or college these students will join, then check the file again.");
      return;
    }
    if (!csvContent.trim()) {
      setError("Choose your file first, or paste the rows into the box.");
      return;
    }
    setBusy("check");
    reset();
    try {
      const { data } = await userManagementService.createUserImport(tenantId, csvContent, institutionId, KIND);
      setJob(data);
      if (data.errorRows > 0) {
        const errorsRes = await userManagementService.listImportErrors(tenantId, data.importJobId);
        setRowErrors(errorsRes.data);
      }
    } catch (cause) {
      setError(friendlyFailure("check", cause));
    } finally {
      setBusy("");
    }
  };

  const start = async (mode: "CLEAN_ONLY" | "GOOD_ROWS_ONLY") => {
    if (!job) return;
    setBusy("import");
    setError(null);
    try {
      const { data } = await userManagementService.startImport(tenantId, job.importJobId, mode);
      setFinished(data);
      onImportComplete();
    } catch (cause) {
      setError(friendlyFailure("import", cause));
    } finally {
      setBusy("");
    }
  };

  const clean = job != null && job.errorRows === 0;
  const added = finished?.validRows ?? 0;
  const failedAfterCheck = finished ? Math.max(0, (finished.errorRows ?? 0) - (job?.errorRows ?? 0)) : 0;

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      kicker="ADD MANY STUDENTS"
      title="Add students and their guardians from a file"
      titleId="student-import-title"
      description="Fill one row per student in Excel, save as CSV and upload it. Guardians are added and linked automatically. We check everything first, and nothing is saved until you press Add."
      size="lg"
    >
      <div className="app-form-grid">
        <section aria-labelledby="si-step-1">
          <h3 id="si-step-1" style={{ fontSize: "0.9375rem", margin: 0 }}>1. Get the file</h3>
          <p style={{ color: "var(--color-text-muted)", fontSize: "0.8125rem", margin: "var(--space-1) 0 var(--space-2)" }}>
            Download the template, open it in Excel and replace the sample rows. Write the class and section exactly as in
            Setup &gt; Academic structure. Leave <strong>admissionNumber</strong> empty to have it created for you.
            Brothers and sisters can share the same guardian mobile number.
          </p>
          <Button type="button" variant="secondary" onClick={downloadTemplate} busy={busy === "template"}>
            Download template
          </Button>
        </section>

        <section aria-labelledby="si-step-2">
          <h3 id="si-step-2" style={{ fontSize: "0.9375rem", margin: "var(--space-3) 0 var(--space-1)" }}>2. Choose where they join</h3>
          <SelectField
            id="student-import-institution"
            label="School or college"
            value={institutionId}
            onChange={(e) => { setInstitutionId(e.target.value); reset(); }}
            disabled={institutions.length === 0}
          >
            <option value="">Select…</option>
            {institutions.map((item) => (
              <option key={item.institutionId} value={item.institutionId}>{item.institutionName}</option>
            ))}
          </SelectField>
          {institutionsError && <Notice tone="danger">{institutionsError}</Notice>}
        </section>

        <section aria-labelledby="si-step-3">
          <h3 id="si-step-3" style={{ fontSize: "0.9375rem", margin: "var(--space-3) 0 var(--space-1)" }}>3. Upload your file</h3>
          <label htmlFor="student-import-file" style={{ display: "block", fontSize: "0.8125rem", color: "var(--color-text-muted)", marginBottom: "var(--space-1)" }}>
            CSV file {fileName && <strong style={{ color: "var(--color-text)" }}>· {fileName}</strong>}
          </label>
          <input
            id="student-import-file"
            type="file"
            accept=".csv,text/csv"
            onChange={onFile}
            style={{
              width: "100%",
              padding: "var(--space-2)",
              borderRadius: "var(--radius-sm)",
              border: "1px solid var(--color-border-divider)",
              backgroundColor: "var(--color-bg-surface)",
              color: "var(--color-text)",
            }}
          />
          <details style={{ marginTop: "var(--space-2)" }}>
            <summary style={{ cursor: "pointer", fontSize: "0.8125rem" }}>No file? Paste the rows instead</summary>
            <TextAreaField
              id="student-import-text"
              label="CSV text"
              rows={4}
              value={csvContent}
              onChange={(e) => { setCsvContent(e.target.value); reset(); }}
              className="font-mono text-xs"
            />
          </details>
        </section>

        {error && <Notice tone="danger">{error}</Notice>}

        {!job && !finished && (
          <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)" }}>
            <Button type="button" variant="secondary" onClick={onClose} disabled={busy !== ""}>Cancel</Button>
            <Button type="button" onClick={check} busy={busy === "check"} disabled={!csvContent.trim() || !institutionId}>
              Check my file
            </Button>
          </div>
        )}

        {job && !finished && (
          <section aria-live="polite" style={{ borderTop: "1px solid var(--color-border-divider)", paddingTop: "var(--space-3)" }}>
            <h3 style={{ fontSize: "0.9375rem", margin: "0 0 var(--space-2)" }}>4. Check result</h3>
            {clean ? (
              <Notice tone="success" inline>
                All {job.totalRows} rows look good. Press Add to create {job.totalRows === 1 ? "the student" : "these students"} and link their guardians.
              </Notice>
            ) : (
              <Notice tone="warning">
                {job.validRows} of {job.totalRows} rows are ready. {job.errorRows} {job.errorRows === 1 ? "row needs" : "rows need"} fixing before they can be added.
                Read what to do next to each row below. You can add the ready rows now and upload the fixed rows later.
              </Notice>
            )}

            {rowErrors.length > 0 && (
              <div style={{ margin: "var(--space-3) 0" }}>
                <DataTable headers={["Row in your file", "What is wrong, and what to do"]} className="max-h-[220px] overflow-y-auto">
                  {rowErrors.map((err) => (
                    <tr key={err.id}>
                      <td><strong>Row {err.rowNumber}</strong><div style={{ color: "var(--color-text-muted)", fontSize: "0.75rem" }}>{err.fieldName || "row"}</div></td>
                      <td>{err.errorMessage}</td>
                    </tr>
                  ))}
                </DataTable>
                <p style={{ color: "var(--color-text-muted)", fontSize: "0.8125rem", marginTop: "var(--space-2)" }}>
                  Still stuck? Ask your School Admin, or contact EDU 360 support from the Support page and send them the row number.
                </p>
              </div>
            )}

            <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", flexWrap: "wrap" }}>
              <Button type="button" variant="secondary" onClick={() => { reset(); setCsvContent(""); setFileName(""); }} disabled={busy === "import"}>
                {clean ? "Choose another file" : "Fix my file first"}
              </Button>
              <Button
                type="button"
                busy={busy === "import"}
                disabled={job.validRows === 0}
                onClick={() => start(clean ? "CLEAN_ONLY" : "GOOD_ROWS_ONLY")}
              >
                {clean
                  ? `Add ${job.validRows} ${job.validRows === 1 ? "student" : "students"}`
                  : `Add the ${job.validRows} ready ${job.validRows === 1 ? "student" : "students"} now`}
              </Button>
            </div>
          </section>
        )}

        {finished && (
          <section aria-live="polite" style={{ borderTop: "1px solid var(--color-border-divider)", paddingTop: "var(--space-3)" }}>
            <Notice tone={failedAfterCheck > 0 ? "warning" : "success"} inline>
              {added} {added === 1 ? "student was" : "students were"} added with their guardians.
              {failedAfterCheck > 0 &&
                ` ${failedAfterCheck} could not be added at the last moment. Nothing half-finished was saved for them. Open the Students list, then upload those rows again.`}
            </Notice>
            <p style={{ color: "var(--color-text-muted)", fontSize: "0.8125rem" }}>
              Admission numbers were kept from your file or created for you. Next: set up fees so invoices can be raised for these students.
            </p>
            <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)" }}>
              <Link to="/finance/structures" onClick={onClose}>Set up fees</Link>
              <Button type="button" onClick={onClose}>Done</Button>
            </div>
          </section>
        )}
      </div>
    </Modal>
  );
}

export default StudentImportModal;
