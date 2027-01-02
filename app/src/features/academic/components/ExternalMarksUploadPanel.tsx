import { useState } from "react";
import api from "../../../services/axios";
import { useConfirm, useFeedback } from "../../../hooks";
import {
  Button,
  DataTable,
  FileInput,
  Notice,
  Panel,
  SelectField,
} from "../../../design-system/components";

export type UploadSection = {
  sectionId: string;
  sectionLabel: string;
  students: number;
  status: string;
  withExaminer?: number;
};
type CheckResult = {
  rows: number;
  students: number;
  replacing: number;
  errorCount: number;
  errors: { row: number | null; message: string }[];
};

const ONE_MB = 1_048_576;

function unavailable(section: UploadSection): string {
  if (section.status === "SUBMITTED") return "already sent";
  if (section.status === "APPROVED") return "already approved";
  return section.withExaminer ? "with the examiner" : "";
}

/** The Examination Clerk's outside marks: one CSV file for one section. Check first; saving sends it for approval. */
export function ExternalMarksUploadPanel({
  tenantId,
  scheduleId,
  sections,
  onSaved,
}: {
  tenantId: string;
  scheduleId: string;
  sections: UploadSection[];
  onSaved: () => void;
}) {
  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const open = sections.filter((section) => !unavailable(section));
  const [chosenId, setSectionId] = useState("");
  const sectionId = open.some((item) => item.sectionId === chosenId)
    ? chosenId
    : open.length === 1
      ? open[0].sectionId
      : "";
  const [file, setFile] = useState<{ name: string; csv: string } | null>(null);
  const [fileKey, setFileKey] = useState(0);
  const [check, setCheck] = useState<CheckResult | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState<"" | "template" | "check" | "save">("");
  const path = `/api/tenants/${tenantId}/external-marks-uploads`;

  function clearResult() {
    setCheck(null);
    setError("");
  }

  async function choose(files: File[]) {
    clearResult();
    setFile(null);
    if (!files[0]) return;
    try {
      setFile({ name: files[0].name, csv: await files[0].text() });
    } catch {
      setError("The file could not be read. Choose it again.");
    }
  }

  async function downloadTemplate() {
    setBusy("template");
    setError("");
    try {
      const { data } = await api.get<{ filename: string; csv: string }>(`${path}/template`, {
        params: { examScheduleId: scheduleId, sectionId },
      });
      const url = URL.createObjectURL(new Blob([data.csv], { type: "text/csv;charset=utf-8" }));
      const link = document.createElement("a");
      link.href = url;
      link.download = data.filename;
      link.click();
      URL.revokeObjectURL(url);
    } catch (cause) {
      setError(toast.formError(cause, "The template could not be downloaded."));
    } finally {
      setBusy("");
    }
  }

  async function send(checkOnly: boolean) {
    if (!file || !sectionId) return;
    if (!checkOnly) {
      const ok = await confirm({
        title: "Save these marks and send them for approval?",
        message:
          "The marks go to the Head of Department, then to the Principal (or the person who approves when there is no Principal). You cannot change them while they wait." +
          (check?.replacing
            ? ` ${check.replacing} mark${check.replacing === 1 ? "" : "s"} already entered will be replaced.`
            : ""),
        confirmLabel: "Save and send",
        confirmTone: "primary",
      });
      if (!ok) return;
    }
    setBusy(checkOnly ? "check" : "save");
    setError("");
    try {
      const { data } = await api.post<CheckResult & { message?: string }>(path, {
        examScheduleId: scheduleId,
        sectionId,
        fileName: file.name,
        csvContent: file.csv,
        checkOnly,
      });
      if (checkOnly) {
        setCheck(data);
      } else {
        toast.success(data.message ?? "Marks saved and sent for approval.");
        setCheck(null);
        setFile(null);
        setSectionId("");
        setFileKey((key) => key + 1);
        onSaved();
      }
    } catch (cause) {
      setCheck(null);
      setError(
        toast.formError(
          cause,
          checkOnly ? "The file could not be checked." : "The marks were not saved.",
        ),
      );
    } finally {
      setBusy("");
    }
  }

  return (
    <Panel
      title="Upload outside marks"
      description="Use this for marks that come from outside the college. Upload one CSV file for one section, with every student in it. Write AB for an absent student. The total of a paper with parts is added up for you."
    >
      {error && (
        <Notice tone="danger" onDismiss={() => setError("")}>
          {error}
        </Notice>
      )}
      {sections.length === 0 ? (
        <Notice tone="info">No students are enrolled for this paper yet.</Notice>
      ) : open.length === 0 ? (
        <Notice tone="info">
          Every section of this paper is already sent, approved or with an examiner, so nothing can
          be uploaded.
        </Notice>
      ) : (
        <div className="app-stack">
          <div className="app-form-grid">
            <SelectField
              id="outside-marks-section"
              label="Section"
              required
              value={sectionId}
              disabled={busy !== ""}
              onChange={(event) => {
                setSectionId(event.target.value);
                clearResult();
              }}
            >
              <option value="">Choose a section</option>
              {sections.map((section) => {
                const why = unavailable(section);
                return (
                  <option key={section.sectionId} value={section.sectionId} disabled={Boolean(why)}>
                    {section.sectionLabel} · {section.students} student
                    {section.students === 1 ? "" : "s"}
                    {why ? ` (${why})` : ""}
                  </option>
                );
              })}
            </SelectField>
            <FileInput
              key={fileKey}
              id="outside-marks-file"
              label="Marks file"
              accept=".csv,text/csv"
              hint="CSV, at most 1 MB. Use the template: it has the right columns, with one for each part if the paper has parts."
              maxSizeBytes={ONE_MB}
              disabled={busy !== ""}
              onChange={(files) => void choose(files)}
            />
          </div>
          <div className="app-inline-actions">
            <Button
              type="button"
              variant="secondary"
              busy={busy === "template"}
              disabled={!sectionId || busy !== ""}
              onClick={() => void downloadTemplate()}
            >
              Download template
            </Button>
            <Button
              type="button"
              variant={check && check.errorCount === 0 ? "secondary" : undefined}
              busy={busy === "check"}
              disabled={!sectionId || !file || busy !== ""}
              onClick={() => void send(true)}
            >
              Check file
            </Button>
            {check && check.errorCount === 0 && (
              <Button
                type="button"
                busy={busy === "save"}
                disabled={busy !== ""}
                onClick={() => void send(false)}
              >
                Save and send for approval
              </Button>
            )}
          </div>
          {check && check.errorCount === 0 && (
            <p role="status">
              The file is correct: {check.rows} of {check.students} students. Nothing is saved yet.
              {check.replacing > 0 &&
                ` ${check.replacing} mark${check.replacing === 1 ? "" : "s"} already entered will be replaced.`}
            </p>
          )}
          {check && check.errorCount > 0 && (
            <>
              <p role="alert">
                {check.errorCount} problem{check.errorCount === 1 ? "" : "s"} found. Nothing was
                saved. Correct the file, choose it again and check it.
                {check.errors.length < check.errorCount &&
                  ` The first ${check.errors.length} are shown.`}
              </p>
              <DataTable headers={["Row", "Problem"]} ariaLabel="Problems in the file">
                {check.errors.map((item, index) => (
                  <tr key={index}>
                    <td>{item.row ?? "Whole file"}</td>
                    <td>{item.message}</td>
                  </tr>
                ))}
              </DataTable>
            </>
          )}
        </div>
      )}
      {dialog}
    </Panel>
  );
}
