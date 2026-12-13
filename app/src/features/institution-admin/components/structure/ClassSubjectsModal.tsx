import { useState, type FormEvent } from "react";
import { Form, Button, Modal, MultiSelectField, Notice } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type CourseOfferingItem, type SubjectItem } from "../../api/institutionService";

type Props = {
  tenantId: string;
  institutionId: string;
  classId: string;
  className: string;
  academicSessionId: string;
  yearLabel: string;
  subjects: SubjectItem[];
  /** What this class learns in this year today. */
  current: CourseOfferingItem[];
  onClose: () => void;
  onChanged: () => Promise<void>;
};

/**
 * WHAT: change which subjects one class learns in one year.
 * HOW: the field starts with today's subjects. Save shows exactly what will be added and removed and waits for
 * "Yes, save". Removing is refused by the server once exams, marks or teachers use that subject in this class;
 * those lines are reported and the rest still save.
 * WHY: fixing a mistake should be one screen per class, not one row per subject.
 */
export function ClassSubjectsModal({
  tenantId,
  institutionId,
  classId,
  className,
  academicSessionId,
  yearLabel,
  subjects,
  current,
  onClose,
  onChanged,
}: Props) {
  const [chosen, setChosen] = useState<string[]>(() => current.map((item) => item.subjectId));
  const [pending, setPending] = useState<{ add: string[]; remove: CourseOfferingItem[] } | null>(null);
  const [busy, setBusy] = useState(false);
  const [problems, setProblems] = useState<string[]>([]);
  const nameOf = (id: string) => subjects.find((item) => item.subjectId === id)?.subjectName ?? "Subject";

  const review = (event: FormEvent) => {
    event.preventDefault();
    const have = new Set(current.map((item) => item.subjectId));
    const want = new Set(chosen);
    const add = chosen.filter((id) => !have.has(id));
    const remove = current.filter((item) => !want.has(item.subjectId));
    if (add.length === 0 && remove.length === 0) return onClose();
    setProblems([]);
    setPending({ add, remove });
  };

  const save = async () => {
    if (!pending) return;
    setBusy(true);
    const failed: string[] = [];
    for (const subjectId of pending.add) {
      try {
        await institutionService.createCourseOffering(tenantId, institutionId, { subjectId, classId, academicSessionId });
      } catch (cause) {
        failed.push(`Add ${nameOf(subjectId)}: ${getApiErrorMessage(cause)}`);
      }
    }
    for (const item of pending.remove) {
      try {
        await institutionService.removeCourseOffering(tenantId, institutionId, item.courseOfferingId, item.rowVersion ?? 1);
      } catch (cause) {
        failed.push(`Remove ${nameOf(item.subjectId)}: ${getApiErrorMessage(cause)}`);
      }
    }
    setPending(null);
    setBusy(false);
    await onChanged();
    if (failed.length === 0) onClose();
    else setProblems(failed);
  };

  return (
    <Modal
      isOpen
      onClose={() => !busy && onClose()}
      title={`Subjects for ${className}`}
      titleId="class-subjects-title"
      description={`What ${className} learns in ${yearLabel}.`}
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
        <MultiSelectField
          id="class-subjects"
          label="Subjects"
          placeholder="Type to search subjects"
          // Archived subjects are not offered; one this class already has stays listed so it can be removed.
          options={subjects
            .filter((item) => item.status === "ACTIVE" || chosen.includes(item.subjectId))
            .map((item) => ({ value: item.subjectId, label: item.subjectName }))}
          selected={chosen}
          onChange={(next) => {
            setChosen(next);
            setPending(null);
          }}
          emptyText="Create a subject first."
          disabled={busy}
        />
        {pending ? (
          <Notice tone="warning">
            <strong>Save these changes?</strong>
            <ul>
              {pending.add.length > 0 && <li>Add: {pending.add.map(nameOf).join(", ")}</li>}
              {pending.remove.length > 0 && <li>Remove: {pending.remove.map((item) => nameOf(item.subjectId)).join(", ")}</li>}
            </ul>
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
            <Button type="submit">Save changes</Button>
          </div>
        )}
      </Form>
    </Modal>
  );
}
