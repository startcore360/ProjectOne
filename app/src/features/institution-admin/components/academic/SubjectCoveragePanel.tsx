import { useEffect, useState } from "react";
import {
  Badge,
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Panel,
} from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  academicService,
  type CoverageRow,
  type CoverageTeacher,
  type SubjectAllocationCoverage,
} from "../../api/academicService";
import { MAX_TEACHERS_PER_SUBJECT } from "./SubjectTeachersModal";


export interface SubjectCoveragePanelProps {
  tenantId: string;
  institutionId: string;
  /** Change it to load the list again, e.g. after a subject was allocated. */
  reloadKey?: number;
  /** A college calls the menu "Academic structure" and has no classes. */
  college?: boolean;
  /** Whether to offer the Assign button. The server still checks SUBJECT_ALLOCATE. */
  canAllocate: boolean;
  onAssign: (row: CoverageRow) => void;
  /** Open a cell's teachers for editing (add, change, remove). Falls back to onAssign. */
  onChangeTeacher?: (row: CoverageRow) => void;
}

// Only the name is shown: staff codes carry the school name ("DIATOZ-INSTITUTION-ST-26-0031") and crowd the grid.
// The code stays in the tooltip.
function teacherLabel(teacher: CoverageTeacher): string {
  return teacher.fullName || "Unknown teacher";
}

function TeacherCell({ teachers }: { teachers: CoverageTeacher[] }) {
  if (teachers.length === 0) return <span className="subject-coverage__none">—</span>;
  return (
    <span className="subject-coverage__teachers">
      {teachers.map((teacher) => (
        <span key={teacher.subjectAllocationId} title={teacher.staffCode ? `Staff code: ${teacher.staffCode}` : undefined}>
          {teacherLabel(teacher)}
          {!teacher.teacherActive && (
            <>
              {" "}
              <Badge tone="warning">No longer active</Badge>
            </>
          )}
        </span>
      ))}
    </span>
  );
}

type GridFilter = "gaps" | "all";
const cellKey = (sectionId: string, subjectId: string) => `${sectionId}|${subjectId}`;

/**
 * WHAT: who teaches each subject in each class section, as one grid: a row per section, a column per subject.
 * HOW: each cell lists the teacher(s), or "+ Add" when nobody teaches it yet; clicking a cell opens the subject's
 * teachers (SubjectTeachersModal: up to 3, asks before saving, removal ends the allocation and never deletes it).
 * A dash means that class does not learn the subject. The counts are the same "slots" the setup guide counts.
 * WHY: one row per subject per section was too long; schools think "this class, these subjects, these teachers".
 */
