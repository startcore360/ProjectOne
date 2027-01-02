import { useCallback, useState, type FormEvent } from "react";
import {
  Button,
  CheckboxField,
  DataTable,
  EmptyState,
  ErrorState,
  FileInput,
  Form,
  Modal,
  Notice,
  PageHeader,
  Panel,
  PermissionDeniedState,
  SelectField,
  StatusBadge,
  TextAreaField,
} from "../../../design-system/components";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { formatDateTime } from "../../../utils/dateUtils";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import {
  ACCEPTED_FILES,
  MAX_FILE_BYTES,
  learningApi,
  type Syllabus,
  type SyllabusSubject,
} from "../api/learningApi";
import { useInstitutionList } from "../api/useInstitutionList";

const yearName = (row: Syllabus) => row.academicSessionName ?? "Any year";

export default function SyllabusPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const institutionList = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  /** "new" for a new draft, a row for editing it. */
  const [editing, setEditing] = useState<Syllabus | "new" | null>(null);
  const [viewing, setViewing] = useState<Syllabus | null>(null);
  const [actingId, setActingId] = useState("");

  const load = useCallback(
    () => learningApi.listSyllabi(tenantId, institutionId),
    [tenantId, institutionId],
  );
  const list = useInstitutionList(
    tenantId && institutionId ? `${tenantId}|${institutionId}` : "",
    load,
  );
  const rows = list.data?.items ?? [];
  const canManage = Boolean(list.data?.canManage);
  const canOpen = Boolean(list.data?.canOpen);

  async function open(row: Syllabus) {
    if (!row.fileId) return;
    setActingId(row.id);
    try {
      await learningApi.saveFile(tenantId, row.fileId, row.fileName ?? "syllabus");
    } catch (error) {
      toast.error(error, { title: "Could not open the file" });
    } finally {
      setActingId("");
    }
  }

  async function publish(row: Syllabus) {
    const ok = await confirm({
      title: "Publish this syllabus?",
      message: `Version ${row.versionNo} of ${row.subjectName} will be the one people see. The old published version is kept but replaced. You cannot change a published version.`,
      confirmLabel: "Publish",
      confirmTone: "primary",
    });
    if (!ok) return;
    setActingId(row.id);
    try {
      await learningApi.publishSyllabus(tenantId, row.id, row.version);
      toast.success("Syllabus published.");
    } catch (error) {
      toast.error(error, { title: "Could not publish the syllabus" });
    } finally {
      await list.reload();
      setActingId("");
    }
  }

  return (
    <div className="app-page">
      <PageHeader title="Syllabus" description="What is taught in each subject." />
      <InstitutionPicker
        id="syllabus-institution"
        institutions={institutionList.institutions}
        loading={institutionList.loading}
        value={institutionId}
        onChange={setInstitutionId}
      />
      {institutionList.error ? (
        <ErrorState
          title="Institutions could not be loaded"
          message={toast.message(institutionList.error)}
          action={
            <Button variant="secondary" onClick={() => void institutionList.reload()}>
              Try again
            </Button>
          }
        />
      ) : list.denied ? (
        <PermissionDeniedState details={list.denied} />
      ) : list.error ? (
        <ErrorState
          title="Syllabus could not be loaded"
          message={list.error}
          action={
            <Button variant="secondary" onClick={() => void list.reload()}>
              Try again
            </Button>
          }
        />
      ) : !institutionId && !institutionList.loading ? (
        <EmptyState
          title="Choose an institution"
          description="Choose an institution to see its syllabus."
        />
      ) : (
        <Panel
          title="Versions"
          action={
            canManage ? <Button onClick={() => setEditing("new")}>New draft</Button> : undefined
          }
        >
          <DataTable
            headers={["Subject", "Year", "Version", "Status", "Changed", "Actions"]}
            loading={list.loading || institutionList.loading}
            loadingLabel="Loading syllabus"
            empty={rows.length === 0}
            emptyMessage={
              canManage
                ? "No syllabus yet. Use New draft to start."
                : "No syllabus has been published yet."
            }
          >
            {rows.map((row) => (
              <tr key={row.id}>
                <td>
                  {row.subjectCode ? `${row.subjectName} (${row.subjectCode})` : row.subjectName}
                </td>
                <td>{yearName(row)}</td>
                <td>{row.versionNo}</td>
                <td>
                  <StatusBadge
                    status={row.status}
                    label={row.status === "SUPERSEDED" ? "Replaced" : undefined}
                  />
                </td>
                <td>{formatDateTime(row.updatedAt)}</td>
                <td>
                  <div className="app-inline-actions">
                    <Button
                      size="sm"
                      variant="secondary"
                      aria-label={`View ${row.subjectName} version ${row.versionNo}`}
                      onClick={() => setViewing(row)}
                    >
                      View
                    </Button>
                    {canManage && row.status === "DRAFT" && (
                      <>
                        <Button
                          size="sm"
                          variant="secondary"
                          aria-label={`Edit ${row.subjectName} version ${row.versionNo}`}
                          disabled={Boolean(actingId)}
                          onClick={() => setEditing(row)}
                        >
                          Edit
                        </Button>
                        <Button
                          size="sm"
                          aria-label={`Publish ${row.subjectName} version ${row.versionNo}`}
                          busy={actingId === row.id}
                          disabled={Boolean(actingId)}
                          onClick={() => void publish(row)}
                        >
                          Publish
                        </Button>
                      </>
                    )}
                  </div>
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
      {editing && (
        <DraftForm
          tenantId={tenantId}
          institutionId={institutionId}
          subjects={list.data?.subjects ?? []}
          years={list.data?.years ?? []}
          draft={editing === "new" ? null : editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            void list.reload();
          }}
        />
      )}
      {viewing && (
        <Modal
          isOpen
          size="lg"
          onClose={() => setViewing(null)}
          title={viewing.subjectName}
          description={`Version ${viewing.versionNo}, ${yearName(viewing)}`}
          footer={
            <div className="app-inline-actions">
              <Button variant="secondary" onClick={() => setViewing(null)}>
                Close
              </Button>
              {viewing.fileId && viewing.fileReady && canOpen && (
                <Button busy={actingId === viewing.id} onClick={() => void open(viewing)}>
                  Open file
                </Button>
              )}
            </div>
          }
        >
          {viewing.contentText && <p className="app-card__body">{viewing.contentText}</p>}
          {viewing.fileId && (
            <p className="app-hint">
              {viewing.fileReady
                ? `File: ${viewing.fileName}`
                : viewing.fileRefused
                  ? "File refused by the security check. Attach another file."
                  : "Security check in progress"}
            </p>
          )}
        </Modal>
      )}
      {dialog}
    </div>
  );
}

function DraftForm({
  tenantId,
  institutionId,
  subjects,
  years,
  draft,
  onClose,
  onSaved,
}: {
  tenantId: string;
  institutionId: string;
  subjects: SyllabusSubject[];
  years: { academicSessionId: string; sessionLabel: string }[];
  draft: Syllabus | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const toast = useFeedback();
  const [subjectId, setSubjectId] = useState("");
  const [yearId, setYearId] = useState("");
  const [text, setText] = useState(draft?.contentText ?? "");
  const [file, setFile] = useState<File | null>(null);
  const [removeFile, setRemoveFile] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);

  async function save(event: FormEvent) {
    event.preventDefault();
    const keptFileId = removeFile ? null : (draft?.fileId ?? null);
    const problems: Record<string, string> = {};
    if (!draft && !subjectId) problems.subject = "Choose a subject.";
    if (!text.trim() && !file && !keptFileId)
      problems.text = "Write the syllabus or attach a file.";
    setErrors(problems);
    setFormError("");
    if (Object.keys(problems).length > 0) return;
    setBusy(true);
    try {
      const fileId = file
        ? await learningApi.uploadFile(tenantId, institutionId, "SYLLABUS", file)
        : keptFileId;
      if (draft) {
        await learningApi.updateSyllabus(tenantId, draft.id, draft.version, {
          contentText: text.trim(),
          fileId,
        });
      } else {
        await learningApi.createSyllabus(tenantId, {
          institutionId,
          subjectId,
          academicSessionId: yearId || null,
          contentText: text.trim(),
          fileId,
        });
      }
      toast.success("Draft saved. Publish it when you are ready.");
      onSaved();
    } catch (error) {
      setFormError(toast.formError(error, "The draft could not be saved."));
      setBusy(false);
    }
  }

  return (
    <Modal
      isOpen
      size="lg"
      onClose={busy ? () => undefined : onClose}
      title={draft ? `Edit draft: ${draft.subjectName}` : "New draft"}
      description="People see it only after you publish it."
      closeOnBackdrop={false}
    >
      <Form onSubmit={save} className="app-form" noValidate>
        {formError && (
          <Notice tone="danger" inline>
            {formError}
          </Notice>
        )}
        {!draft && (
          <div className="app-form-grid">
            <SelectField
              id="syllabus-subject"
              label="Subject"
              required
              value={subjectId}
              error={errors.subject}
              hint={
                subjects.length === 0
                  ? "No subjects yet. Add one under Academic structure."
                  : undefined
              }
              onChange={(event) => setSubjectId(event.target.value)}
            >
              <option value="">Choose a subject</option>
              {subjects.map((item) => (
                <option key={item.subjectId} value={item.subjectId}>
                  {item.subjectCode
                    ? `${item.subjectName} (${item.subjectCode})`
                    : item.subjectName}
                </option>
              ))}
            </SelectField>
            <SelectField
              id="syllabus-year"
              label="Academic year"
              value={yearId}
              onChange={(event) => setYearId(event.target.value)}
            >
              <option value="">Any year</option>
              {years.map((item) => (
                <option key={item.academicSessionId} value={item.academicSessionId}>
                  {item.sessionLabel}
                </option>
              ))}
            </SelectField>
          </div>
        )}
        <TextAreaField
          id="syllabus-text"
          label="Syllabus text"
          rows={8}
          maxLength={50000}
          hint="Write the syllabus here, attach a file, or both."
          value={text}
          error={errors.text}
          onChange={(event) => setText(event.target.value)}
        />
        {draft?.fileId && (
          <CheckboxField
            id="syllabus-remove-file"
            label={`Remove the current file (${draft.fileName})`}
            checked={removeFile}
            onChange={(event) => setRemoveFile(event.target.checked)}
          />
        )}
        <FileInput
          id="syllabus-file"
          label={draft?.fileId ? "Replace the file" : "File"}
          accept={ACCEPTED_FILES}
          maxSizeBytes={MAX_FILE_BYTES}
          hint="PDF, Word, Excel, PowerPoint, picture or text file. Up to 10 MB."
          onChange={(files) => setFile(files[0] ?? null)}
        />
        <footer className="app-modal__footer">
          <Button variant="secondary" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button type="submit" busy={busy} disabled={busy}>
            Save draft
          </Button>
        </footer>
      </Form>
    </Modal>
  );
}
