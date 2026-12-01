import { useEffect, useState, type FormEvent } from "react";
import { Badge, Button, DataTable, Modal, Notice, SelectField, TextAreaField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type InstitutionItem } from "../../../institution-admin/api/institutionService";
import {
  userManagementService,
  type ImportJobResponse,
  type ImportRowErrorResponse,
} from "../../api/userManagementService";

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
  const [csvContent, setCsvContent] = useState("");
  const [institutionId, setInstitutionId] = useState("");
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [institutionsError, setInstitutionsError] = useState("");
  const [validating, setValidating] = useState(false);
  const [starting, setStarting] = useState(false);
  const [downloadingTemplate, setDownloadingTemplate] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [job, setJob] = useState<ImportJobResponse | null>(null);
  const [rowErrors, setRowErrors] = useState<ImportRowErrorResponse[]>([]);
  const [completedMessage, setCompletedMessage] = useState<string | null>(null);
  const [signInSheetState, setSignInSheetState] = useState<"idle" | "loading" | "empty" | "success" | "error" | "denied">("idle");
  const [signInSheetError, setSignInSheetError] = useState<string | null>(null);

  useEffect(() => {
    if (!isOpen) return;
    let cancelled = false;
    setInstitutionsError("");
    institutionService.listInstitutions(tenantId)
      .then((response) => { if (!cancelled) setInstitutions(response.items ?? []); })
      .catch((cause: unknown) => { if (!cancelled) setInstitutionsError(getApiErrorMessage(cause)); });
    return () => { cancelled = true; };
  }, [tenantId, isOpen]);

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
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setDownloadingTemplate(false);
    }
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (file) {
      const reader = new FileReader();
      reader.onload = (event) => {
        setCsvContent((event.target?.result as string) || "");
      };
      reader.readAsText(file);
    }
  };

  const handlePreValidate = async (e: FormEvent) => {
    e.preventDefault();
    if (!csvContent.trim()) {
      setError("Please select a CSV file or paste CSV content.");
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
      setCompletedMessage(`Import completed successfully under ${mode} mode!`);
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

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      kicker="ACCOUNT IMPORT"
      title="Bulk upload user accounts"
      titleId="bulk-upload-title"
      description="Import supported user accounts from CSV with pre-validation and row-level error tracking. This workflow does not create student profiles or enrolments. To add many students with their guardians at once, open Students and choose Add students from a file."
      size="lg"
    >
      <div style={{ padding: "0.5rem 0" }}>
        {/* Step 1: Download template */}
        <div
          style={{
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
            padding: "var(--space-3) var(--space-4)",
            background: "var(--color-bg-subtle)",
            borderRadius: "6px",
            marginBottom: "var(--space-4)",
            border: "1px solid var(--color-border-divider)",
          }}
        >
          <div>
            <strong>1. Need a template?</strong>
            <div style={{ fontSize: "0.8125rem", color: "var(--color-text-muted)" }}>
              Download a standard CSV template with the required headers and sample data.
            </div>
          </div>
          <Button
            type="button"
            variant="secondary"
            onClick={handleDownloadTemplate}
            busy={downloadingTemplate}
          >
            Download CSV Template
          </Button>
        </div>

        {/* Form */}
        <form onSubmit={handlePreValidate}>
          <div style={{ marginBottom: "var(--space-4)" }}>
            <label
              htmlFor="csv-file-input"
              style={{ display: "block", fontSize: "0.875rem", fontWeight: 600, marginBottom: "var(--space-1)" }}
            >
              2. Select CSV File
            </label>
            <input
              id="csv-file-input"
              type="file"
              accept=".csv,text/csv"
              onChange={handleFileChange}
              style={{
                width: "100%",
                padding: "var(--space-2)",
                borderRadius: "var(--radius-sm)",
                border: "1px solid var(--color-border-divider)",
                backgroundColor: "var(--color-bg-surface)",
                color: "var(--color-text)",
              }}
            />
          </div>

          <div style={{ marginBottom: "var(--space-4)" }}>
            <TextAreaField
              id="csv-textarea"
              label="Or paste CSV text directly:"
              rows={4}
              value={csvContent}
              onChange={(e) => setCsvContent(e.target.value)}
              placeholder="email,fullName,userType,mobile,nationalIdLast4,roleCode&#10;john.doe@northbridge.edu.in,John Doe,STAFF,+919876543210,4821,OFFICE_STAFF"
              className="font-mono text-xs"
            />
          </div>

          <div style={{ marginBottom: "var(--space-4)" }}>
            <SelectField
              id="bulk-institution"
              label="Institution (Optional for university-wide uploads)"
              value={institutionId}
              onChange={(e) => setInstitutionId(e.target.value)}
              disabled={institutions.length === 0}
            >
              <option value="">All institutions / university-wide</option>
              {institutions.map((item) => (
                <option key={item.institutionId} value={item.institutionId}>{item.institutionName} · {item.institutionCode}</option>
              ))}
            </SelectField>
            {institutionsError && <Notice tone="danger">{institutionsError}</Notice>}
          </div>

          {error && (
            <div style={{ marginBottom: "var(--space-4)" }}>
              <Notice tone="danger">{error}</Notice>
            </div>
          )}

          {completedMessage && (
            <div style={{ marginBottom: "var(--space-4)" }}>
              <Notice tone="success">{completedMessage}</Notice>
            </div>
          )}

          {!job && (
            <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)" }}>
              <Button type="button" variant="secondary" onClick={onClose} disabled={validating}>
                Cancel
              </Button>
              <Button type="submit" variant="primary" busy={validating} disabled={!csvContent.trim()}>
                Pre-validate CSV
              </Button>
            </div>
          )}
        </form>

        {/* Pre-validation Report */}
        {job && (
          <div style={{ marginTop: "var(--space-5)", borderTop: "1px solid var(--color-border-divider)", paddingTop: "var(--space-4)" }}>
            <h3 style={{ fontSize: "1rem", margin: "0 0 var(--space-2)" }}>
              Pre-validation results
            </h3>

            <div className="app-stat-row">
              <div style={{ background: "var(--color-bg-subtle)", padding: "var(--space-3)", borderRadius: "6px", textAlign: "center" }}>
                <div style={{ fontSize: "0.75rem", color: "var(--color-text-muted)" }}>Total Rows</div>
                <div style={{ fontSize: "1.25rem", fontWeight: "bold" }}>{job.totalRows}</div>
              </div>
              <div style={{ background: "var(--color-status-success-bg)", padding: "0.75rem", borderRadius: "6px", textAlign: "center", color: "var(--color-status-success-fg)" }}>
                <div style={{ fontSize: "0.75rem" }}>Valid Rows</div>
                <div style={{ fontSize: "1.25rem", fontWeight: "bold" }}>{job.validRows}</div>
              </div>
              <div
                style={{
                  background: job.errorRows > 0 ? "var(--color-status-danger-bg)" : "var(--color-bg-subtle)",
                  padding: "0.75rem",
                  borderRadius: "6px",
                  textAlign: "center",
                  color: job.errorRows > 0 ? "var(--color-status-danger-fg)" : "inherit",
                }}
              >
                <div style={{ fontSize: "0.75rem" }}>Error Rows</div>
                <div style={{ fontSize: "1.25rem", fontWeight: "bold" }}>{job.errorRows}</div>
              </div>
            </div>

            {/* Error Rows Breakdown Table */}
            {rowErrors.length > 0 && (
              <div style={{ marginBottom: "var(--space-4)" }}>
                <h4 style={{ fontSize: "0.875rem", color: "var(--color-status-danger-fg)", margin: "0 0 var(--space-2)" }}>
                  Rows with errors can be corrected and imported later:
                </h4>
                <DataTable
                  headers={["Row #", "Field", "Error Code", "Message"]}
                  className="max-h-[180px] overflow-y-auto"
                >
                  {rowErrors.map((err) => (
                    <tr key={err.id}>
                      <td><code>{err.rowNumber}</code></td>
                      <td><strong>{err.fieldName || "—"}</strong></td>
                      <td><Badge tone="neutral">{err.errorCode}</Badge></td>
                      <td style={{ color: "var(--color-text-muted)" }}>{err.errorMessage}</td>
                    </tr>
                  ))}
                </DataTable>
              </div>
            )}

            {/* Statutory Notice */}
            <div
              style={{
                padding: "var(--space-2) var(--space-3)",
                backgroundColor: "var(--color-bg-subtle)",
                borderRadius: "6px",
                fontSize: "0.8125rem",
                color: "var(--color-text-muted)",
                marginBottom: "var(--space-4)",
              }}
            >
              <strong>Privacy notice:</strong> Unmasked 12-digit Aadhaar numbers are rejected. Only masked 4-digit national IDs are accepted and persisted.
            </div>

            {/* Actions */}
            {job.status !== "COMPLETED" ? (
              <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", flexWrap: "wrap" }}>
                <Button type="button" variant="secondary" onClick={onClose} disabled={starting}>
                  Cancel
                </Button>
                <Button
                  type="button"
                  variant="secondary"
                  disabled={job.errorRows > 0 || starting}
                  busy={starting}
                  onClick={() => handleStartImport("CLEAN_ONLY")}
                  title={job.errorRows > 0 ? "Fix the errors before importing a clean file" : "Import only clean file"}
                >
                  Import clean only {job.errorRows > 0 ? "(Disabled: errors present)" : ""}
                </Button>
                <Button
                  type="button"
                  variant="primary"
                  disabled={job.validRows === 0 || starting}
                  busy={starting}
                  onClick={() => handleStartImport("GOOD_ROWS_ONLY")}
                >
                  Import {job.validRows} good {job.validRows === 1 ? "row" : "rows"}
                </Button>
              </div>
            ) : (
              <div style={{ display: "flex", flexDirection: "column", gap: "var(--space-3)" }}>
                {job.signInSheetAvailable ? (
                  <>
                    <Notice tone="warning" inline>
                      This sheet contains temporary passwords. This is shown once. Keep it private and hand each row only to the person named. The sheet expires after 10 minutes. If it is lost or expires, use Reset password from Users. Contact your Admin for help.
                    </Notice>
                    <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", flexWrap: "wrap" }}>
                      <Button
                        type="button"
                        variant="secondary"
                        onClick={handleSignInSheet}
                        busy={signInSheetState === "loading"}
                        disabled={signInSheetState === "loading" || signInSheetState === "success"}
                      >
                        Share / download sign-in sheet (PDF)
                      </Button>
                    </div>
                    {signInSheetState === "success" && (
                      <Notice tone="success" inline>
                        The sign-in sheet was shared or downloaded. Hand each row only to the person named; do not forward the full sheet. Contact your Admin if someone cannot sign in.
                      </Notice>
                    )}
                    {signInSheetState === "error" && (
                      <Notice tone="danger" inline>
                        {signInSheetError || "The sign-in sheet could not be downloaded. Use Reset password from Users or contact EDU 360 support."}
                      </Notice>
                    )}
                    {signInSheetState === "denied" && (
                      <Notice tone="danger" inline>
                        {signInSheetError || "Access denied. Only the person who ran this import and still has import permission can download the sheet. Contact your Admin if this is unexpected."}
                      </Notice>
                    )}
                  </>
                ) : (
                  <Notice tone="info" inline>
                    No temporary sign-in credentials were created by this import, so there is no sign-in sheet to download. Use Reset password from Users for anyone who needs access, or contact your Admin.
                  </Notice>
                )}
                <div style={{ display: "flex", justifyContent: "flex-end" }}>
                  <Button type="button" variant="primary" onClick={onClose}>
                    Done
                  </Button>
                </div>
              </div>
            )}
          </div>
        )}
      </div>
    </Modal>
  );
}

export default BulkUploadModal;
