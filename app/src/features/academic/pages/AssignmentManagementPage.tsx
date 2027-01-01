import { useCallback, useEffect, useRef, useState } from "react";
import { formatDateTime } from "../../../utils/dateUtils";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useAppSelector } from "../../../store/hooks";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import {
  Form,
  Button,
  CheckboxField,
  DataTable,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  StatusBadge,
  TextAreaField,
  TextField,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAcademicLookups } from "../hooks/useAcademicLookups";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { HomeworkMarkingModal } from "../components/HomeworkMarkingModal";

type Assignment = {
  assignment_id: string;
  title: string;
  max_marks: number;
  due_at: string;
  status: string;
  section_id: string;
};

/** What the server lets the caller set work for. ownOnly: a teacher, limited to what they teach (TPA-27). */
type Choices = {
  institutionId: string;
  ownOnly: boolean;
  failed?: boolean;
  items: { sectionId: string; courseOfferingId: string; sectionName: string; subjectName: string }[];
};

export default function AssignmentManagementPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const { institutions } = useInstitutions(tenantId);
  const { can, permissions } = useTenantAccess();
  // Known to be refused: no form and no publish buttons. While rights are still loading the server decides.
  const viewOnly = Boolean(permissions) && !can("ASSIGNMENT_CREATE");
  const [description, setDescription] = useState("");
  const [marking, setMarking] = useState<Assignment | null>(null);
  const [rows, setRows] = useState<Assignment[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [institutionId, setInstitutionId] = useState("");
  const [sectionId, setSectionId] = useState("");
  const [courseOfferingId, setCourseOfferingId] = useState("");
  const [title, setTitle] = useState("");
  const [maxMarks, setMaxMarks] = useState("100");
  const [dueAt, setDueAt] = useState("");
  const [allowLate, setAllowLate] = useState(false);
  const [penalty, setPenalty] = useState("0");
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);
  const [actingId, setActingId] = useState("");
  const loadRef = useRef(0);
  const {
    loading: listsLoading,
    sectionOptions: allSections,
    offeringOptions,
    sectionNameById,
  } = useAcademicLookups(tenantId, institutionId, ["sections", "offerings"]);

  const [loadedChoices, setChoices] = useState<Choices | null>(null);
  const choices = loadedChoices?.institutionId === institutionId ? loadedChoices : null;
  useEffect(() => {
    if (!tenantId || !institutionId || viewOnly) return undefined;
    let active = true;
    api
      .get<Choices>(`/api/tenants/${tenantId}/academic/assignments/choices`, { params: { institutionId } })
      .then(({ data }) => {
        if (active) setChoices({ ...data, institutionId });
      })
      .catch(() => {
        if (active) setChoices({ institutionId, ownOnly: false, failed: true, items: [] });
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, viewOnly]);
  const lookupsLoading = listsLoading || (Boolean(institutionId) && !choices);
  const taught = choices?.ownOnly ? choices.items : null;
  const sectionOptions = taught
    ? [...new Map(taught.map((item) => [item.sectionId, item.sectionName]))].map(([id, label]) => ({ id, label, classId: null }))
    : allSections;

  // Only subjects of the chosen section's class can be set (QA-070); the database refuses any other pair.
  const sectionClassId = sectionOptions.find((item) => item.id === sectionId)?.classId;
  const visibleOfferings = taught
    ? taught
        .filter((item) => item.sectionId === sectionId)
        .map((item) => ({ id: item.courseOfferingId, label: item.subjectName }))
    : sectionId
      ? offeringOptions.filter((item) => item.classId === sectionClassId)
      : offeringOptions;
  const noSubjectTaught = taught?.length === 0;

  // Homework status is for school classes. College students hand their work in online.
  const collegeInstitution = institutions.find((item) => item.institutionId === institutionId)?.institutionType === "COLLEGE";
  function canMark(row: Assignment) {
    if (!can("HOMEWORK_STATUS_MARK") || (row.status !== "PUBLISHED" && row.status !== "CLOSED")) return false;
    const section = allSections.find((item) => item.id === row.section_id);
    return section ? Boolean(section.classId) : !collegeInstitution;
  }

  const load = useCallback(async () => {
    if (!tenantId) return;
    // The server checks the permission at the institution, so wait until one is chosen (QA-060).
    if (!institutionId) {
      setRows([]);
      setLoading(false);
      return;
    }
    const requestId = ++loadRef.current;
    setLoading(true);
    setLoadError("");
    try {
      const response = await api.get<Assignment[]>(`/api/tenants/${tenantId}/academic/assignments`, {
        params: { institutionId },
      });
      if (requestId === loadRef.current) setRows(response.data);
    } catch (error) {
      if (requestId === loadRef.current) setLoadError(getApiErrorMessage(error));
    } finally {
      if (requestId === loadRef.current) setLoading(false);
    }
  }, [tenantId, institutionId]);
  useEffect(() => {
    void load();
  }, [load]);

  const dueInPast = dueAt !== "" && new Date(dueAt).getTime() < Date.now();
  const maxMarksInvalid = !(Number(maxMarks) > 0);
  const penaltyInvalid = Number(penalty) < 0 || Number(penalty) > 100;
  const disabledReason = !institutionId
    ? "Choose an institution first."
    : !sectionId
      ? "Choose a section."
      : !courseOfferingId
        ? "Choose a subject."
        : maxMarksInvalid
          ? "Maximum marks must be more than 0."
          : penaltyInvalid
            ? "The late penalty must be between 0 and 100."
            : dueInPast
              ? "Choose a later due date."
              : "";

  async function create(event: FormEvent) {
    event.preventDefault();
    if (!tenantId || disabledReason) return;
    setBusy(true);
    setFormError("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/assignments`, {
        institutionId,
        sectionId,
        courseOfferingId,
        title,
        ...(description.trim() ? { description: description.trim() } : {}),
        maxMarks: Number(maxMarks),
        dueAt: new Date(dueAt).toISOString(),
        allowLateSubmission: allowLate,
        latePenaltyPercentPerDay: Number(penalty),
        rubricJson: JSON.stringify([{ criterion: "Overall", weight: 100 }]),
      });
      setTitle("");
      setDescription("");
      toast.success("Assignment saved as a draft. Publish it when you are ready.");
      await load();
    } catch (error) {
      setFormError(toast.formError(error, "The assignment could not be saved."));
    } finally {
      setBusy(false);
    }
  }

  async function changeStatus(row: Assignment, action: "publication" | "closure") {
    if (!tenantId) return;
    const publishing = action === "publication";
    const ok = await confirm({
      title: publishing ? "Publish this assignment?" : "Close this assignment?",
      message: publishing
        ? `"${row.title}" will be visible to students and parents from now on.`
        : `Students will no longer be able to submit "${row.title}".`,
      confirmLabel: publishing ? "Publish" : "Close assignment",
      confirmTone: publishing ? "primary" : "danger",
    });
    if (!ok) return;
    setActingId(row.assignment_id);
    try {
      await api.post(
        `/api/tenants/${tenantId}/academic/assignments/${row.assignment_id}/${action}`,
      );
      toast.success(
        publishing
          ? "Assignment published."
          : "Assignment closed. Submissions are no longer accepted.",
      );
      await load();
    } catch (error) {
      toast.error(error, {
        title: publishing ? "Could not publish the assignment" : "Could not close the assignment",
      });
    } finally {
      setActingId("");
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Assignments & homework"
        description={
          viewOnly
            ? "See the assignments and homework set for classes. Teachers create them."
            : "Create assignments and homework for your classes, keep track of due dates, and review what students have submitted."
        }
      />
      <InstitutionPicker
        id="assignment-institution"
        institutions={institutions}
        value={institutionId}
        onChange={(next) => {
          setInstitutionId(next);
          setSectionId("");
          setCourseOfferingId("");
        }}
      />
      <Panel
        title={viewOnly ? "Assignments" : "Your assignments"}
        description={viewOnly ? undefined : "Publish a draft to open it to students, or close it to stop new submissions."}
      >
        {loadError ? (
          <ErrorState
            title="Assignments could not be loaded"
            message={loadError}
            action={
              <Button variant="secondary" onClick={() => void load()}>
                Try again
              </Button>
            }
          />
        ) : (
          <DataTable
            headers={["Title", "Section", "Maximum", "Due", "Status", "Actions"]}
            loading={loading}
            loadingLabel="Loading assignments"
            empty={rows.length === 0}
            emptyMessage={viewOnly ? "No assignments yet." : "No assignments yet. Use New assignment below to start."}
          >
            {rows.map((row) => (
              <tr key={row.assignment_id}>
                <td>{row.title}</td>
                <td>{sectionNameById.get(row.section_id) ??
                  taught?.find((item) => item.sectionId === row.section_id)?.sectionName ??
                  "Section"}</td>
                <td>{row.max_marks}</td>
                <td>{formatDateTime(row.due_at)}</td>
                <td>
                  <StatusBadge status={row.status} />
                </td>
                <td>
                  <div className="app-inline-actions">
                    {!viewOnly && row.status === "DRAFT" && (
                      <Button
                        size="sm"
                        variant="secondary"
                        busy={actingId === row.assignment_id}
                        disabled={Boolean(actingId)}
                        onClick={() => void changeStatus(row, "publication")}
                      >
                        Publish
                      </Button>
                    )}
                    {!viewOnly && row.status === "PUBLISHED" && (
                      <Button
                        size="sm"
                        variant="secondary"
                        busy={actingId === row.assignment_id}
                        disabled={Boolean(actingId)}
                        onClick={() => void changeStatus(row, "closure")}
                      >
                        Close
                      </Button>
                    )}
                    {canMark(row) && (
                      <Button size="sm" variant="secondary" onClick={() => setMarking(row)}>
                        Mark homework
                      </Button>
                    )}
                  </div>
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
      {!viewOnly && (
        <Panel
          title="New assignment"
          description="Save it as a draft first. Students see it only after you publish it."
        >
          <Form onSubmit={create} className="app-form" noValidate>
            {formError && (
              <Notice tone="danger" onDismiss={() => setFormError("")}>
                {formError}
              </Notice>
            )}
            {noSubjectTaught && (
              <Notice tone="info">
                You do not teach a subject yet, so there is nothing to set work for. Ask your Admin to give you a subject
                for your class.
              </Notice>
            )}
            {choices?.failed && (
              <Notice tone="danger">Your subjects could not be loaded. Refresh the page and try again.</Notice>
            )}
            <div className="app-form-grid">
                <SelectField
                id="assignment-section"
                label="Section"
                required
                value={sectionId}
                disabled={!institutionId || lookupsLoading}
                onChange={(e) => {
                  setSectionId(e.target.value);
                  setCourseOfferingId("");
                }}
                hint={
                  institutionId && !lookupsLoading && !taught && sectionOptions.length === 0
                    ? "No sections yet. Create one under Academic structure."
                    : undefined
                }
              >
                <option value="">{lookupsLoading ? "Loading sections…" : "Choose a section"}</option>
                {sectionOptions.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.label}
                  </option>
                ))}
              </SelectField>
              <SelectField
                id="assignment-subject"
                label="Subject"
                required
                value={courseOfferingId}
                disabled={!institutionId || lookupsLoading}
                onChange={(e) => setCourseOfferingId(e.target.value)}
                hint={
                  institutionId && !lookupsLoading && !taught && visibleOfferings.length === 0
                    ? "No subjects are taught yet. Add one under Academic structure."
                    : undefined
                }
              >
                <option value="">{lookupsLoading ? "Loading subjects…" : "Choose a subject"}</option>
                {visibleOfferings.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.label}
                  </option>
                ))}
              </SelectField>
              <TextField
                id="assignment-title"
                label="Assignment title"
                required
                maxLength={200}
                value={title}
                onChange={(e) => setTitle(e.target.value)}
              />
              <TextAreaField
                id="assignment-description"
                label="Instructions (optional)"
                maxLength={2000}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
              />
              <TextField
                id="assignment-max"
                label="Maximum marks"
                type="number"
                min="0.01"
                step="0.01"
                required
                value={maxMarks}
                error={maxMarksInvalid ? "Enter a number above 0." : undefined}
                onChange={(e) => setMaxMarks(e.target.value)}
              />
              <TextField
                id="assignment-due"
                label="Due date and time"
                type="datetime-local"
                required
                value={dueAt}
                error={dueInPast ? "This time has already passed. Choose a later date and time." : undefined}
                onChange={(e) => setDueAt(e.target.value)}
              />
              <CheckboxField
                id="assignment-late"
                label="Allow late submissions"
                checked={allowLate}
                onChange={(e) => setAllowLate(e.target.checked)}
              />
              <TextField
                id="assignment-penalty"
                label="Late penalty (% of maximum marks per day)"
                type="number"
                min="0"
                max="100"
                step="0.01"
                value={penalty}
                error={penaltyInvalid ? "Enter a number from 0 to 100." : undefined}
                onChange={(e) => setPenalty(e.target.value)}
              />
            </div>
            <div className="app-inline-actions timetable-form-actions">
              {disabledReason && (
                <span className="app-hint" role="status">
                  {disabledReason}
                </span>
              )}
              <Button
                type="submit"
                busy={busy}
                disabled={busy || Boolean(disabledReason) || !title.trim() || !dueAt}
              >
                Save assignment draft
              </Button>
            </div>
          </Form>
        </Panel>
      )}
      {marking && tenantId && (
        <HomeworkMarkingModal
          tenantId={tenantId}
          assignmentId={marking.assignment_id}
          title={marking.title}
          onClose={() => setMarking(null)}
        />
      )}
      {dialog}
    </div>
  );
}
