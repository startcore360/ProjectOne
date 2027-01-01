import { useEffect, useState } from "react";
import {
  Button, DataTable, ErrorState, FormModal, Notice, SearchBox, SelectField, TextField,
} from "../../../design-system/components";
import { getApiErrorMessage, getApiFieldErrors } from "../../../lib/apiErrors";
import { scholarshipService, type Candidate, type Candidates } from "../api/scholarshipService";

export type PickedStudent = Pick<Candidate, "enrollmentId" | "studentName" | "studentCode" | "className"> & { reason: string };

type Props = {
  tenantId: string;
  schemeId: string;
  schemeName: string;
  /** The students already in the list, when a list is changed. */
  initial?: PickedStudent[];
  onClose: () => void;
  onSave: (students: { enrollmentId: string; reason: string }[]) => Promise<unknown>;
};

const MAX = 500;
const goodReason = (reason: string) => reason.trim().length >= 3;

/** Pick students by hand (UD-62): write a reason, then add students. Each reason can still be changed below. */
export function PickStudentsModal({ tenantId, schemeId, schemeName, initial = [], onClose, onSave }: Props) {
  const [picked, setPicked] = useState<PickedStudent[]>(initial);
  const [reason, setReason] = useState("");
  const [search, setSearch] = useState("");
  const [sectionId, setSectionId] = useState("");
  const [retry, setRetry] = useState(0);
  const [found, setFound] = useState<Candidates | null>(null);
  const [loadError, setLoadError] = useState("");
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let current = true;
    // Wait for a short pause in the typing; an older answer never replaces a newer one.
    const timer = setTimeout(() => {
      scholarshipService.candidates(tenantId, schemeId, search, sectionId)
        .then((data) => { if (current) { setFound(data); setLoadError(""); } })
        .catch((cause) => { if (current) setLoadError(getApiErrorMessage(cause)); });
    }, search ? 300 : 0);
    return () => { current = false; clearTimeout(timer); };
  }, [tenantId, schemeId, search, sectionId, retry]);

  const isPicked = new Set(picked.map((student) => student.enrollmentId));
  const canAdd = goodReason(reason) && picked.length < MAX;
  const add = ({ enrollmentId, studentName, studentCode, className }: Candidate) =>
    setPicked((now) => [...now, { enrollmentId, studentName, studentCode, className, reason: reason.trim() }]);

  async function save() {
    setError(null);
    try {
      await onSave(picked.map((student) => ({ enrollmentId: student.enrollmentId, reason: student.reason.trim() })));
    } catch (cause) {
      setError(getApiFieldErrors(cause).students ?? getApiErrorMessage(cause));
    }
  }

  return (
    <FormModal
      isOpen
      onClose={onClose}
      onSubmit={save}
      title="Pick students"
      description={`For ${schemeName}. Saving does not change any fee. You send the list for approval after this.`}
      submitLabel={`Save list (${picked.length})`}
      submitDisabled={picked.length === 0 || picked.some((student) => !goodReason(student.reason))}
      error={error}
      size="xl"
    >
      <TextField id="pick-reason" label="Reason" value={reason} maxLength={300}
        hint="Write the reason first, then add the students it is for. Example: First in class."
        onChange={(e) => setReason(e.target.value)} />
      <div className="app-form-grid">
        <SearchBox label="Find a student" placeholder="Name or admission number" value={search} onChange={setSearch} />
        <SelectField id="pick-class" label="Class" value={sectionId} onChange={(e) => setSectionId(e.target.value)}>
          <option value="">All classes</option>
          {(found?.sections ?? []).map((section) => <option key={section.id} value={section.id}>{section.name}</option>)}
        </SelectField>
      </div>
      {loadError ? (
        <ErrorState title="Could not load the students" message={loadError}
          action={<Button variant="secondary" onClick={() => setRetry((n) => n + 1)}>Try again</Button>} />
      ) : (
        <DataTable headers={["Student", "Class", "Action"]} ariaLabel="Students to pick from" loading={!found} loadingRows={4}
          empty={found?.students.length === 0} emptyMessage="No student found in the year of this scheme." pageSize={5} showPageSize={false}>
          {(found?.students ?? []).map((student) => (
            <tr key={student.enrollmentId}>
              <td><strong>{student.studentName}</strong><span className="app-cell-sub">{student.studentCode}</span></td>
              <td>{student.className ?? "-"}</td>
              <td>
                {student.hasThisScheme ? "Already has this scheme" : isPicked.has(student.enrollmentId) ? "Added" : (
                  <Button size="sm" variant="secondary" disabled={!canAdd} aria-label={`Add ${student.studentName}`}
                    onClick={() => add(student)}>Add</Button>
                )}
              </td>
            </tr>
          ))}
        </DataTable>
      )}
      {!goodReason(reason) && <p className="eds-field__hint">Write a reason (at least 3 letters) to add a student.</p>}
      {found?.more && <p className="eds-field__hint">Only the first 200 students are shown. Search or choose a class.</p>}
      {picked.length >= MAX && <Notice tone="warning" inline>A list can have {MAX} students at most.</Notice>}

      <h3 className="app-section-title">Picked students ({picked.length})</h3>
      <DataTable headers={["Student", "Reason", "Action"]} ariaLabel="Picked students" empty={picked.length === 0}
        emptyMessage="Nobody is picked yet." pageSize={10} showPageSize={false}>
        {picked.map((student) => (
          <tr key={student.enrollmentId}>
            <td><strong>{student.studentName}</strong><span className="app-cell-sub">{student.className ?? student.studentCode}</span></td>
            <td>
              <TextField id={`reason-${student.enrollmentId}`} label="Reason" aria-label={`Reason for ${student.studentName}`} maxLength={300}
                value={student.reason} error={goodReason(student.reason) ? undefined : "Write at least 3 letters."}
                onChange={(e) => setPicked((now) => now.map((one) =>
                  one.enrollmentId === student.enrollmentId ? { ...one, reason: e.target.value } : one))} />
            </td>
            <td>
              <Button size="sm" variant="tertiary" aria-label={`Remove ${student.studentName}`}
                onClick={() => setPicked((now) => now.filter((one) => one.enrollmentId !== student.enrollmentId))}>Remove</Button>
            </td>
          </tr>
        ))}
      </DataTable>
    </FormModal>
  );
}
