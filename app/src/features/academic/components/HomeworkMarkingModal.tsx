import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import {
  Button,
  EmptyState,
  ErrorState,
  Form,
  Modal,
  Notice,
  SelectField,
  SkeletonText,
  TextField,
} from "../../../design-system/components";
import { DiscardPrompt } from "../../../design-system/components/Modal";
import { useFeedback } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import api from "../../../services/axios";

type Status = "" | "COMPLETED" | "PENDING" | "NOT_SUBMITTED";
type Student = {
  enrollmentId: string;
  studentName: string;
  studentCode?: string | null;
  rollNumber?: string | number | null;
  status?: Status | null;
  teacherRemark?: string | null;
};
type Sheet = { items: Student[] };
type Entry = { status: Status; remark: string };

const REMARK_MAX = 1000;
const FORM_ID = "homework-marking-form";

const httpStatus = (cause: unknown) => (cause as { response?: { status?: number } })?.response?.status;
const problem = (cause: unknown) => {
  const status = httpStatus(cause);
  if (status === 401 || status === 403) return "You don't have permission to mark this homework.";
  if (status === 404) return "You can mark homework only for your own classes. Ask your school admin if this is your class.";
  return getApiErrorMessage(cause);
};
const savedEntry = (student: Student): Entry => ({ status: student.status ?? "", remark: student.teacherRemark ?? "" });

/** School homework status (MD-04): Completed, Pending or Not submitted for each student, with a remark for the family. */
export function HomeworkMarkingModal({ tenantId, assignmentId, title, onClose }: {
  tenantId: string;
  assignmentId: string;
  title: string;
  onClose: () => void;
}) {
  const toast = useFeedback();
  const endpoint = `/api/tenants/${tenantId}/academic/assignments/${assignmentId}/homework-statuses`;
  const [students, setStudents] = useState<Student[]>([]);
  const [entries, setEntries] = useState<Record<string, Entry>>({});
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<{ message: string; retry: boolean } | null>(null);
  const [formError, setFormError] = useState("");
  const [checked, setChecked] = useState(false);
  const [busy, setBusy] = useState(false);
  const version = useRef(0);
  const [askingToClose, setAskingToClose] = useState(false);

  const show = (sheet: Sheet) => {
    const items = Array.isArray(sheet?.items) ? sheet.items : [];
    setStudents(items);
    setEntries(Object.fromEntries(items.map((student) => [student.enrollmentId, savedEntry(student)])));
    setChecked(false);
  };

  const load = useCallback(async () => {
    const current = ++version.current;
    setLoading(true);
    setLoadError(null);
    try {
      const { data } = await api.get<Sheet>(endpoint);
      if (current === version.current) show(data);
    } catch (cause) {
      if (current === version.current) {
        const status = httpStatus(cause);
        setLoadError({ message: problem(cause), retry: status !== 401 && status !== 403 && status !== 404 });
      }
    } finally {
      if (current === version.current) setLoading(false);
    }
  }, [endpoint]);
  useEffect(() => {
    void load();
    return () => { version.current += 1; };
  }, [load]);

  const entryOf = (student: Student) => entries[student.enrollmentId] ?? savedEntry(student);
  const edit = (student: Student, change: Partial<Entry>) =>
    setEntries((all) => ({ ...all, [student.enrollmentId]: { ...(all[student.enrollmentId] ?? savedEntry(student)), ...change } }));
  // Only new or changed students are sent.
  const changed = students.filter((student) => {
    const entry = entryOf(student);
    const saved = savedEntry(student);
    return entry.status !== saved.status || entry.remark.trim() !== saved.remark.trim();
  });
  const statusMissing = (entry: Entry) => entry.status === "" && entry.remark.trim() !== "";

  async function save(event: FormEvent) {
    event.preventDefault();
    if (busy || changed.length === 0) return;
    setChecked(true);
    setFormError("");
    if (changed.some((student) => statusMissing(entryOf(student)) || entryOf(student).remark.length > REMARK_MAX)) return;
    setBusy(true);
    try {
      const { data } = await api.post<Sheet>(endpoint, {
        items: changed.map((student) => ({
          enrollmentId: student.enrollmentId,
          status: entryOf(student).status,
          teacherRemark: entryOf(student).remark.trim() || null,
        })),
      });
      show(data);
      toast.success("Homework marks saved. Students and parents can see them.");
    } catch (cause) {
      setFormError(toast.formError(cause, "The marks could not be saved."));
    } finally {
      setBusy(false);
    }
  }

  const ready = !loading && !loadError && students.length > 0;
  return (
    <Modal
      isOpen
      onClose={onClose}
      size="lg"
      closeOnBackdrop={false}
      title={`Mark homework: ${title}`}
      description="Students and parents can see the status and your remark. Students you do not mark are not saved."
      footer={
        <>
          {ready && changed.length === 0 && <span className="app-hint" role="status">No changes to save.</span>}
          <Button variant="secondary" onClick={() => (changed.length > 0 ? setAskingToClose(true) : onClose())}>Close</Button>
          {ready && (
            <Button type="submit" form={FORM_ID} busy={busy} disabled={busy || changed.length === 0}>Save</Button>
          )}
        </>
      }
    >
      {loading && (
        <div role="status" aria-busy="true">
          <span className="sr-only">Loading students…</span>
          <SkeletonText lines={5} />
        </div>
      )}
      {!loading && loadError && (
        <ErrorState title="Students could not be loaded" message={loadError.message}
          action={loadError.retry ? <Button variant="secondary" onClick={() => void load()}>Try again</Button> : undefined} />
      )}
      {!loading && !loadError && students.length === 0 && (
        <EmptyState icon="users" title="No students in this class" description="Add students to the class, then mark their homework." />
      )}
      {ready && (
        <Form id={FORM_ID} onSubmit={save} className="app-form" noValidate>
          {formError && <Notice tone="danger" onDismiss={() => setFormError("")}>{formError}</Notice>}
          <div className="app-inline-actions">
            <Button
              variant="secondary"
              size="sm"
              disabled={busy}
              onClick={() => students.forEach((student) => edit(student, { status: "COMPLETED" }))}
            >
              Mark all completed
            </Button>
          </div>
          {students.map((student) => {
            const entry = entryOf(student);
            const name = student.rollNumber ? `${student.studentName} (Roll ${student.rollNumber})` : student.studentName;
            return (
              <div className="app-form-grid" key={student.enrollmentId}>
                <SelectField
                  id={`hw-status-${student.enrollmentId}`}
                  label={name}
                  value={entry.status}
                  disabled={busy}
                  error={checked && statusMissing(entry) ? "Choose a status to save this remark." : undefined}
                  onChange={(event) => edit(student, { status: event.target.value as Status })}
                >
                  {!student.status && <option value="">Not marked</option>}
                  <option value="COMPLETED">Completed</option>
                  <option value="PENDING">Pending</option>
                  <option value="NOT_SUBMITTED">Not submitted</option>
                </SelectField>
                <TextField
                  id={`hw-remark-${student.enrollmentId}`}
                  label={`Remark for ${student.studentName} (optional)`}
                  maxLength={REMARK_MAX}
                  value={entry.remark}
                  disabled={busy}
                  onChange={(event) => edit(student, { remark: event.target.value })}
                />
              </div>
            );
          })}
        </Form>
      )}
      <DiscardPrompt isOpen={askingToClose} onKeep={() => setAskingToClose(false)} onDiscard={onClose} />
    </Modal>
  );
}
