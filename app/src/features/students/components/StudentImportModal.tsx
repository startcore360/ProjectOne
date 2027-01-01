import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import {
  Badge,
  Button,
  DataTable,
  Modal,
  Notice,
  SelectField,
  TextAreaField,
} from "../../../design-system/components";
import { FileDrop } from "../../../components/common/FileDrop";
import { ImportColumnGuide } from "../../../components/common/ImportColumnGuide";
import { RowProblems } from "../../../components/common/RowProblems";
import { getApiErrorMessage } from "../../../services/apiHelper";
import {
  institutionService,
  type InstitutionItem,
} from "../../institution-admin/api/institutionService";
import {
  userManagementService,
  type ImportColumnGuide as ColumnGuide,
  type ImportJobResponse,
  type ImportRowErrorResponse,
} from "../../user-management/api/userManagementService";

const KIND = "STUDENT_FAMILIES";
const MAX_FILE_BYTES = 5 * 1024 * 1024;

function saveFile(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.setAttribute("download", name);
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}

/** The student's name from a row error's saved data ({"fullName": ...}), or "" when it is not there. */
function studentIn(rowData: string | null | undefined): string {
  if (!rowData) return "";
  try {
    const name = (JSON.parse(rowData) as { fullName?: unknown }).fullName;
    return typeof name === "string" ? name.trim() : "";
  } catch {
    return "";
  }
}

const FIELD_LABELS: Record<string, string> = {
  fullName: "Name",
  studentName: "Name",
  admissionDate: "Admission date",
  rollNumber: "Roll number",
  bloodGroup: "Blood group",
  countryCode: "Country code",
  guardian1Name: "Guardian 1 name",
  guardian1Mobile: "Guardian 1 mobile",
  guardian1Email: "Guardian 1 email",
  guardian1Relation: "Guardian 1 relation",
  guardian2Name: "Guardian 2 name",
  guardian2Mobile: "Guardian 2 mobile",
  guardian2Email: "Guardian 2 email",
  guardian2Relation: "Guardian 2 relation",
  sectionName: "Class and section",
  className: "Class",
  academicYear: "Academic year",
  dateOfBirth: "Date of birth",
  gender: "Gender",
  email: "Email",
  mobile: "Mobile",
  admissionNumber: "Admission number",
  nationalIdLast4: "National ID",
  guardianName: "Guardian name",
  guardianMobile: "Guardian mobile",
  guardianEmail: "Guardian email",
  guardianRelation: "Guardian relation",
};

/**
 * The column a problem is about, in plain words ("Class and section", not "sectionName"). A year problem reported
 * on the section column says "Academic year", so the label matches the message. "row" (whole row) shows nothing.
 */
function fieldLabel(fieldName: string | null | undefined, message: string): string {
  if (!fieldName || fieldName === "row") return "";
  if (/academic year/i.test(message) && fieldName === "sectionName") return "Academic year";
  return fieldName
    .split(/,\s*/)
    .map((f) => FIELD_LABELS[f] ?? f.replace(/([a-z])([A-Z])/g, "$1 $2").replace(/^./, (c) => c.toUpperCase()))
    .join(", ");
}

export interface StudentImportModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onImportComplete: () => void;
}

/** Plain-words wrapper: what happened, whether anything was saved, what to do, who to ask. */
function friendlyFailure(action: "check" | "import", cause: unknown): string {
  const detail = getApiErrorMessage(cause);
  const saved =
    action === "check"
      ? "Nothing was added to your school yet."
      : "Some rows may already have been added. Open the Students list to see them before you try again.";
  return `${detail} ${saved} Try again in a minute. If it keeps happening, ask your School Admin, or contact EDU 360 support from the Support page and tell them what you were doing and the time.`;
}