export function SubjectCoveragePanel({
  tenantId,
  institutionId,
  reloadKey = 0,
  college = false,
  canAllocate,
  onAssign,
  onChangeTeacher,
}: SubjectCoveragePanelProps) {
  const [retry, setRetry] = useState(0);
  const [filter, setFilter] = useState<GridFilter | null>(null);
  // Each request has a key; the list is "loading" until a result for the current key arrives.
  const requestKey = `${tenantId}|${institutionId}|${reloadKey}|${retry}`;
  const [result, setResult] = useState<{
    key: string;
    data: SubjectAllocationCoverage | null;
    error: string;
  } | null>(null);

  useEffect(() => {
    let active = true;
    academicService
      .getSubjectAllocationCoverage(tenantId, institutionId)
      .then((data) => {
        if (active) setResult({ key: requestKey, data, error: "" });
      })
      .catch((err: unknown) => {
        if (active) setResult({ key: requestKey, data: null, error: getApiErrorMessage(err) });
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, requestKey]);

  const loading = result?.key !== requestKey;
  const data = result?.data ?? null;
  const error = loading ? "" : (result?.error ?? "");

  if (error) {
    return (
      <ErrorState
        title="Could not load subject allocations"
        message={error}
        action={<Button variant="secondary" onClick={() => setRetry((n) => n + 1)}>Try again</Button>}
      />
    );
  }

  const rows = data?.rows ?? [];
  if (!loading && data && !data.academicSessionId) {
    return (
      <EmptyState
        title="No academic year yet"
        description="Add an academic year, classes and their subjects first. Then pick a teacher for each subject here."
        icon="calendar"
      />
    );
  }
  if (!loading && data && rows.length === 0 && data.otherAllocations.length === 0) {
    return (
      <EmptyState
        title="No subjects to staff yet"
        description={
          college
            ? "Add sections and subjects in Academic structure. Every subject in every section then appears here."
            : "Give each class its sections and subjects in Classes & structure. Every subject in every section then appears here."
        }
        icon="book"
      />
    );
  }

  // Rows: sections in the order the server sends them. Columns: subjects, by name.
  const sections: { id: string; label: string }[] = [];
  const subjects: { id: string; name: string }[] = [];
  const cells = new Map<string, CoverageRow>();
  for (const row of rows) {
    if (!sections.some((s) => s.id === row.sectionId))
      sections.push({ id: row.sectionId, label: `${row.className} · ${row.sectionName}` });
    if (!subjects.some((s) => s.id === row.subjectId)) subjects.push({ id: row.subjectId, name: row.subjectName });
    cells.set(cellKey(row.sectionId, row.subjectId), row);
  }
  subjects.sort((a, b) => a.name.localeCompare(b.name));
  const missing = rows.filter((row) => !row.assigned).length;
  const sectionsWithGaps = sections.filter((section) =>
    rows.some((row) => row.sectionId === section.id && !row.assigned),
  );
  const activeFilter: GridFilter = filter ?? (missing > 0 ? "gaps" : "all");
  const shownSections = activeFilter === "gaps" ? sectionsWithGaps : sections;
  const open = (row: CoverageRow) => (onChangeTeacher ?? onAssign)(row);

  return (
    <>
      <Panel
        title="Teacher for each subject"
        description={
          loading || !data
            ? "Loading…"
            : `${data.sessionLabel ?? "Current year"}: ${data.slotsFilled} of ${data.slotsNeeded} filled.` +
              (missing > 0 ? ` ${missing} still need a teacher.` : " Every subject has a teacher.") +
              (canAllocate ? " Click a cell to change its teachers." : "")
        }
        action={
          <div className="app-filter-tabs" role="group" aria-label="Choose which sections to show">
            {(
              [
                ["gaps", "Sections with gaps", sectionsWithGaps.length],
                ["all", "All sections", sections.length],
              ] as [GridFilter, string, number][]
            ).map(([id, label, count]) => (
              <button
                key={id}
                type="button"
                className={`app-filter-tab${activeFilter === id ? " app-filter-tab--active" : ""}`}
                aria-pressed={activeFilter === id}
                disabled={loading}
                onClick={() => setFilter(id)}
              >
                {label} ({loading ? "…" : count})
              </button>
            ))}
          </div>
        }
      >
        <DataTable
          key={activeFilter}
          headers={["Class · Section", ...subjects.map((subject) => subject.name)]}
          ariaLabel="Teacher for each subject"
          loading={loading}
          pagination={false}
          mobileCards={false}
          empty={!loading && shownSections.length === 0}
          emptyMessage={activeFilter === "gaps" ? "Every subject has a teacher." : "No sections yet."}
        >
          {shownSections.map((section) => (
            <tr key={section.id}>
              <td>
                <strong>{section.label}</strong>
              </td>
              {subjects.map((subject) => {
                const row = cells.get(cellKey(section.id, subject.id));
                if (!row)
                  return (
                    <td key={subject.id}>
                      <span className="subject-coverage__none" title="This class does not learn this subject">
                        —
                      </span>
                    </td>
                  );
                const where = `${subject.name} in ${section.label}`;
                const tooMany = row.teachers.length > MAX_TEACHERS_PER_SUBJECT;
                return (
                  <td key={subject.id}>
                    {row.teachers.length === 0 ? (
                      canAllocate ? (
                        <Button size="sm" variant="secondary" onClick={() => open(row)} aria-label={`Add a teacher for ${where}`}>
                          + Add
                        </Button>
                      ) : (
                        <Badge tone="warning">No teacher</Badge>
                      )
                    ) : (
                      <span className="subject-coverage__cell">
                        {canAllocate ? (
                          <button
                            type="button"
                            className="subject-coverage__cell-button"
                            onClick={() => open(row)}
                            aria-label={`Change the teachers for ${where}: ${row.teachers.map((t) => teacherLabel(t)).join(", ")}`}
                          >
                            <TeacherCell teachers={row.teachers} />
                            <svg className="subject-coverage__edit" viewBox="0 0 24 24" aria-hidden="true">
                              <path d="M4 20h4L19 9l-4-4L4 16v4zM14 6l4 4" />
                            </svg>
                          </button>
                        ) : (
                          <TeacherCell teachers={row.teachers} />
                        )}
                        {tooMany && <Badge tone="danger">Over {MAX_TEACHERS_PER_SUBJECT}</Badge>}
                      </span>
                    )}
                  </td>
                );
              })}
            </tr>
          ))}
        </DataTable>
      </Panel>
      {!loading && data && data.otherAllocations.length > 0 && (
        <Panel
          title="Other allocations"
          description="Subjects given to a whole class, an elective group or a semester, not to one section."
        >
          <DataTable
            headers={["Subject", "Class / group", "Teacher"]}
            ariaLabel="Other subject allocations"
          >
            {data.otherAllocations.map((item) => (
              <tr key={item.subjectAllocationId}>
                <td>{item.subjectName ?? "—"}</td>
                <td>
                  {item.sectionName
                    ? [item.className, item.sectionName].filter(Boolean).join(" · ")
                    : item.subjectGroupId
                      ? "Elective group"
                      : (item.className ?? "All sections")}
                </td>
                <td>
                  <TeacherCell teachers={[item.teacher]} />
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
    </>
  );
}

export default SubjectCoveragePanel;
