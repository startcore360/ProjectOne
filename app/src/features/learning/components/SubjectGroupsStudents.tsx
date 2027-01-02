import { useCallback, useEffect, useState } from "react";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Modal,
  MultiSelectField,
  Notice,
  SkeletonTable,
} from "../../../design-system/components";
import { feedback } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import {
  subjectGroupsApi,
  type SubjectGroupItem,
  type SubjectGroupMembers,
} from "./SubjectGroupsApi";

/** The server takes at most this many students in one request. */
const MAX_AT_ONCE = 500;

type Props = {
  tenantId: string;
  group: SubjectGroupItem;
  onClose: () => void;
  onChanged: () => void;
};

export function SubjectGroupsStudents({ tenantId, group, onClose, onChanged }: Props) {
  const [data, setData] = useState<SubjectGroupMembers | null>(null);
  const [loadError, setLoadError] = useState("");
  const [chosen, setChosen] = useState<string[]>([]);
  const [fieldError, setFieldError] = useState("");
  const [error, setError] = useState("");
  const [removing, setRemoving] = useState<SubjectGroupMembers["members"][number] | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(
    () =>
      subjectGroupsApi
        .members(tenantId, group.id)
        .then((result) => {
          setData(result);
          setLoadError("");
        })
        .catch((cause: unknown) => setLoadError(getApiErrorMessage(cause))),
    [tenantId, group.id],
  );
  useEffect(() => {
    void load();
  }, [load]);

  const change = async (call: () => Promise<SubjectGroupMembers>, message: string) => {
    setBusy(true);
    setError("");
    try {
      setData(await call());
      setChosen([]);
      feedback.success(message);
      onChanged();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
      // The lists may be out of date (someone else added or moved a student).
      await load();
    } finally {
      setBusy(false);
      setRemoving(null);
    }
  };

  const add = () => {
    if (chosen.length === 0) return setFieldError("Choose at least one student.");
    if (chosen.length > MAX_AT_ONCE)
      return setFieldError(`Choose ${MAX_AT_ONCE} students or fewer at a time.`);
    setFieldError("");
    void change(
      () => subjectGroupsApi.addMembers(tenantId, group.id, chosen),
      chosen.length === 1 ? "1 student was added." : `${chosen.length} students were added.`,
    );
  };

  return (
    <Modal
      isOpen
      onClose={() => !busy && onClose()}
      title={`Students in ${group.groupName}`}
      description={`${group.subjectName} — ${group.className ?? ""} — ${group.academicSessionName}`}
      size="lg"
    >
      <div className="app-form app-stack app-stack--sm">
        {loadError && (
          <ErrorState
            title="We could not load the students"
            message={loadError}
            action={
              <Button type="button" variant="secondary" onClick={() => void load()}>
                Try again
              </Button>
            }
          />
        )}
        {!data && !loadError && <SkeletonTable rows={4} columns={4} />}
        {error && (
          <Notice tone="danger" inline>
            {error}
          </Notice>
        )}
        {data && (
          <>
            <MultiSelectField
              id="subject-group-add"
              label="Add students"
              placeholder="Type a name, ID or section"
              emptyText="There are no more students of this class or semester to add."
              options={data.candidates.map((item) => ({
                value: item.enrollmentId,
                label: `${item.studentName} (${item.studentCode}) - ${item.sectionName}`,
              }))}
              selected={chosen}
              disabled={busy}
              onChange={(next) => {
                setChosen(next);
                setFieldError("");
              }}
            />
            {fieldError && (
              <p className="eds-field__error" role="alert">
                {fieldError}
              </p>
            )}
            <div className="app-inline-actions">
              <Button
                type="button"
                busy={busy && !removing}
                disabled={busy || data.candidates.length === 0}
                onClick={add}
              >
                Add to group
              </Button>
            </div>
            {removing && (
              <Notice tone="warning">
                <strong>Remove {removing.studentName} from this group?</strong>
                <p>You can add the student again later.</p>
                <span className="app-inline-actions">
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    disabled={busy}
                    onClick={() => setRemoving(null)}
                  >
                    Keep student
                  </Button>
                  <Button
                    type="button"
                    size="sm"
                    variant="danger"
                    busy={busy}
                    onClick={() =>
                      void change(
                        () => subjectGroupsApi.removeMember(tenantId, group.id, removing.memberId),
                        `${removing.studentName} was removed from the group.`,
                      )
                    }
                  >
                    Yes, remove
                  </Button>
                </span>
              </Notice>
            )}
            {data.members.length === 0 ? (
              <EmptyState
                title="No students yet"
                description="Choose students above and add them to the group."
              />
            ) : (
              <DataTable
                headers={["Student", "Student ID", "Section", "Actions"]}
                ariaLabel="Students in this group"
              >
                {data.members.map((member) => (
                  <tr key={member.memberId}>
                    <td>{member.studentName}</td>
                    <td>{member.studentCode}</td>
                    <td>{member.sectionName}</td>
                    <td>
                      <Button
                        type="button"
                        size="sm"
                        variant="secondary"
                        disabled={busy}
                        aria-label={`Remove ${member.studentName}`}
                        onClick={() => {
                          setError("");
                          setRemoving(member);
                        }}
                      >
                        Remove
                      </Button>
                    </td>
                  </tr>
                ))}
              </DataTable>
            )}
          </>
        )}
      </div>
    </Modal>
  );
}
export default SubjectGroupsStudents;
