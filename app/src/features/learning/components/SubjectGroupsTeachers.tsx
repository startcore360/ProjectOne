import { useCallback, useEffect, useState } from "react";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Modal,
  Notice,
  SelectField,
  SkeletonTable,
} from "../../../design-system/components";
import { feedback } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import {
  academicService,
  type SubjectAllocationItem,
} from "../../institution-admin/api/academicService";
import { staffService, type TeacherLookupItem } from "../../institution-admin/api/staffService";
import type { SubjectGroupItem } from "./SubjectGroupsApi";

type Props = {
  tenantId: string;
  group: SubjectGroupItem;
  onClose: () => void;
  onChanged: () => void;
};

export function SubjectGroupsTeachers({ tenantId, group, onClose, onChanged }: Props) {
  const [data, setData] = useState<{
    allocations: SubjectAllocationItem[];
    teachers: TeacherLookupItem[];
  } | null>(null);
  const [loadError, setLoadError] = useState("");
  const [teacherId, setTeacherId] = useState("");
  const [fieldError, setFieldError] = useState("");
  const [error, setError] = useState("");
  const [removing, setRemoving] = useState<SubjectAllocationItem | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(
    () =>
      Promise.all([
        academicService.listSubjectAllocations(tenantId, group.institutionId),
        staffService.teacherLookup(tenantId, group.institutionId, "SUBJECT_ALLOCATE"),
      ])
        .then(([allocations, teachers]) => {
          setData({
            allocations: allocations.filter(
              (item) => item.subjectGroupId === group.id && item.status === "ACTIVE",
            ),
            teachers,
          });
          setLoadError("");
        })
        .catch((cause: unknown) => setLoadError(getApiErrorMessage(cause))),
    [tenantId, group.id, group.institutionId],
  );
  useEffect(() => {
    void load();
  }, [load]);

  const nameOf = (staffAssignmentId: string) =>
    data?.teachers.find((item) => item.staffAssignmentId === staffAssignmentId)?.fullName ??
    "Teacher who is no longer active";

  const change = async (call: () => Promise<unknown>, message: string) => {
    setBusy(true);
    setError("");
    try {
      await call();
      setTeacherId("");
      feedback.success(message);
      onChanged();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    }
    await load();
    setBusy(false);
    setRemoving(null);
  };

  const give = () => {
    if (!teacherId) return setFieldError("Choose a teacher.");
    void change(
      () =>
        academicService.allocateSubject(tenantId, {
          institutionId: group.institutionId,
          courseOfferingId: group.courseOfferingId,
          subjectGroupId: group.id,
          staffAssignmentId: teacherId,
        }),
      `${nameOf(teacherId)} now teaches this group.`,
    );
  };

  const free = (data?.teachers ?? []).filter(
    (teacher) =>
      !data?.allocations.some((item) => item.staffAssignmentId === teacher.staffAssignmentId),
  );

  return (
    <Modal
      isOpen
      onClose={() => !busy && onClose()}
      title={`Teachers of ${group.groupName}`}
      description={`${group.subjectName} — ${group.className ?? ""} — ${group.academicSessionName}`}
      size="md"
    >
      <div className="app-form app-stack app-stack--sm">
        {loadError && (
          <ErrorState
            title="We could not load the teachers"
            message={loadError}
            action={
              <Button type="button" variant="secondary" onClick={() => void load()}>
                Try again
              </Button>
            }
          />
        )}
        {!data && !loadError && <SkeletonTable rows={2} columns={2} />}
        {error && (
          <Notice tone="danger" inline>
            {error}
          </Notice>
        )}
        {data && (
          <>
            <SelectField
              id="subject-group-teacher"
              label="Teacher"
              value={teacherId}
              disabled={busy || free.length === 0}
              error={fieldError || undefined}
              onChange={(event) => {
                setTeacherId(event.target.value);
                setFieldError("");
              }}
            >
              <option value="">
                {free.length === 0 ? "No other teacher to choose" : "Choose a teacher"}
              </option>
              {free.map((teacher) => (
                <option key={teacher.staffAssignmentId} value={teacher.staffAssignmentId}>
                  {teacher.fullName} · {teacher.designation}
                </option>
              ))}
            </SelectField>
            <div className="app-inline-actions">
              <Button
                type="button"
                busy={busy && !removing}
                disabled={busy || free.length === 0}
                onClick={give}
              >
                Give teacher
              </Button>
            </div>
            {removing && (
              <Notice tone="warning">
                <strong>Remove {nameOf(removing.staffAssignmentId)} from this group?</strong>
                <p>Past attendance and marks stay.</p>
                <span className="app-inline-actions">
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    disabled={busy}
                    onClick={() => setRemoving(null)}
                  >
                    Keep teacher
                  </Button>
                  <Button
                    type="button"
                    size="sm"
                    variant="danger"
                    busy={busy}
                    onClick={() =>
                      void change(
                        () =>
                          academicService.endSubjectAllocation(
                            tenantId,
                            removing.subjectAllocationId,
                          ),
                        "The teacher was removed from the group.",
                      )
                    }
                  >
                    Yes, remove
                  </Button>
                </span>
              </Notice>
            )}
            {data.allocations.length === 0 ? (
              <EmptyState title="No teacher yet" description="Choose a teacher above." />
            ) : (
              <DataTable headers={["Teacher", "Actions"]} ariaLabel="Teachers of this group">
                {data.allocations.map((item) => (
                  <tr key={item.subjectAllocationId}>
                    <td>{nameOf(item.staffAssignmentId)}</td>
                    <td>
                      <Button
                        type="button"
                        size="sm"
                        variant="secondary"
                        disabled={busy}
                        aria-label={`Remove teacher ${nameOf(item.staffAssignmentId)}`}
                        onClick={() => {
                          setError("");
                          setRemoving(item);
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
export default SubjectGroupsTeachers;
