import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Form,
  Modal,
  Notice,
  PermissionDeniedState,
  TextField,
} from "../../../../design-system/components";
import { PersonPicker } from "../../../../components/common/PersonPicker";
import { feedback, useConfirm } from "../../../../hooks";
import {
  getApiErrorMessage,
  getPermissionDenialDetails,
} from "../../../../services/apiHelper";
import { useTenantAccess } from "../../../profile/hooks/useTenantAccess";
import { institutionService, type SectionItem, type SemesterItem } from "../../api/institutionService";
import { setupService } from "../../api/setupService";
import { staffService, type TeacherLookupItem } from "../../api/staffService";
import { NoDepartmentFaculty } from "./NoDepartmentFaculty";

type Props = {
  tenantId: string;
  institutionId: string;
  semesters: SemesterItem[];
  /** Department of the chosen program: its faculty can be mentors. */
  departmentId: string;
  readOnly: boolean;
};

type Editing = { semester: SemesterItem; section: SectionItem | null };

/** College only: the sections of each semester, with their mentors. */
export function SemesterSections({ tenantId, institutionId, semesters, departmentId, readOnly }: Props) {
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [sessionId, setSessionId] = useState("");
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [editing, setEditing] = useState<Editing | null>(null);
  const [mentorFor, setMentorFor] = useState<SectionItem | null>(null);
  const { confirm, dialog } = useConfirm();
  const { can, permissions } = useTenantAccess();
  // Hidden only when the permissions are known and do not include it; the server enforces either way.
  const mayAssignMentor = !permissions || can("MENTOR_ASSIGN");

  const load = useCallback(async () => {
    try {
      const [rows, sessions] = await Promise.all([
        institutionService.listSections(tenantId, institutionId),
        institutionService.listAcademicSessions(tenantId, institutionId),
      ]);
      setSections(rows);
      setSessionId(
        (sessions.find((item) => item.status === "ACTIVE") ?? sessions[0])?.academicSessionId ?? "",
      );
      setLoadError(null);
    } catch (cause) {
      setLoadError(cause);
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId]);

  useEffect(() => {
    void (async () => {
      await load();
    })();
  }, [load]);

  const archive = async (section: SectionItem) => {
    const ok = await confirm({
      title: `Archive section ${section.sectionName}?`,
      message:
        "It will no longer be used for new students, timetables or teachers. It is kept in the records and is not deleted.",
      confirmLabel: "Archive section",
    });
    if (!ok) return;
    try {
      await institutionService.archiveSection(
        tenantId,
        institutionId,
        section.sectionId,
        section.rowVersion ?? 0,
      );
      feedback.success(`Section ${section.sectionName} was archived.`);
      await load();
    } catch (cause) {
      feedback.error(cause);
    }
  };

  if (loading) {
    return (
      <DataTable
        headers={["Section", "Capacity", "Mentor"]}
        loading
        loadingLabel="Loading sections"
        loadingRows={2}
      />
    );
  }
  if (loadError) {
    const denied = getPermissionDenialDetails(loadError);
    if (denied) return <PermissionDeniedState details={denied} />;
    return (
      <ErrorState
        title="Sections could not be loaded"
        message={getApiErrorMessage(loadError)}
        action={
          <Button
            type="button"
            variant="secondary"
            onClick={() => {
              setLoading(true);
              void load();
            }}
          >
            Try again
          </Button>
        }
      />
    );
  }

  return (
    <div className="app-stack">
      {!readOnly && !sessionId && (
        <Notice tone="warning">
          Sections belong to an academic year, and none exists yet.{" "}
          <Link to="/calendar?tab=years">Create academic year</Link>
        </Notice>
      )}
      {semesters.map((semester) => {
        const rows = sections.filter(
          (item) => item.semesterId === semester.semesterId && item.status === "ACTIVE",
        );
        const headingId = `sections-${semester.semesterId}`;
        return (
          <section key={semester.semesterId} className="app-stack" aria-labelledby={headingId}>
            <div className="app-list-row">
              <h3 id={headingId}>Sections · {semester.label}</h3>
              {!readOnly && (
                <Button
                  type="button"
                  size="sm"
                  variant="secondary"
                  disabled={!sessionId}
                  aria-label={`Add section to ${semester.label}`}
                  onClick={() => setEditing({ semester, section: null })}
                >
                  Add section
                </Button>
              )}
            </div>
            {rows.length === 0 ? (
              <EmptyState
                title="No sections yet"
                description={`Split ${semester.label} into sections, such as A and B.`}
              />
            ) : (
              <DataTable
                headers={["Section", "Capacity", "Mentor", ...(!readOnly ? ["Actions"] : [])]}
                ariaLabel={`Sections of ${semester.label}`}
              >
                {rows.map((section) => {
                  const hasMentor = Boolean(section.mentorStaffAssignmentId || section.mentorName);
                  return (
                    <tr key={section.sectionId}>
                      <td>{section.sectionName}</td>
                      <td>{section.capacity ?? "Not set"}</td>
                      <td>{hasMentor ? section.mentorName || "Assigned" : "No mentor yet"}</td>
                      {!readOnly && (
                        <td>
                          <div className="app-inline-actions">
                            <Button
                              type="button"
                              size="sm"
                              variant="secondary"
                              disabled={!section.rowVersion}
                              onClick={() => setEditing({ semester, section })}
                            >
                              Edit
                            </Button>
                            {mayAssignMentor && (
                              <Button
                                type="button"
                                size="sm"
                                variant="secondary"
                                disabled={!section.rowVersion}
                                onClick={() => setMentorFor(section)}
                              >
                                {hasMentor ? "Change mentor" : "Assign mentor"}
                              </Button>
                            )}
                            <Button
                              type="button"
                              size="sm"
                              variant="danger"
                              disabled={!section.rowVersion}
                              onClick={() => void archive(section)}
                            >
                              Archive
                            </Button>
                          </div>
                        </td>
                      )}
                    </tr>
                  );
                })}
              </DataTable>
            )}
          </section>
        );
      })}
      {dialog}
      {editing && (
        <SectionDialog
          tenantId={tenantId}
          institutionId={institutionId}
          sessionId={sessionId}
          {...editing}
          onClose={() => setEditing(null)}
          onSaved={async (message) => {
            setEditing(null);
            feedback.success(message);
            await load();
          }}
        />
      )}
      {mentorFor && (
        <MentorDialog
          tenantId={tenantId}
          institutionId={institutionId}
          departmentId={departmentId}
          section={mentorFor}
          onClose={() => setMentorFor(null)}
          onSaved={async () => {
            setMentorFor(null);
            feedback.success("Mentor saved.");
            await load();
          }}
        />
      )}
    </div>
  );
}

function SectionDialog({
  tenantId,
  institutionId,
  sessionId,
  semester,
  section,
  onClose,
  onSaved,
}: Editing & {
  tenantId: string;
  institutionId: string;
  sessionId: string;
  onClose: () => void;
  onSaved: (message: string) => Promise<void>;
}) {
  const [name, setName] = useState(section?.sectionName ?? "");
  const [capacity, setCapacity] = useState(section?.capacity != null ? String(section.capacity) : "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const sectionName = name.trim();
    const size = capacity.trim() ? Number(capacity) : undefined;
    if (!sectionName || sectionName.length > 20) {
      setError("Enter a section name of 1 to 20 characters.");
      return;
    }
    if (size !== undefined && (!Number.isInteger(size) || size < 1 || size > 10000)) {
      setError("Capacity must be a whole number between 1 and 10,000.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      if (section) {
        await institutionService.updateSection(
          tenantId,
          institutionId,
          section.sectionId,
          section.rowVersion ?? 0,
          {
            academicSessionId: section.academicSessionId,
            classId: section.classId,
            semesterId: section.semesterId,
            sectionName,
            capacity: size,
          },
        );
      } else {
        await institutionService.createSection(tenantId, institutionId, {
          academicSessionId: sessionId,
          semesterId: semester.semesterId,
          sectionName,
          capacity: size,
        });
      }
      await onSaved(
        section ? `Section ${sectionName} was saved.` : `Section ${sectionName} was added.`,
      );
    } catch (cause) {
      setError(getApiErrorMessage(cause));
      setBusy(false);
    }
  };

  return (
    <Modal
      isOpen
      onClose={() => {
        if (!busy) onClose();
      }}
      title={section ? `Edit section ${section.sectionName}` : `Add section — ${semester.label}`}
      titleId="semester-section-dialog-title"
      description="Students of this semester are taught and marked by section."
      size="sm"
    >
      <Form onSubmit={submit}>
        {error && <Notice tone="danger">{error}</Notice>}
        <TextField
          id="semester-section-name"
          label="Section name"
          required
          maxLength={20}
          value={name}
          onChange={(event) => setName(event.target.value)}
        />
        <TextField
          id="semester-section-capacity"
          label="Capacity"
          type="number"
          min={1}
          max={10000}
          step={1}
          value={capacity}
          onChange={(event) => setCapacity(event.target.value)}
        />
        <div className="app-inline-actions">
          <Button type="button" variant="secondary" disabled={busy} onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" busy={busy}>
            {section ? "Save changes" : "Save section"}
          </Button>
        </div>
      </Form>
    </Modal>
  );
}

function MentorDialog({
  tenantId,
  institutionId,
  departmentId,
  section,
  onClose,
  onSaved,
}: {
  tenantId: string;
  institutionId: string;
  departmentId: string;
  section: SectionItem;
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  /** null while loading. */
  const [teachers, setTeachers] = useState<TeacherLookupItem[] | null>(null);
  const [staffAssignmentId, setStaffAssignmentId] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    staffService
      .teacherLookup(tenantId, institutionId, "MENTOR_ASSIGN", departmentId)
      .then((rows) => {
        if (active) setTeachers(rows);
      })
      .catch((cause) => {
        if (!active) return;
        setError(getApiErrorMessage(cause));
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, departmentId]);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!staffAssignmentId) return;
    setBusy(true);
    setError("");
    try {
      await setupService.assignMentor(
        tenantId,
        section.sectionId,
        staffAssignmentId,
        section.rowVersion ?? 0,
      );
      await onSaved();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
      setBusy(false);
    }
  };

  const action = section.mentorStaffAssignmentId || section.mentorName ? "Change" : "Assign";

  return (
    <Modal
      isOpen
      onClose={() => {
        if (!busy) onClose();
      }}
      title={`${action} mentor — Section ${section.sectionName}`}
      titleId="semester-mentor-dialog-title"
      description="Choose a faculty member of this program's department."
      size="sm"
    >
      <Form onSubmit={submit}>
        {teachers === null && !error && <p role="status">Loading faculty…</p>}
        {teachers?.length === 0 && <NoDepartmentFaculty />}
        {teachers && teachers.length > 0 && (
          <PersonPicker
            label="Mentor"
            value={staffAssignmentId}
            options={teachers.map((teacher) => ({
              id: teacher.staffAssignmentId,
              name: teacher.fullName,
              designation: teacher.designation,
              department: teacher.departmentName ?? undefined,
            }))}
            onChange={setStaffAssignmentId}
          />
        )}
        {error && <Notice tone="danger">{error}</Notice>}
        <div className="app-inline-actions">
          <Button type="button" variant="secondary" disabled={busy} onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" busy={busy} disabled={!staffAssignmentId}>
            Save mentor
          </Button>
        </div>
      </Form>
    </Modal>
  );
}
