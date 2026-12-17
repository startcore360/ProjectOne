import { useId, useState, type FormEvent } from "react";
import { Badge, Button, DataTable, ErrorState, Modal, Notice, SelectField, TextAreaField } from "../../../../design-system/components";
import { FileDrop } from "../../../../components/common/FileDrop";
import { useInstitutions } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  userManagementService,
  type ImportJobResponse,
  type ImportRowErrorResponse,
} from "../../api/userManagementService";
import "../../userManagement.css";

export interface BulkUploadModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onImportComplete: () => void;
}

export function BulkUploadModal({
  tenantId,
  isOpen,
  onClose,
  onImportComplete,
}: BulkUploadModalProps) {
  const formId = `bulk-upload-${useId()}`;
  const [csvContent, setCsvContent] = useState("");
  const [institutionId, setInstitutionId] = useState("");
  const {
    institutions,
    loading: institutionsLoading,
    error: institutionsFailure,
    reload: reloadInstitutions,
  } = useInstitutions(tenantId, { enabled: isOpen });
  const [validating, setValidating] = useState(false);
  const [starting, setStarting] = useState(false);
  const [downloadingTemplate, setDownloadingTemplate] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [job, setJob] = useState<ImportJobResponse | null>(null);
  const [rowErrors, setRowErrors] = useState<ImportRowErrorResponse[]>([]);
  const [completedMessage, setCompletedMessage] = useState<string | null>(null);
  const [signInSheetState, setSignInSheetState] = useState<"idle" | "loading" | "empty" | "success" | "error" | "denied">("idle");
  const [signInSheetError, setSignInSheetError] = useState<string | null>(null);
  const busy = validating || starting;

  // Closing or cancelling starts the next opening from a clean slate.
  const close = () => {
    if (busy) return;
    setCsvContent("");
    setInstitutionId("");
    setError(null);
    setJob(null);
    setRowErrors([]);
    setCompletedMessage(null);
    setSignInSheetState("idle");
    setSignInSheetError(null);
    onClose();
  };

  const handleDownloadTemplate = async () => {
    setDownloadingTemplate(true);
    setError(null);
    try {
      const { data } = await userManagementService.getImportTemplate(tenantId, "USERS");
      const blob = new Blob([data.csvTemplate], { type: "text/csv;charset=utf-8;" });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.setAttribute("download", data.filename || "user_bulk_upload_template.csv");
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setDownloadingTemplate(false);
    }
  };

  const handleFile = (file: File | null) => {
    if (file) {
      const reader = new FileReader();
      reader.onload = (event) => {
        setCsvContent((event.target?.result as string) || "");
      };
      reader.onerror = () => setError("We could not read this file. Choose it again, or paste the rows instead.");
      reader.readAsText(file);
    }
  };

  const handlePreValidate = async (e: FormEvent) => {
    e.preventDefault();
    if (!csvContent.trim()) {
      setError("Choose a CSV file or paste the rows first.");
      return;
    }
    setValidating(true);
    setError(null);
    setJob(null);
    setRowErrors([]);
    setCompletedMessage(null);
    setSignInSheetState("idle");
    setSignInSheetError(null);
    try {
      const { data } = await userManagementService.createUserImport(
        tenantId,
        csvContent,
        institutionId.trim() || undefined
      );
      setJob(data);
      if (data.errorRows > 0) {
        const errorsRes = await userManagementService.listImportErrors(tenantId, data.importJobId);
        setRowErrors(errorsRes.data);
      }
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setValidating(false);
    }
  };

  const handleStartImport = async (mode: "CLEAN_ONLY" | "GOOD_ROWS_ONLY") => {
    if (!job) return;
    setStarting(true);
    setError(null);
    try {
      const { data } = await userManagementService.startImport(tenantId, job.importJobId, mode);
      setJob(data);
      setSignInSheetState(data.signInSheetAvailable ? "idle" : "empty");
      setSignInSheetError(null);
      setCompletedMessage(
        mode === "CLEAN_ONLY"
          ? "Import finished. Every row in your file was added."
          : "Import finished. The rows that were ready were added; the rows with errors were skipped."
      );
      onImportComplete();
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setStarting(false);
    }
  };

  const handleSignInSheet = async () => {
    if (!job) return;
    setSignInSheetState("loading");
    setSignInSheetError(null);
    try {
      const { data } = await userManagementService.downloadSignInSheet(tenantId, job.importJobId);
      const pdf = data instanceof Blob ? data : new Blob([data], { type: "application/pdf" });
      const downloadPdf = () => {
        const url = URL.createObjectURL(pdf);
        const link = document.createElement("a");
        link.href = url;
        link.download = "edu360-sign-in-sheet.pdf";
        document.body.appendChild(link);
        link.click();
        link.remove();
        window.setTimeout(() => URL.revokeObjectURL(url), 1000);
      };

      let shared = false;
      if (typeof navigator.share === "function" && typeof File !== "undefined" && typeof navigator.canShare === "function") {
        const file = new File([pdf], "edu360-sign-in-sheet.pdf", { type: "application/pdf" });
        if (navigator.canShare({ files: [file] })) {
          try {
            await navigator.share({
              files: [file],
              title: "EDU 360 sign-in sheet",
              text: "Confidential. Hand to the person only.",
            });
            shared = true;
          } catch {
            // A cancelled or unavailable share target must not strand the one-time PDF.
            downloadPdf();
            shared = true;
          }
        }
      }
      if (!shared) downloadPdf();
      setSignInSheetState("success");
    } catch (cause) {
      const failure = cause as { response?: { status?: number; data?: unknown } };
      const status = failure.response?.status;
      let message = getApiErrorMessage(cause);
      if (failure.response?.data instanceof Blob) {
        try {
          const body = JSON.parse(await failure.response.data.text()) as { message?: string };
          if (typeof body.message === "string") message = body.message;
        } catch {
          // Keep the shared API error message if the response body is not JSON.
        }
      }
      setSignInSheetError(message);
      setSignInSheetState(status === 401 || status === 403 ? "denied" : "error");
    }
  };

  const finished = job?.status === "COMPLETED";
  const cleanOnlyBlocked = Boolean(job && job.errorRows > 0);

  const footer = finished ? (
    <Button type="button" onClick={close}>Done</Button>
  ) : (
    <>
      <Button type="button" variant="secondary" onClick={close} disabled={busy}>Cancel</Button>
      {!job && (
        <Button type="submit" form={formId} busy={validating} disabled={!csvContent.trim()}>Check the file</Button>
      )}
      {job && (
        <>
          <Button
            type="button"
            variant="secondary"
            disabled={cleanOnlyBlocked || starting}
            busy={starting}
            onClick={() => handleStartImport("CLEAN_ONLY")}
          >
            Import clean only
          </Button>
          <Button type="button" disabled={job.validRows === 0 || starting} busy={starting} onClick={() => handleStartImport("GOOD_ROWS_ONLY")}>
            {starting ? `Importing ${job.validRows} ${job.validRows === 1 ? "row" : "rows"}…` : `Import ${job.validRows} good ${job.validRows === 1 ? "row" : "rows"}`}
          </Button>
        </>
      )}
    </>
  );

  return (
    <Modal
      isOpen={isOpen}
      onClose={close}
      title="Add many user accounts"
      titleId="bulk-upload-title"
      description="Three steps. This does not create student profiles or enrolments. To add students with their guardians, open Students and choose Add students from a file."
      size="lg"
      closeOnBackdrop={!busy}
      footer={footer}
    >
      <form id={formId} className="app-form" onSubmit={handlePreValidate}>
        <div className="app-steps">
          <section className="app-step" aria-labelledby="bulk-step-1">
            <h3 id="bulk-step-1" className="um-step-title"><Badge tone="info">Step 1</Badge> Get the template</h3>
            <p>One account per row. The template has the column names and sample rows.</p>
            <Button type="button" variant="secondary" onClick={handleDownloadTemplate} busy={downloadingTemplate}>
              Download CSV template
            </Button>
          </section>

          <section className="app-step" aria-labelledby="bulk-step-2">
            <h3 id="bulk-step-2" className="um-step-title"><Badge tone="info">Step 2</Badge> Upload the filled file</h3>
            <FileDrop label="CSV file" accept=".csv,text/csv" onFile={handleFile} />
            <details className="app-more-fields">
              <summary>No file? Paste the rows instead</summary>
              <TextAreaField
                id="csv-textarea"
                label="Or paste CSV text directly:"
                rows={4}
                value={csvContent}
                onChange={(e) => setCsvContent(e.target.value)}
                placeholder="email,fullName,userType,mobile,nationalIdLast4,roleCode"
              />
            </details>
            {institutionsFailure ? (
              <ErrorState
                title="Could not load institutions"
                message={getApiErrorMessage(institutionsFailure)}
                action={<Button type="button" variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>}
              />
            ) : (
              <SelectField
                autoSingle
                id="bulk-institution"
                label="Institution (optional)"
                value={institutionId}
                onChange={(e) => setInstitutionId(e.target.value)}
                disabled={institutionsLoading || institutions.length === 0}
              >
                <option value="">{institutionsLoading ? "Loading institutions…" : "All institutions"}</option>
                {institutions.map((item) => (
                  <option key={item.institutionId} value={item.institutionId}>{item.institutionName} · {item.institutionCode}</option>
                ))}
              </SelectField>
            )}
          </section>

          <section className="app-step" aria-labelledby="bulk-step-3" aria-live="polite">
            <h3 id="bulk-step-3" className="um-step-title"><Badge tone="info">Step 3</Badge> Check and add</h3>
            {!job && <p>We check every row first. Nothing is saved until you press Import.</p>}
            {error && <Notice tone="danger" inline>{error}</Notice>}
            {completedMessage && <Notice tone="success" inline>{completedMessage}</Notice>}

            {job && (
              <>
                <h4 className="app-form-section__title">Check results</h4>
                <p className="um-stat-row">
                  <Badge tone="neutral">{job.totalRows} rows</Badge>{" "}
                  <Badge tone="success">{job.validRows} ready</Badge>{" "}
                  <Badge tone={job.errorRows > 0 ? "danger" : "neutral"}>{job.errorRows} to fix</Badge>
                </p>
                {rowErrors.length > 0 && (
                  <DataTable headers={["Row", "Column", "What to fix"]}>
                    {rowErrors.map((err) => (
                      <tr key={err.id}>
                        <td>{err.rowNumber}</td>
                        <td><strong>{err.fieldName || "—"}</strong></td>
                        <td>{err.errorMessage}</td>
                      </tr>
                    ))}
                  </DataTable>
                )}
                {!finished && cleanOnlyBlocked && (
                  <p className="um-meta">
                    Import clean only is off because some rows have errors. Fix the file and check it again, or import just the good rows.
                  </p>
                )}
                <p className="um-meta"><strong>Privacy:</strong> Full 12-digit Aadhaar numbers are rejected. Only the last 4 digits of a national ID are accepted and saved.</p>
              </>
            )}

            {finished && (job?.signInSheetAvailable ? (
              <>
                <Notice tone="warning" inline>
                  This sheet contains temporary passwords and is shown once. Keep it private and hand each row only to the person named. The sheet expires after 10 minutes. If it is lost or expires, use Reset password from Users, or ask your admin for help.
                </Notice>
                <Button
                  type="button"
                  variant="secondary"
                  onClick={handleSignInSheet}
                  busy={signInSheetState === "loading"}
                  disabled={signInSheetState === "loading" || signInSheetState === "success"}
                >
                  Share or download the sign-in sheet (PDF)
                </Button>
                {signInSheetState === "success" && (
                  <Notice tone="success" inline>
                    The sign-in sheet was shared or downloaded. Hand each row only to the person named; do not forward the full sheet. Ask your admin if someone cannot sign in.
                  </Notice>
                )}
                {signInSheetState === "error" && (
                  <Notice tone="danger" inline>
                    {signInSheetError || "The sign-in sheet could not be downloaded. Use Reset password from Users or contact EDU 360 support."}
                  </Notice>
                )}
                {signInSheetState === "denied" && (
                  <Notice tone="danger" inline>
                    {signInSheetError || "You cannot download this sheet. Only the person who ran this import, and who still has import permission, can. Ask your admin if this is unexpected."}
                  </Notice>
                )}
              </>
            ) : (
              <Notice tone="info" inline>
                This import created no temporary passwords, so there is no sign-in sheet. Use Reset password from Users for anyone who needs access, or ask your admin.
              </Notice>
            ))}
          </section>
        </div>
      </form>
    </Modal>
  );
}

export default BulkUploadModal;
