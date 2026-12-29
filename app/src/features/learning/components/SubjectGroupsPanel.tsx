import { useCallback, useEffect, useState } from "react";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Panel,
  PermissionDeniedState,
  SkeletonTable,
  StatusBadge,
} from "../../../design-system/components";
import { feedback, useConfirm } from "../../../hooks";
import {
  getApiErrorMessage,
  getPermissionDenialDetails,
  type PermissionDenialDetails,
} from "../../../services/apiHelper";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { subjectGroupsApi, type SubjectGroupItem } from "./SubjectGroupsApi";
import { SubjectGroupsForm } from "./SubjectGroupsForm";
import { SubjectGroupsStudents } from "./SubjectGroupsStudents";
import { SubjectGroupsTeachers } from "./SubjectGroupsTeachers";

type Props = {
  tenantId: string;
  institutionId: string;
  /** Support inspection: nothing can be changed. */
  readOnly?: boolean;
};

type Open =
  { kind: "create" } | { kind: "rename" | "students" | "teachers"; group: SubjectGroupItem };

export function SubjectGroupsPanel({ tenantId, institutionId, readOnly = false }: Props) {
  const { can } = useTenantAccess();
  const canManage = !readOnly && can("STRUCTURE_MANAGE");
  const canAllocate = !readOnly && can("SUBJECT_ALLOCATE");
  const { confirm, dialog } = useConfirm();
  const [groups, setGroups] = useState<SubjectGroupItem[] | null>(null);
  const [loadError, setLoadError] = useState("");
  const [denied, setDenied] = useState<PermissionDenialDetails | null>(null);
  const [open, setOpen] = useState<Open | null>(null);
  const [savingId, setSavingId] = useState("");

  const load = useCallback(
    () =>
      subjectGroupsApi
        .list(tenantId, institutionId)
        .then((rows) => {
          setGroups(rows);
          setLoadError("");
          setDenied(null);
        })
        .catch((cause: unknown) => {
          setDenied(getPermissionDenialDetails(cause));
          setLoadError(getApiErrorMessage(cause));
        }),
    [tenantId, institutionId],
  );
  useEffect(() => {
    void load();
  }, [load]);

  const setStatus = async (group: SubjectGroupItem, status: SubjectGroupItem["status"]) => {
    if (
      status === "ARCHIVED" &&
      !(await confirm({
        title: `Archive ${group.groupName}?`,
        message: "The group is kept with its history. You can bring it back later.",
        confirmLabel: "Archive group",
      }))
    )
      return;
    setSavingId(group.id);
    try {
      await subjectGroupsApi.update(tenantId, group, { status });
      feedback.success(
        status === "ARCHIVED"
          ? `"${group.groupName}" was archived.`
          : `"${group.groupName}" is back.`,
      );
    } catch (cause) {
      feedback.error(getApiErrorMessage(cause));
    }
    await load();
    setSavingId("");
  };

  const close = () => setOpen(null);
  const showActions = canManage || canAllocate;

  return (
    <Panel
      title="Subject groups"
      description="Students of several sections who take one subject together."
      className="app-structure-data-panel"
      action={
        canManage && !denied ? (
          <Button type="button" size="sm" onClick={() => setOpen({ kind: "create" })}>
            New group
          </Button>
        ) : undefined
      }
    >
      {denied ? (
        <PermissionDeniedState details={denied} />
      ) : loadError ? (
        <ErrorState
          title="We could not load the subject groups"
          message={loadError}
          action={
            <Button type="button" variant="secondary" onClick={() => void load()}>
              Try again
            </Button>
          }
        />
      ) : groups === null ? (
        <SkeletonTable rows={4} columns={6} />
      ) : groups.length === 0 ? (
        <EmptyState
          title="No subject groups yet"
          description={
            canManage
              ? "Use New group to make one, for example for a language or an elective."
              : "No group has been made for this institution."
          }
        />
      ) : (
        <DataTable
          headers={[
            "Group",
            "Subject",
            "Class or semester",
            "Year",
            "Students",
            "Teachers",
            "Status",
            ...(showActions ? ["Actions"] : []),
          ]}
          ariaLabel="Subject groups"
        >
          {groups.map((group) => {
            const active = group.status === "ACTIVE";
            const busy = savingId === group.id;
            return (
              <tr key={group.id}>
                <td>{group.groupName}</td>
                <td>{group.subjectName}</td>
                <td>{group.className || "—"}</td>
                <td>{group.academicSessionName}</td>
                <td>{group.memberCount}</td>
                <td>{group.teachers || "No teacher yet"}</td>
                <td>
                  <StatusBadge value={group.status} />
                </td>
                {showActions && (
                  <td>
                    <div className="app-inline-actions">
                      {active && canManage && (
                        <Button
                          type="button"
                          size="sm"
                          variant="secondary"
                          aria-label={`Students of ${group.groupName}`}
                          onClick={() => setOpen({ kind: "students", group })}
                        >
                          Students
                        </Button>
                      )}
                      {active && canAllocate && (
                        <Button
                          type="button"
                          size="sm"
                          variant="secondary"
                          aria-label={`Teachers of ${group.groupName}`}
                          onClick={() => setOpen({ kind: "teachers", group })}
                        >
                          Teachers
                        </Button>
                      )}
                      {active && canManage && (
                        <>
                          <Button
                            type="button"
                            size="sm"
                            variant="secondary"
                            aria-label={`Rename ${group.groupName}`}
                            onClick={() => setOpen({ kind: "rename", group })}
                          >
                            Rename
                          </Button>
                          <Button
                            type="button"
                            size="sm"
                            variant="secondary"
                            aria-label={`Archive ${group.groupName}`}
                            busy={busy}
                            onClick={() => void setStatus(group, "ARCHIVED")}
                          >
                            Archive
                          </Button>
                        </>
                      )}
                      {!active && canManage && (
                        <Button
                          type="button"
                          size="sm"
                          variant="secondary"
                          aria-label={`Bring back ${group.groupName}`}
                          busy={busy}
                          onClick={() => void setStatus(group, "ACTIVE")}
                        >
                          Bring back
                        </Button>
                      )}
                    </div>
                  </td>
                )}
              </tr>
            );
          })}
        </DataTable>
      )}
      {dialog}
      {(open?.kind === "create" || open?.kind === "rename") && (
        <SubjectGroupsForm
          tenantId={tenantId}
          institutionId={institutionId}
          group={open.kind === "rename" ? open.group : undefined}
          onClose={close}
          onStale={() => void load()}
          onSaved={(message) => {
            close();
            feedback.success(message);
            void load();
          }}
        />
      )}
      {open?.kind === "students" && (
        <SubjectGroupsStudents
          tenantId={tenantId}
          group={open.group}
          onClose={close}
          onChanged={() => void load()}
        />
      )}
      {open?.kind === "teachers" && (
        <SubjectGroupsTeachers
          tenantId={tenantId}
          group={open.group}
          onClose={close}
          onChanged={() => void load()}
        />
      )}
    </Panel>
  );
}
export default SubjectGroupsPanel;
