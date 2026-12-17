import { useEffect, useRef, useState, type FormEvent } from "react";
import {
  Form,
  Badge,
  Button,
  DataTable,
  Modal,
  Notice,
  TextAreaField,
} from "../../../../design-system/components";
import { FileDrop } from "../../../../components/common/FileDrop";
import { ImportColumnGuide } from "../../../../components/common/ImportColumnGuide";
import { RowProblems } from "../../../../components/common/RowProblems";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { staffImportService } from "../../api/staffImportService";
import type {
  ImportColumnGuide as ColumnGuide,
  ImportJobResponse,
  ImportRowErrorResponse,
} from "../../../user-management/api/userManagementService";

type State = "idle" | "loading" | "validation" | "error" | "denied" | "success" | "empty";

/** The person's name the server stored with a row problem ({"fullName": "..."}), or "" if none. */
function personIn(rowData: string | null | undefined): string {
  if (!rowData) return "";
  try {
    const name = (JSON.parse(rowData) as { fullName?: unknown }).fullName;
    return typeof name === "string" ? name : "";
  } catch {
    return "";
  }
}

function save(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}

export function StaffImportModal({
  tenantId,
  institutionId,
  isOpen,
  onClose,
  onComplete,
}: {
  tenantId: string;
  institutionId: string;
  isOpen: boolean;
  onClose: () => void;
  onComplete: () => void;
}) {
  const [csv, setCsv] = useState("");
  const [upload, setUpload] = useState<File | null>(null);
  const [job, setJob] = useState<ImportJobResponse | null>(null);
  const [errors, setErrors] = useState<ImportRowErrorResponse[]>([]);
  const [state, setState] = useState<State>("idle");
  const resultRef = useRef<HTMLElement>(null);
  const showResult = () =>
    resultRef.current?.scrollIntoView?.({ behavior: "smooth", block: "start" });
  const [message, setMessage] = useState("");
  const [starting, setStarting] = useState(false);
  const [guide, setGuide] = useState<ColumnGuide[] | undefined>(undefined);
  const [guideLoading, setGuideLoading] = useState(false);
  const [guideError, setGuideError] = useState("");

  // The column guide is the server's own template notes, so it says what the rows check accepts.
  useEffect(() => {
    if (!isOpen || !institutionId) return;
    let cancelled = false;
    setGuideLoading(true);
    setGuideError("");
    staffImportService
      .template(tenantId, institutionId)
      .then(({ data }) => {
        if (!cancelled) setGuide(data.columns);
      })
      .catch(() => {
        if (!cancelled)
          setGuideError(
            "We could not load the column guide. The Instructions sheet in the template explains each column.",
          );
      })
      .finally(() => {
        if (!cancelled) setGuideLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, institutionId, isOpen]);

  const fail = (error: unknown) => {
    setState(
      (error as { response?: { status?: number } })?.response?.status === 403 ? "denied" : "error",
    );
    setMessage(getApiErrorMessage(error));
  };
  const succeed = (text: string) => {
    setState("success");
    setMessage(text);
  };

  const template = async () => {
    setState("loading");
    try {
      const response = await staffImportService.templateXlsx(tenantId, institutionId);
      save(response.data, "staff_import_template.xlsx");
      succeed("Template downloaded. Fill it in, then upload it in step 2.");
    } catch (error) {
      fail(error);
    }
  };

  const readFile = (file: File | null) => {
    if (!file) return;
    setJob(null);
    // Excel files go to the server as they are; it reads them. CSV is still read here, as before.
    if (/\.xlsx$/i.test(file.name)) {
      setUpload(file);
      setCsv("");
      return;
    }
    setUpload(null);
    const reader = new FileReader();
    reader.onload = (event) => {
      setCsv(String(event.target?.result ?? ""));
      setJob(null);
    };
    reader.onerror = () => {
      setState("error");
      setMessage("The file could not be read. Save it as CSV (UTF-8) and try again.");
    };
    reader.readAsText(file);
  };

  const check = async (event: FormEvent) => {
    event.preventDefault();
    if (!upload && !csv.trim()) {
      setState("validation");
      setMessage("Choose your filled file first.");
      return;
    }
    setState("loading");
    setMessage("");
    setJob(null);
    setErrors([]);
    try {
      const response = upload
        ? await staffImportService.checkFile(tenantId, institutionId, upload)
        : await staffImportService.check(tenantId, institutionId, csv);
      setJob(response.data);
      if (response.data.errorRows)
        setErrors((await staffImportService.errors(tenantId, response.data.importJobId)).data);
      setState(response.data.validRows === 0 ? "empty" : "success");
      // One message only: when nothing is ready, the "No rows are ready" notice says it all.
      setMessage(
        response.data.validRows === 0
          ? ""
          : response.data.errorRows
            ? "Checked. Fix the rows listed below, or add only the ready rows now."
            : "Checked. Every row is ready to add.",
      );
    } catch (error) {
      fail(error);
    }
  };

  const start = async (mode: "CLEAN_ONLY" | "GOOD_ROWS_ONLY") => {
    if (!job) return;
    setStarting(true);
    setState("loading");
    try {
      const response = await staffImportService.start(tenantId, job.importJobId, mode);
      setJob(response.data);
      // A row can still be refused while it is being added; reload the list so every refused row shows why.
      if (response.data.errorRows)
        setErrors((await staffImportService.errors(tenantId, response.data.importJobId)).data);
      const added = response.data.validRows;
      if (added === 0) {
        setState("validation");
        setMessage("No staff were added. Each row below says why. Fix them and check the file again.");
      } else {
        succeed(
          response.data.errorRows
            ? `${added} staff added. ${response.data.errorRows} rows were not added: see below.`
            : `${added} staff added.`,
        );
      }
      onComplete();
    } catch (error) {
      fail(error);
    } finally {
      setStarting(false);
      showResult();
    }
  };

  const sheet = async () => {
    if (!job) return;
    setState("loading");
    try {
      save(
        (await staffImportService.signInSheet(tenantId, job.importJobId)).data,
        "edu360-staff-sign-in-sheet.pdf",
      );
      succeed("Sign-in sheet downloaded. Give each row only to the person named.");
    } catch (error) {
      fail(error);
    }
  };

  const finished = job?.status === "COMPLETED";
  return (
    <Modal
      isOpen={isOpen}
      onClose={() => !starting && onClose()}
      title="Add many staff"
      description="Three steps. Nothing is saved until you press Add."
      size="lg"
    >
      <Form className="app-form" onSubmit={check}>
        <div className="app-steps">
          <section className="app-step" aria-labelledby="staff-step-1">
            <h3 id="staff-step-1">
              <Badge tone="info">Step 1</Badge> Get the template
            </h3>
            <p>
              An Excel file with every detail: name, sign-in email, mobile, role, joining date and
              job type (required), plus date of birth, gender, blood group, address, ID last 4,
              emergency contact and more (optional). Salary and bank are added on each staff page.
            </p>
            <ImportColumnGuide columns={guide} loading={guideLoading} error={guideError} />
            <Button type="button" variant="secondary" onClick={() => void template()}>
              Download template
            </Button>
          </section>
          <section className="app-step" aria-labelledby="staff-step-2">
            <h3 id="staff-step-2">
              <Badge tone="info">Step 2</Badge> Upload the filled file
            </h3>
            <FileDrop
              label="Excel or CSV file"
              accept=".xlsx,.csv"
              maxBytes={5 * 1024 * 1024}
              onFile={readFile}
            />
            {upload && <p className="app-muted">Ready to check: {upload.name}</p>}
            <details className="app-more-fields">
              <summary>No file? Paste the rows instead</summary>
              <TextAreaField
                id="staff-import-text"
                label="CSV text"
                rows={4}
                value={csv}
                onChange={(event) => {
                  setCsv(event.target.value);
                  setUpload(null);
                  setJob(null);
                }}
              />
            </details>
          </section>
          <section ref={resultRef} className="app-step" aria-labelledby="staff-step-3" aria-live="polite">
            <h3 id="staff-step-3">
              <Badge tone="info">Step 3</Badge> Check and add
            </h3>
            {!job && <p>We check every row and show what to fix before anyone is added.</p>}
            {message && (
              <Notice
                tone={
                  state === "success" ? "success" : state === "validation" ? "warning" : "danger"
                }
                inline
              >
                {message}
              </Notice>
            )}
            {state === "denied" && (
              <Notice tone="danger" inline>
                Your role cannot add staff in this institution.
              </Notice>
            )}
            {state === "empty" && (
              <Notice tone="warning" inline>
                No rows are ready. Fix the listed problems and check the file again.
              </Notice>
            )}
            {job && (
              <>
                <p>
                  <Badge tone="neutral">{job.validRows} ready</Badge>{" "}
                  <Badge tone={job.errorRows ? "danger" : "success"}>{job.errorRows} to fix</Badge>
                </p>
                {errors.length > 0 && (
                  <DataTable
                    headers={["Row in your file", "What to fix"]}
                    tableClassName="app-table--fit"
                  >
                    {errors.map((error) => (
                      <tr key={error.id}>
                        <td>
                          <strong>Row {error.rowNumber}</strong>
                          {personIn(error.rowData) && <div>{personIn(error.rowData)}</div>}
                          {error.fieldName && error.fieldName !== "row" && (
                            <div className="app-hint">{error.fieldName}</div>
                          )}
                        </td>
                        <td><RowProblems rowData={error.rowData} fallback={error.errorMessage} /></td>
                      </tr>
                    ))}
                  </DataTable>
                )}
              </>
            )}
          </section>
        </div>
        {/* Next to the buttons, so it is seen without scrolling. */}
        {state === "loading" && (
          <Notice tone="info" inline>
            <span role="status">
              {starting
                ? `Adding ${job?.validRows ?? ""} staff. Each person gets a sign-in account, so this takes a few seconds per person. Keep this window open.`
                : "Checking your file. Please wait."}
            </span>
          </Notice>
        )}
        <footer className="app-modal__footer">
          <Button type="button" variant="secondary" onClick={onClose} disabled={starting}>
            {finished ? "Close" : "Cancel"}
          </Button>
          {!finished && (
            <Button
              type="submit"
              variant={job ? "secondary" : "primary"}
              busy={state === "loading" && !starting}
              disabled={starting}
            >
              Check staff file
            </Button>
          )}
          {job && !finished && (
            <Button
              type="button"
              busy={starting}
              disabled={job.validRows === 0}
              onClick={() => void start(job.errorRows ? "GOOD_ROWS_ONLY" : "CLEAN_ONLY")}
            >
              {starting ? `Adding ${job.validRows} staff…` : `Add ${job.validRows} staff`}
            </Button>
          )}
          {finished && job?.signInSheetAvailable && (
            <Button type="button" onClick={() => void sheet()} busy={state === "loading"}>
              Download sign-in sheet
            </Button>
          )}
        </footer>
      </Form>
    </Modal>
  );
}
