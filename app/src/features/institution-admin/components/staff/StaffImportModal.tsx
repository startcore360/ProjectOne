import { useState, type FormEvent } from "react";
import {
  Badge,
  Button,
  DataTable,
  Modal,
  Notice,
  TextAreaField,
} from "../../../../design-system/components";
import { FileDrop } from "../../../../components/common/FileDrop";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { staffImportService } from "../../api/staffImportService";
import type {
  ImportJobResponse,
  ImportRowErrorResponse,
} from "../../../user-management/api/userManagementService";

type State = "idle" | "loading" | "validation" | "error" | "denied" | "success" | "empty";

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
  const [job, setJob] = useState<ImportJobResponse | null>(null);
  const [errors, setErrors] = useState<ImportRowErrorResponse[]>([]);
  const [state, setState] = useState<State>("idle");
  const [message, setMessage] = useState("");
  const [starting, setStarting] = useState(false);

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
      const response = await staffImportService.template(tenantId, institutionId);
      save(
        new Blob([response.data.csvTemplate], { type: "text/csv;charset=utf-8" }),
        response.data.filename,
      );
      succeed("Template downloaded. Fill it in, then upload it in step 2.");
    } catch (error) {
      fail(error);
    }
  };

  const readFile = (file: File | null) => {
    if (!file) return;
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
    if (!csv.trim()) {
      setState("validation");
      setMessage("Choose your filled file first.");
      return;
    }
    setState("loading");
    setMessage("");
    setJob(null);
    setErrors([]);
    try {
      const response = await staffImportService.check(tenantId, institutionId, csv);
      setJob(response.data);
      if (response.data.errorRows)
        setErrors((await staffImportService.errors(tenantId, response.data.importJobId)).data);
      setState(response.data.validRows === 0 ? "empty" : "success");
      setMessage(
        response.data.errorRows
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
      succeed(
        `${response.data.validRows} staff added. ${response.data.errorRows} rows need attention.`,
      );
      onComplete();
    } catch (error) {
      fail(error);
    } finally {
      setStarting(false);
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
      onClose={onClose}
      title="Add many staff"
      description="Three steps. Nothing is saved until you press Add."
      size="lg"
    >
      <form className="app-form" onSubmit={check}>
        <div className="app-steps">
          <section className="app-step" aria-labelledby="staff-step-1">
            <h3 id="staff-step-1">
              <Badge tone="info">Step 1</Badge> Get the template
            </h3>
            <p>
              Use the institution-specific template. One person per row, with full name, sign-in
              email, mobile, role, joining date and employment type.
            </p>
            <details className="app-more-fields">
              <summary>How to write classes and subjects</summary>
              <p>
                Separate several subjects or classes with semicolons. School class: Class/Section,
                for example Class 8/A. College class: Program/Semester/Section. Leave academicYear
                empty to use the current year.
              </p>
            </details>
            <Button type="button" variant="secondary" onClick={() => void template()}>
              Download template
            </Button>
          </section>
          <section className="app-step" aria-labelledby="staff-step-2">
            <h3 id="staff-step-2">
              <Badge tone="info">Step 2</Badge> Upload the filled file
            </h3>
            <FileDrop label="CSV file" accept=".csv,text/csv" onFile={readFile} />
            <details className="app-more-fields">
              <summary>No file? Paste the rows instead</summary>
              <TextAreaField
                id="staff-import-text"
                label="CSV text"
                rows={4}
                value={csv}
                onChange={(event) => {
                  setCsv(event.target.value);
                  setJob(null);
                }}
              />
            </details>
          </section>
          <section className="app-step" aria-labelledby="staff-step-3" aria-live="polite">
            <h3 id="staff-step-3">
              <Badge tone="info">Step 3</Badge> Check and add
            </h3>
            {!job && <p>We check every row and show what to fix before anyone is added.</p>}
            {state === "loading" && (
              <Notice tone="info" inline>
                Working. Please wait.
              </Notice>
            )}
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
                  <DataTable headers={["Row", "Field", "What to fix"]}>
                    {errors.map((error) => (
                      <tr key={error.id}>
                        <td>{error.rowNumber}</td>
                        <td>{error.fieldName || "Row"}</td>
                        <td>{error.errorMessage}</td>
                      </tr>
                    ))}
                  </DataTable>
                )}
              </>
            )}
          </section>
        </div>
        <footer className="app-modal__footer">
          <Button type="button" variant="secondary" onClick={onClose}>
            {finished ? "Close" : "Cancel"}
          </Button>
          {!finished && (
            <Button
              type="submit"
              variant={job ? "secondary" : "primary"}
              busy={state === "loading" && !starting}
            >
              Check staff file
            </Button>
          )}
          {job && !finished && (
            <Button
              type="button"
              disabled={starting || job.validRows === 0}
              onClick={() => void start(job.errorRows ? "GOOD_ROWS_ONLY" : "CLEAN_ONLY")}
            >
              Add {job.validRows} staff
            </Button>
          )}
          {finished && job?.signInSheetAvailable && (
            <Button type="button" onClick={() => void sheet()} busy={state === "loading"}>
              Download sign-in sheet
            </Button>
          )}
        </footer>
      </form>
    </Modal>
  );
}
