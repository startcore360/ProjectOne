import { useEffect, useState, type FormEvent } from "react";
import { Form, Button, Modal, MultiSelectField, Notice } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { academicService, type CoverageRow } from "../../api/academicService";
import { staffService, type TeacherLookupItem } from "../../api/staffService";

/** Most teachers one subject may have in one section. The server enforces the same number. */
export const MAX_TEACHERS_PER_SUBJECT = 3;

type Props = {
  tenantId: string;
  institutionId: string;
  row: CoverageRow;
  onClose: () => void;
  onChanged: () => void;
};

/**
 * WHAT: change who teaches one subject in one section (up to 3 teachers).
 * HOW: the field starts with today's teachers. Save lists who will be added and removed and waits for "Yes, save".
 * Removals run first, so swapping a teacher never trips the 3-teacher limit. A removed teacher's allocation is
 * ENDED, not deleted: past attendance and marks stay linked.
 * WHY: a subject can have several teachers; one screen per subject is the simple way to fix mistakes.
 */
export function SubjectTeachersModal({ tenantId, institutionId, row, onClose, onChanged }: Props) {
  const [teachers, setTeachers] = useState<TeacherLookupItem[] | null>(null);
  const [loadError, setLoadError] = useState("");
  const [chosen, setChosen] = useState<string[]>(() => row.teachers.map((t) => t.staffAssignmentId));
  const [pending, setPending] = useState<{ add: string[]; remove: CoverageRow["teachers"] } | null>(null);
  const [busy, setBusy] = useState(false);
  const [problems, setProblems] = useState<string[]>([]);
  const where = `${row.subjectName} in ${row.className} ${row.sectionName}`;

  useEffect(() => {
    let active = true;
    staffService
      .teacherLookup(tenantId, institutionId, "SUBJECT_ALLOCATE")
      .then((rows) => active && setTeachers(rows))
      .catch((err: unknown) => active && setLoadError(getApiErrorMessage(err)));
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  const nameOf = (id: string) =>
    teachers?.find((t) => t.staffAssignmentId === id)?.fullName ??
    row.teachers.find((t) => t.staffAssignmentId === id)?.fullName ??
    "Teacher";

  // Current teachers who are no longer active still need to show as chips, so they can be removed.
  const options = [
    ...(teachers ?? []).map((t) => ({ value: t.staffAssignmentId, label: t.fullName })),
    ...row.teachers
      .filter((t) => !(teachers ?? []).some((x) => x.staffAssignmentId === t.staffAssignmentId))
      .map((t) => ({ value: t.staffAssignmentId, label: t.fullName ?? "Teacher" })),
  ];

  const review = (event: FormEvent) => {
    event.preventDefault();
    const have = new Set(row.teachers.map((t) => t.staffAssignmentId));
    const want = new Set(chosen);
    const add = chosen.filter((id) => !have.has(id));
    const remove = row.teachers.filter((t) => !want.has(t.staffAssignmentId));
    if (add.length === 0 && remove.length === 0) return onClose();
    setProblems([]);
    setPending({ add, remove });
  };

  const save = async () => {
    if (!pending) return;
    setBusy(true);
    const failed: string[] = [];
    for (const teacher of pending.remove) {
      try {
        await academicService.endSubjectAllocation(tenantId, teacher.subjectAllocationId);
      } catch (cause) {
        failed.push(`Remove ${teacher.fullName ?? "teacher"}: ${getApiErrorMessage(cause)}`);
      }
    }
    for (const staffAssignmentId of pending.add) {
      try {
        await academicService.allocateSubject(tenantId, {
          institutionId,
          courseOfferingId: row.courseOfferingId,
          sectionId: row.sectionId,
          staffAssignmentId,
        });
      } catch (cause) {
        failed.push(`Add ${nameOf(staffAssignmentId)}: ${getApiErrorMessage(cause)}`);
      }
    }
    setPending(null);
    setBusy(false);
    onChanged();
    if (failed.length === 0) onClose();
    else setProblems(failed);
  };

  return (
    <Modal
      isOpen
      onClose={() => !busy && onClose()}
      title="Teachers for this subject"
      titleId="subject-teachers-title"
      description={`Who teaches ${where}. Up to ${MAX_TEACHERS_PER_SUBJECT} teachers.`}
      size="md"
    >
      <Form onSubmit={review} className="app-stack">
        {problems.length > 0 && (
          <Notice tone="danger">
            Some changes were not saved:
            <ul>
              {problems.map((line) => (
                <li key={line}>{line}</li>
              ))}
            </ul>
          </Notice>
        )}
        {loadError && <Notice tone="danger">{loadError}</Notice>}
        {row.teachers.length > MAX_TEACHERS_PER_SUBJECT && (
          <Notice tone="warning">
            This subject has {row.teachers.length} teachers, more than the {MAX_TEACHERS_PER_SUBJECT} allowed.
            Remove {row.teachers.length - MAX_TEACHERS_PER_SUBJECT} of them.
          </Notice>
        )}
        <MultiSelectField
          id="subject-teachers"
          label="Teachers"
          placeholder={teachers ? "Type to search teachers" : "Loading teachers…"}
          options={options}
          selected={chosen}
          max={MAX_TEACHERS_PER_SUBJECT}
          onChange={(next) => {
            setChosen(next);
            setPending(null);
          }}
          emptyText="No active teachers found."
          disabled={busy || teachers === null}
        />
        {pending ? (
          <Notice tone="warning">
            <strong>Save these changes?</strong>
            <ul>
              {pending.add.length > 0 && <li>Add: {pending.add.map(nameOf).join(", ")}</li>}
              {pending.remove.length > 0 && (
                <li>Remove: {pending.remove.map((t) => t.fullName ?? "Teacher").join(", ")}</li>
              )}
            </ul>
            {pending.remove.length > 0 && (
              <p>Removed teachers are kept in the history. Their past attendance and marks stay.</p>
            )}
            <span className="app-inline-actions">
              <Button type="button" size="sm" variant="secondary" disabled={busy} onClick={() => setPending(null)}>
                Go back
              </Button>
              <Button type="button" size="sm" busy={busy} onClick={() => void save()}>
                Yes, save
              </Button>
            </span>
          </Notice>
        ) : (
          <div className="app-inline-actions">
            <Button type="button" variant="secondary" onClick={onClose}>
              Cancel
            </Button>
            <Button type="submit" disabled={chosen.length > MAX_TEACHERS_PER_SUBJECT}>
              Save changes
            </Button>
          </div>
        )}
      </Form>
    </Modal>
  );
}
