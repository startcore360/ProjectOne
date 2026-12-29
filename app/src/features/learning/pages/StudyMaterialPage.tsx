import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  Button,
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
  TextAreaField,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { formatDateTime } from "../../../utils/dateUtils";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import {
  ACCEPTED_FILES,
  MAX_FILE_BYTES,
  learningApi,
  type MaterialChoice,
  type StudyMaterial,
} from "../api/learningApi";
import { useInstitutionList } from "../api/useInstitutionList";

export default function StudyMaterialPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const userId = useAppSelector((state) => state.auth.user?.id);
  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const institutionList = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [adding, setAdding] = useState(false);
  const [actingId, setActingId] = useState("");

  const load = useCallback(
    () => learningApi.listMaterials(tenantId, institutionId),
    [tenantId, institutionId],
  );
  const list = useInstitutionList(
    tenantId && institutionId ? `${tenantId}|${institutionId}` : "",
    load,
  );
  const rows = list.data?.items ?? [];
  const canUpload = Boolean(list.data?.canUpload);
  const canOpen = Boolean(list.data?.canOpen);

  async function open(row: StudyMaterial) {
    setActingId(row.id);
    try {
      await learningApi.saveFile(tenantId, row.fileId, row.fileName);
    } catch (error) {
      toast.error(error, { title: "Could not open the file" });
    } finally {
      setActingId("");
    }
  }

  async function remove(row: StudyMaterial) {
    const ok = await confirm({
      title: "Remove this material?",
      message: `Students and parents will no longer see "${row.title}".`,
      confirmLabel: "Remove",
    });
    if (!ok) return;
    setActingId(row.id);
    try {
      await learningApi.archiveMaterial(tenantId, row.id, row.version);
      toast.success("Material removed.");
    } catch (error) {
      toast.error(error, { title: "Could not remove the material" });
    } finally {
      await list.reload();
      setActingId("");
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Study material"
        description="Files that teachers share with a class or a group."
      />
      <InstitutionPicker
        id="material-institution"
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
          title="Study material could not be loaded"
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
          description="Choose an institution to see its study material."
        />
      ) : (
        <Panel
          title="Shared material"
          action={
            canUpload ? <Button onClick={() => setAdding(true)}>Add material</Button> : undefined
          }
        >
          <DataTable
            headers={["Subject", "Class", "Title", "Uploaded by", "Date", "Actions"]}
            loading={list.loading || institutionList.loading}
            loadingLabel="Loading study material"
            empty={rows.length === 0}
            emptyMessage={
              canUpload ? "No material yet. Use Add material to share a file." : "No material yet."
            }
          >
            {rows.map((row) => (
              <tr key={row.id}>
                <td>{row.subjectName}</td>
                <td>{row.audience}</td>
                <td>
                  {row.title}
                  {row.description && <p className="app-hint">{row.description}</p>}
                </td>
                <td>{row.uploadedByName ?? "—"}</td>
                <td>{formatDateTime(row.createdAt)}</td>
                <td>
                  <div className="app-inline-actions">
                    {!row.fileReady ? (
                      <span className="app-hint">
                        {row.fileRefused ? "File refused by the security check" : "Security check in progress"}
                      </span>
                    ) : (
                      canOpen && (
                        <Button
                          size="sm"
                          variant="secondary"
                          aria-label={`Open file for ${row.title}`}
                          disabled={Boolean(actingId)}
                          onClick={() => void open(row)}
                        >
                          Open file
                        </Button>
                      )
                    )}
                    {canUpload && row.uploadedBy === userId && (
                      <Button
                        size="sm"
                        variant="secondary"
                        aria-label={`Remove ${row.title}`}
                        disabled={Boolean(actingId)}
                        onClick={() => void remove(row)}
                      >
                        Remove
                      </Button>
                    )}
                  </div>
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
      {adding && (
        <AddMaterial
          tenantId={tenantId}
          institutionId={institutionId}
          onClose={() => setAdding(false)}
          onSaved={() => {
            setAdding(false);
            void list.reload();
          }}
        />
      )}
      {dialog}
    </div>
  );
}

const choiceKey = (choice: MaterialChoice) =>
  `${choice.courseOfferingId}|${choice.sectionId ?? choice.subjectGroupId}`;

function AddMaterial({
  tenantId,
  institutionId,
  onClose,
  onSaved,
}: {
  tenantId: string;
  institutionId: string;
  onClose: () => void;
  onSaved: () => void;
}) {
  const toast = useFeedback();
  const [choices, setChoices] = useState<MaterialChoice[] | null>(null);
  const [choicesError, setChoicesError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [chosen, setChosen] = useState("");
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let active = true;
    learningApi
      .materialChoices(tenantId, institutionId)
      .then((data) => active && setChoices(data))
      .catch((error: unknown) => active && setChoicesError(toast.message(error)));
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, attempt, toast]);

  async function save(event: FormEvent) {
    event.preventDefault();
    const choice = choices?.find((item) => choiceKey(item) === chosen);
    const problems: Record<string, string> = {};
    if (!choice) problems.choice = "Choose a class and subject.";
    if (!title.trim()) problems.title = "Enter a title.";
    if (!file) problems.file = "Choose a file.";
    setErrors(problems);
    setFormError("");
    if (!choice || !file || !title.trim()) return;
    setBusy(true);
    try {
      const fileId = await learningApi.uploadFile(tenantId, institutionId, "STUDY_MATERIAL", file);
      await learningApi.createMaterial(tenantId, {
        institutionId,
        courseOfferingId: choice.courseOfferingId,
        sectionId: choice.sectionId,
        subjectGroupId: choice.subjectGroupId,
        title: title.trim(),
        description: description.trim(),
        fileId,
      });
      toast.success("Material added.");
      onSaved();
    } catch (error) {
      setFormError(toast.formError(error, "The material could not be saved."));
      setBusy(false);
    }
  }

  return (
    <Modal
      isOpen
      onClose={busy ? () => undefined : onClose}
      title="Add material"
      description="Share a file with a class or a group."
      closeOnBackdrop={false}
    >
      <Form onSubmit={save} className="app-form" noValidate>
        {formError && (
          <Notice tone="danger" inline>
            {formError}
          </Notice>
        )}
        {choicesError && (
          <ErrorState
            title="Your classes could not be loaded"
            message={choicesError}
            action={
              <Button
                variant="secondary"
                onClick={() => {
                  setChoicesError("");
                  setAttempt((value) => value + 1);
                }}
              >
                Try again
              </Button>
            }
          />
        )}
        {choices?.length === 0 && (
          <Notice tone="info">
            You do not teach a subject yet, so you cannot add material. Ask your Admin to give you a
            subject.
          </Notice>
        )}
        <SelectField
          id="material-choice"
          label="Class and subject"
          required
          value={chosen}
          error={errors.choice}
          disabled={!choices}
          onChange={(event) => setChosen(event.target.value)}
        >
          <option value="">
            {!choices && !choicesError ? "Loading…" : "Choose a class and subject"}
          </option>
          {choices?.map((item) => (
            <option key={choiceKey(item)} value={choiceKey(item)}>
              {item.audience} - {item.subjectName}
            </option>
          ))}
        </SelectField>
        <TextField
          id="material-title"
          label="Title"
          required
          maxLength={200}
          value={title}
          error={errors.title}
          onChange={(event) => setTitle(event.target.value)}
        />
        <TextAreaField
          id="material-description"
          label="Description"
          maxLength={2000}
          value={description}
          onChange={(event) => setDescription(event.target.value)}
        />
        <FileInput
          id="material-file"
          label="File"
          required
          accept={ACCEPTED_FILES}
          maxSizeBytes={MAX_FILE_BYTES}
          hint="PDF, Word, Excel, PowerPoint, picture or text file. Up to 10 MB."
          error={errors.file}
          onChange={(files) => {
            setFile(files[0] ?? null);
            // Let the file box show its own message (for example, too large).
            setErrors((old) => ({ ...old, file: "" }));
          }}
        />
        <footer className="app-modal__footer">
          <Button variant="secondary" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button type="submit" busy={busy} disabled={busy || !choices?.length}>
            Save
          </Button>
        </footer>
      </Form>
    </Modal>
  );
}