export function StudentImportModal({
  tenantId,
  isOpen,
  onClose,
  onImportComplete,
}: StudentImportModalProps) {
  const [csvContent, setCsvContent] = useState("");
  // An Excel file goes to the server as it is (it reads it); a CSV is read here as text.
  const [upload, setUpload] = useState<File | null>(null);
  const [guide, setGuide] = useState<ColumnGuide[] | undefined>(undefined);
  const [guideLoading, setGuideLoading] = useState(false);
  const [guideError, setGuideError] = useState("");
  const [institutionId, setInstitutionId] = useState("");
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [institutionsError, setInstitutionsError] = useState("");
  const [busy, setBusy] = useState<"" | "template" | "check" | "import">("");
  const [error, setError] = useState<string | null>(null);
  const [job, setJob] = useState<ImportJobResponse | null>(null);
  const [rowErrors, setRowErrors] = useState<ImportRowErrorResponse[]>([]);
  const [finished, setFinished] = useState<ImportJobResponse | null>(null);
  // The sign-in sheet can be downloaded only once, so closing before that asks first.
  const [sheetSaved, setSheetSaved] = useState(false);
  const [askClose, setAskClose] = useState(false);

  useEffect(() => {
    if (!isOpen) return;
    let cancelled = false;
    setInstitutionsError("");
    institutionService
      .listInstitutions(tenantId)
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
    return () => {
      cancelled = true;
    };
  }, [tenantId, isOpen]);

  // The column guide comes from the server's template for this school, so it matches the rows check.
  useEffect(() => {
    if (!isOpen || !institutionId) return;
    let cancelled = false;
    setGuideLoading(true);
    setGuideError("");
    userManagementService
      .getStudentFamilyTemplate(tenantId, institutionId)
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

  const reset = () => {
    setJob(null);
    setRowErrors([]);
    setError(null);
    setFinished(null);
    setSheetSaved(false);
    setAskClose(false);
  };

  const downloadTemplate = async (format: "xlsx" | "csv") => {
    if (!institutionId) {
      setError("Choose the school or college these students will join first, so the template shows its classes and year.");
      return;
    }
    setBusy("template");
    setError(null);
    try {
      if (format === "xlsx") {
        const { data } = await userManagementService.getStudentFamilyTemplateXlsx(tenantId, institutionId);
        saveFile(data, "students_and_guardians_template.xlsx");
      } else {
        const { data } = await userManagementService.getStudentFamilyTemplate(tenantId, institutionId);
        saveFile(new Blob([data.csvTemplate], { type: "text/csv;charset=utf-8;" }), "students_and_guardians_template.csv");
      }
    } catch (cause) {
      setError(
        `We could not prepare the template. ${getApiErrorMessage(cause)} Try again. If it keeps happening, contact EDU 360 support from the Support page.`,
      );
    } finally {
      setBusy("");
    }
  };

  const onFile = (file: File | null) => {
    if (!file) return;
    reset();
    if (/\.xlsx$/i.test(file.name)) {
      setUpload(file);
      setCsvContent("");
      return;
    }
    setUpload(null);
    const reader = new FileReader();
    reader.onload = (e) => setCsvContent((e.target?.result as string) || "");
    reader.onerror = () =>
      setError(
        "We could not read this file. Use the Excel template, or save it again as CSV from Excel (File > Save As > CSV) and choose it again.",
      );
    reader.readAsText(file);
  };

  const check = async () => {
    if (!institutionId) {
      setError("Choose the school or college these students will join, then check the file again.");
      return;
    }
    if (!upload && !csvContent.trim()) {
      setError("Choose your file first, or paste the rows into the box.");
      return;
    }
    setBusy("check");
    reset();
    try {
      const { data } = upload
        ? await userManagementService.checkStudentFamilyFile(tenantId, institutionId, upload)
        : await userManagementService.createUserImport(tenantId, csvContent, institutionId, KIND);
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

  const downloadSheet = async () => {
    if (!finished) return;
    setBusy("template");
    setError(null);
    try {
      const { data } = await userManagementService.downloadSignInSheet(tenantId, finished.importJobId);
      saveFile(data, "edu360-student-guardian-sign-in-sheet.pdf");
      setSheetSaved(true);
      setAskClose(false);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy("");
    }
  };

  const clean = job != null && job.errorRows === 0;
  const added = finished?.validRows ?? 0;
  const failedAfterCheck = finished
    ? Math.max(0, (finished.errorRows ?? 0) - (job?.errorRows ?? 0))
    : 0;

  const sheetPending = Boolean(finished?.signInSheetAvailable) && !sheetSaved;
  const requestClose = () => (sheetPending ? setAskClose(true) : onClose());

  return (
    <Modal
      isOpen={isOpen}
      onClose={requestClose}
      closeOnBackdrop={!sheetPending}
      kicker="ADD MANY STUDENTS"
      title="Add many students"
      titleId="student-import-title"
      description="Three steps. Nothing is saved until you press Add."
      size="lg"
    >
      <div className="app-steps">
        <section
          className="app-step"
          aria-labelledby="si-step-2"
          hidden={institutions.length === 1}
        >
          <h3 id="si-step-2">Choose where they join</h3>
          <SelectField
            autoSingle
            id="student-import-institution"
            label="School or college"
            value={institutionId}
            onChange={(e) => {
              setInstitutionId(e.target.value);
              reset();
            }}
            disabled={institutions.length === 0}
          >
            <option value="">Select…</option>
            {institutions.map((item) => (
              <option key={item.institutionId} value={item.institutionId}>
                {item.institutionName}
              </option>
            ))}
          </SelectField>
          {institutionsError && <Notice tone="danger">{institutionsError}</Notice>}
        </section>

        <section className="app-step" aria-labelledby="si-step-1">
          <h3 id="si-step-1">
            <Badge tone="info">Step 1</Badge> Get the template
          </h3>
          <p>
            An Excel file made for your school: its classes and academic year, a note on every
            column, and dropdowns for gender, blood group and guardian relation. Dates and mobile
            numbers stay exactly as you type them. One student per row, with the guardians on the
            same row.
          </p>
          <ImportColumnGuide columns={guide} loading={guideLoading} error={guideError} />
          <div className="app-inline-actions">
            <Button
              type="button"
              variant="secondary"
              onClick={() => void downloadTemplate("xlsx")}
              busy={busy === "template"}
              disabled={!institutionId}
            >
              Download template
            </Button>
            <Button
              type="button"
              variant="tertiary"
              onClick={() => void downloadTemplate("csv")}
              disabled={!institutionId || busy === "template"}
            >
              CSV instead
            </Button>
          </div>
        </section>

        <section className="app-step" aria-labelledby="si-step-3">
          <h3 id="si-step-3">
            <Badge tone="info">Step 2</Badge> Upload the filled file
          </h3>
          <FileDrop
            label="Excel or CSV file"
            accept=".xlsx,.csv"
            maxBytes={MAX_FILE_BYTES}
            onFile={onFile}
          />
          {upload && <p className="app-hint">Ready to check: {upload.name}</p>}
          <details className="app-more-fields">
            <summary>No file? Paste the rows instead</summary>
            <TextAreaField
              id="student-import-text"
              label="CSV text"
              rows={4}
              value={csvContent}
              onChange={(e) => {
                setCsvContent(e.target.value);
                setUpload(null);
                reset();
              }}
              className="font-mono text-xs"
            />
          </details>
        </section>

        {error && <Notice tone="danger">{error}</Notice>}

        {!job && !finished && (
          <section className="app-step" aria-labelledby="si-step-check">
            <h3 id="si-step-check">
              <Badge tone="info">Step 3</Badge> Check and add
            </h3>
            <p>We check every row and show what to fix before anything is added.</p>
          </section>
        )}

        {!job && !finished && (
          <footer className="app-modal__footer">
            <Button type="button" variant="secondary" onClick={onClose} disabled={busy !== ""}>
              Cancel
            </Button>
            <Button
              type="button"
              onClick={check}
              busy={busy === "check"}
              disabled={(!upload && !csvContent.trim()) || !institutionId}
            >
              Check my file
            </Button>
          </footer>
        )}

        {job && !finished && (
          <section aria-live="polite" className="app-form">
            <h3 className="app-form-section__title">Check result</h3>
            {clean ? (
              <Notice tone="success" inline>
                All {job.totalRows} rows look good. Press Add to create{" "}
                {job.totalRows === 1 ? "the student" : "these students"} and link their guardians.
              </Notice>
            ) : (
              <Notice tone="warning">
                {job.validRows} of {job.totalRows} rows are ready. {job.errorRows}{" "}
                {job.errorRows === 1 ? "row needs" : "rows need"} fixing before they can be added.
                Read what to do next to each row below. You can add the ready rows now and upload
                the fixed rows later.
              </Notice>
            )}

            {rowErrors.length > 0 && (
              <div className="app-form">
                <DataTable
                  headers={["Row in your file", "What is wrong, and what to do"]}
                  className="max-h-[220px] overflow-y-auto"
                >
                  {rowErrors.map((err) => (
                    <tr key={err.id}>
                      <td>
                        <strong>Row {err.rowNumber}</strong>
                        {studentIn(err.rowData) && <div>{studentIn(err.rowData)}</div>}
                        {fieldLabel(err.fieldName, err.errorMessage) && (
                          <div className="app-hint">{fieldLabel(err.fieldName, err.errorMessage)}</div>
                        )}
                      </td>
                      <td><RowProblems rowData={err.rowData} fallback={err.errorMessage} labels={FIELD_LABELS} /></td>
                    </tr>
                  ))}
                </DataTable>
                <p className="app-hint">
                  Still stuck? Ask your School Admin, or contact EDU 360 support from the Support
                  page and send them the row number.
                </p>
              </div>
            )}

            <div className="app-inline-actions timetable-form-actions">
              <Button
                type="button"
                variant="secondary"
                onClick={() => {
                  reset();
                  setCsvContent("");
                  setUpload(null);
                }}
                disabled={busy === "import"}
              >
                {clean ? "Choose another file" : "Fix my file first"}
              </Button>
              <Button
                type="button"
                busy={busy === "import"}
                disabled={job.validRows === 0}
                onClick={() => start(clean ? "CLEAN_ONLY" : "GOOD_ROWS_ONLY")}
              >
                {busy === "import"
                  ? `Adding ${job.validRows} ${job.validRows === 1 ? "student" : "students"}…`
                  : clean
                  ? `Add ${job.validRows} ${job.validRows === 1 ? "student" : "students"}`
                  : `Add the ${job.validRows} ready ${job.validRows === 1 ? "student" : "students"} now`}
              </Button>
            </div>
          </section>
        )}

        {finished && (
          <section aria-live="polite" className="app-form">
            <Notice tone={failedAfterCheck > 0 ? "warning" : "success"} inline>
              {added} {added === 1 ? "student was" : "students were"} added with their guardians.
              {failedAfterCheck > 0 &&
                ` ${failedAfterCheck} could not be added at the last moment. Nothing half-finished was saved for them. Open the Students list, then upload those rows again.`}
            </Notice>
            {finished.signInSheetAvailable && (
              <Notice tone="warning" inline>
                The sign-in sheet lists each new student's and guardian's sign-in name and temporary
                password. It can be downloaded <strong>once</strong>, so download it now and hand each
                person only their own line. If you lose it, reset the password from Users.
              </Notice>
            )}
            <p className="app-hint">
              Admission numbers were kept from your file or created for you. Next: set up fees so
              invoices can be raised for these students.
            </p>
            <div className="app-inline-actions timetable-form-actions">
              <Link
                to="/finance/structures"
                onClick={(event) => {
                  if (sheetPending) event.preventDefault();
                  requestClose();
                }}
              >
                Set up fees
              </Link>
              {finished.signInSheetAvailable && (
                <Button type="button" variant="secondary" onClick={() => void downloadSheet()} busy={busy === "template"}>
                  Download sign-in sheet
                </Button>
              )}
              <Button type="button" onClick={requestClose}>
                Done
              </Button>
            </div>
            {askClose && sheetPending && (
              <Notice tone="warning" inline title="Download the sign-in sheet first?">
                Without it you must reset passwords one by one from Users.
                <span className="app-inline-actions">
                  <Button type="button" variant="secondary" size="sm" onClick={() => setAskClose(false)}>
                    Keep this open
                  </Button>
                  <Button type="button" variant="danger" size="sm" onClick={onClose}>
                    Close anyway
                  </Button>
                </span>
              </Notice>
            )}
          </section>
        )}
      </div>
    </Modal>
  );
}

export default StudentImportModal;
