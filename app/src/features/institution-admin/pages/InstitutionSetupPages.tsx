import { ExamPatternsPanel } from "../../academic/components/ExamPatternsPanel";
import { ExamRulesPanel } from "../../academic/components/ExamRulesPanel";
import { useCallback, useEffect, useEffectEvent, useRef, useState, type FormEvent } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import axios from "axios";
import { setupService } from "../api/setupService";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useSupportSession } from "../../support/useSupportSession";
import { PersonPicker } from "../../../components/common/PersonPicker";
import { SectionPicker } from "../../../components/common/SectionPicker";
import { staffService, type TeacherLookupItem } from "../api/staffService";
import { SubjectGroupsPanel } from "../../learning/components/SubjectGroupsPanel";
import { feedback, useConfirm, useFormErrors, useInstitutions } from "../../../hooks";
import { Icon } from "../../../components/ui/Icon";
import {
  Form,
  Button,
  CheckboxField,
  TextField,
  SelectField,
  DateField,
  DateTimeField,
  Panel,
  Modal,
  ConfirmDialog,
  EmptyState,
  MultiSelectField,
  Notice,
  SkeletonPage,
  SkeletonTable,
  Tabs,
  Toast,
  toast,
  DataTable,
  useReasonDialog,
  PageHeader,
  Badge,
  ErrorState,
} from "../../../design-system/components";
import {
  JsonDocumentBuilder,
  type DocumentValue,
} from "../../../design-system/components/JsonDocumentBuilder";
import {
  AddAcademicSessionModal,
  AddMasterEventModal,
  AddDepartmentModal,
  AddProgramModal,
  UnlockTermModal,
  SetProgramRulesModal,
  SetGradingSchemeModal,
  AllocateSubjectModal,
  PromotionRunModal,
  SubjectCoveragePanel,
  SubjectTeachersModal,
} from "../components";
import {
  institutionService,
  type DepartmentItem,
  type ProgramItem,
  type AcademicSessionItem,
  type MasterCalendarEventItem,
  type InstitutionItem,
  type SchoolClassItem,
  type CurrentClassTeacherItem,
  type SubjectItem,
  type CourseOfferingItem,
  type SectionItem,
  type InstitutionHierarchyResponse,
  type ProgramYearItem,
  type SemesterItem,
  type CurriculumVersionItem,
} from "../api/institutionService";
import { sectionDisplayLabel } from "../lib/sectionLabel";
import { NewLogins } from "../../students/components/NewLogins";
import type { NewLogin } from "../../students/api/studentApi";
import { formatDateTime, formatDay } from "../lib/formatDate";
import "../institutionAdmin.css";
import { ClassEditModal } from "../components/structure/ClassEditModal";
import { ClassSubjectsModal } from "../components/structure/ClassSubjectsModal";
import { SubjectEditModal } from "../components/structure/SubjectEditModal";
import { SubjectStatusModal } from "../components/structure/SubjectStatusModal";
import {
  autoSectionNames,
  existingOfferingKeys,
  MAX_BULK_SECTIONS,
  offeringKey,
  nextClassOrder,
  sortClasses,
  swapOrders,
  type SectionStyle,
} from "../components/structure/quickSetup";
import { termLockService, type TermLockItem } from "../api/termLockService";
import { useActiveInstitutionId } from "../hooks/useActiveInstitutionId";
import { AcademicSchedulePanel } from "../components/academic/AcademicSchedulePanel";
import { AcademicYearStatusModal } from "../components/academic/AcademicYearStatusModal";
import { YEAR_ACTION_LABEL, yearStatusAction } from "../components/academic/academicYearStatus";
import { InstitutionPicker } from "../components/InstitutionPicker";
import { SemesterSections } from "../components/academic/SemesterSections";
import { CollegePeriodTimings } from "../components/academic/CollegePeriodTimings";
import { NoDepartmentFaculty } from "../components/academic/NoDepartmentFaculty";
import {
  approvalDelegationService,
  type DelegationItem,
  type ApprovalInboxItem,
  type EligibleDelegate,
} from "../api/approvalDelegationService";
import {
  academicService,
  type ProgramRuleSetItem,
  type GradingSchemeItem,
  type CoverageRow,
  type PromotionRunItem,
} from "../api/academicService";

// These six screens are the first real (non-prototype) institution-setup actions: they call the
// genuine /api/tenants/{tenantId}/... endpoints added in DepartmentController, SectionController,
// SchoolClassController, CalendarEventController and WeeklyOffRuleController, instead of the
// sample-data-only screens in InstitutionAdminPages.tsx. Kept in a separate file so this round's
// additions don't collide with edits other agents are making to InstitutionAdminPages.tsx.
//
// Scoped department/section list endpoints and the teaching-staff lookup now power real
// PersonPicker and SectionPicker controls on HOD, mentor and class-teacher assignment pages.
// Other setup forms that do not yet have a supported browse endpoint keep explicit UUID fields;
// do not replace those with synthetic dropdowns.

type Status = "idle" | "busy" | "success" | "error" | "denied";

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** A short code from a subject name: "Mathematics" gives MATH, "Social Science" gives SS; a clash adds a number. */
function suggestSubjectCode(name: string, taken: string[]): string {
  const words = name
    .toUpperCase()
    .replace(/[^A-Z0-9 ]+/g, " ")
    .split(/\s+/)
    .filter(Boolean);
  if (words.length === 0) return "";
  const base = (
    words.length === 1
      ? words[0].slice(0, 4)
      : words
          .map((word) => word[0])
          .join("")
          .slice(0, 6)
  ).padEnd(2, "X");
  const used = new Set(taken.map((code) => code.toUpperCase()));
  if (!used.has(base)) return base;
  for (let n = 2; n < 100; n++) if (!used.has(base + n)) return base + n;
  return base;
}

function isValidUuid(value: string): boolean {
  return UUID_PATTERN.test(value.trim());
}

/** Shows the no-tenant-identity denial state shared by every screen in this file. */
function NoTenantNotice() {
  return (
    <ErrorState
      title="No school or college to work with"
      message="This page works inside one school or college, and your sign-in has none. Ask your Admin to check your role."
    />
  );
}

/** The result of an action is a toast (never an inline box), so it cannot overflow its card or repeat. */
function ResultBanner({ status, message }: { status: Status; message: string }) {
  useEffect(() => {
    if (status === "idle" || status === "busy" || !message) return;
    if (status === "success") toast.success(message);
    else if (status === "denied") toast.error("Permission denied", message);
    else toast.error("Could not complete this action", message);
  }, [status, message]);
  return null;
}

/** Centralises the submit → request → status/message plumbing shared by all six actions. */
function useAction<TResponse>() {
  const [status, setStatus] = useState<Status>("idle");
  const [message, setMessage] = useState("");

  const run = async (
    validationError: string | null,
    request: () => Promise<{ data: TResponse }>,
    onSuccess: (data: TResponse) => string,
  ) => {
    if (validationError) {
      setStatus("error");
      setMessage(validationError);
      return;
    }
    setStatus("busy");
    setMessage("");
    try {
      const res = await request();
      setStatus("success");
      setMessage(onSuccess(res.data));
    } catch (err) {
      if (axios.isAxiosError(err) && err.response?.status === 403) {
        setStatus("denied");
        setMessage(getApiErrorMessage(err));
      } else {
        setStatus("error");
        setMessage(getApiErrorMessage(err));
      }
    }
  };

  return { status, message, run };
}

// --- Institution hierarchy (T2-S1) ------------------------------------------------------------

const TENANT_TYPE_LABEL: Record<string, string> = {
  STANDALONE_SCHOOL: "Standalone school",
  STANDALONE_COLLEGE: "Standalone college",
  UNIVERSITY_GROUP: "University group",
};
const sentence = (value: string) =>
  value
    ? value
        .replace(/_/g, " ")
        .toLowerCase()
        .replace(/^./, (c) => c.toUpperCase())
    : "";

export function InstitutionHierarchyPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [hierarchy, setHierarchy] = useState<InstitutionHierarchyResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [editing, setEditing] = useState<
    InstitutionHierarchyResponse["institutions"][number] | null
  >(null);
  const [editDraft, setEditDraft] = useState({
    institutionName: "",
    addressLine: "",
    city: "",
    stateName: "",
    postalCode: "",
    principalInviteEmail: "",
    externalUniversityMode: false,
  });
  const [savingEdit, setSavingEdit] = useState(false);
  const [editError, setEditError] = useState("");
  const [hodDepartment, setHodDepartment] = useState<DepartmentItem | null>(null);
  const [hodTeachers, setHodTeachers] = useState<TeacherLookupItem[]>([]);
  const [hodStaffAssignmentId, setHodStaffAssignmentId] = useState("");
  const [hodLoading, setHodLoading] = useState(false);
  const [hodError, setHodError] = useState("");

  const beginEdit = (node: InstitutionHierarchyResponse["institutions"][number]) => {
    setEditing(node);
    setEditDraft({
      institutionName: node.institution.institutionName,
      addressLine: node.institution.addressLine ?? "",
      city: node.institution.city ?? "",
      stateName: node.institution.stateName ?? "",
      postalCode: node.institution.postalCode ?? "",
      principalInviteEmail: node.institution.principalInviteEmail ?? "",
      externalUniversityMode: node.institution.externalUniversityMode,
    });
    setEditError("");
  };

  const saveEdit = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !editing) return;
    if (editDraft.institutionName.trim().length < 2) {
      setEditError("Institution name must contain at least 2 characters.");
      return;
    }
    setSavingEdit(true);
    setEditError("");
    try {
      await institutionService.updateInstitution(
        tenantId,
        editing.institution.institutionId,
        editing.institution.rowVersion,
        {
          institutionName: editDraft.institutionName.trim(),
          addressLine: editDraft.addressLine || null,
          city: editDraft.city || null,
          stateName: editDraft.stateName || null,
          postalCode: editDraft.postalCode || null,
          principalInviteEmail: editDraft.principalInviteEmail || null,
          externalUniversityMode: editDraft.externalUniversityMode,
        },
      );
      setEditing(null);
      await load();
    } catch (cause) {
      setEditError(getApiErrorMessage(cause));
    } finally {
      setSavingEdit(false);
    }
  };

  const beginHodAssignment = async (institutionId: string, department: DepartmentItem) => {
    if (!tenantId) return;
    setHodDepartment(department);
    setHodStaffAssignmentId("");
    setHodTeachers([]);
    setHodError("");
    setHodLoading(true);
    try {
      const teachers = await staffService.teacherLookup(
        tenantId,
        institutionId,
        "HOD_ASSIGN",
        department.departmentId,
      );
      setHodTeachers(teachers);
    } catch (cause) {
      setHodError(getApiErrorMessage(cause));
    } finally {
      setHodLoading(false);
    }
  };

  const saveHodAssignment = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !hodDepartment || !hodStaffAssignmentId) return;
    if (!hodDepartment.rowVersion) {
      setHodError(
        "The department version is unavailable. Reload the hierarchy before assigning an HOD.",
      );
      return;
    }
    setHodLoading(true);
    setHodError("");
    try {
      await setupService.assignHod(
        tenantId,
        hodDepartment.departmentId,
        hodStaffAssignmentId,
        hodDepartment.rowVersion,
      );
      setHodDepartment(null);
      await load();
    } catch (cause) {
      setHodError(getApiErrorMessage(cause));
    } finally {
      setHodLoading(false);
    }
  };

  const load = useCallback(async () => {
    if (!tenantId) return;
    setLoading(true);
    setError("");
    try {
      setHierarchy(await institutionService.getHierarchy(tenantId));
    } catch (cause) {
      setHierarchy(null);
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    void load();
  }, [load]);

  const standalone = hierarchy?.tenantType?.startsWith("STANDALONE") ?? false;
  return (
    <div className="app-page">
      <PageHeader
        title={standalone ? "Your institution" : "Institution hierarchy"}
        description={
          standalone
            ? "Your institution's details. Open it to set the Principal's leave approver and other settings."
            : "See how your organisation is arranged: the main university group, its colleges and schools, and the academic departments inside each college."
        }
        actions={
          standalone ? undefined : (
            <Link className="app-link" to="/admin/institutions">
              Institution register
            </Link>
          )
        }
      />
      {!tenantId ? (
        <NoTenantNotice />
      ) : (
        <>
          {error && (
            <ErrorState
              title="Unable to load institution hierarchy"
              message={error}
              action={
                <Button variant="secondary" onClick={() => void load()}>
                  Retry
                </Button>
              }
            />
          )}
          {loading && !hierarchy && <SkeletonPage />}
          {hierarchy && (
            <Panel
              title={hierarchy.tenantName}
              description={
                TENANT_TYPE_LABEL[hierarchy.tenantType] ?? sentence(hierarchy.tenantType)
              }
            >
              <div className="app-hierarchy-tree" role="tree" aria-label="Institution hierarchy">
                {!standalone && (
                  <div className="app-hierarchy-root" role="treeitem" aria-level={1}>
                    <strong>{hierarchy.tenantName}</strong>
                    <span>University group</span>
                  </div>
                )}
                {hierarchy.institutions.length === 0 ? (
                  <EmptyState
                    title="No colleges or schools registered"
                    description="Register a college or school to build the institutional hierarchy."
                  />
                ) : (
                  <ul className="app-hierarchy-institutions">
                    {hierarchy.institutions.map(({ institution, departments }) => (
                      <li key={institution.institutionId} role="treeitem" aria-level={2}>
                        <div className="app-hierarchy-institution">
                          <div>
                            <strong>{institution.institutionName}</strong>
                            <span>
                              {sentence(institution.institutionType)} ·{" "}
                              {institution.institutionCode} · {sentence(institution.status)}
                            </span>
                          </div>
                          <div className="app-hierarchy-actions">
                            <Link to={`/admin/institutions/${institution.institutionId}`}>
                              View details
                            </Link>
                            <Button
                              size="sm"
                              variant="secondary"
                              onClick={() => beginEdit({ institution, departments })}
                            >
                              Edit profile
                            </Button>
                          </div>
                        </div>
                        {institution.institutionType === "COLLEGE" && (
                          <ul className="app-hierarchy-departments" role="group">
                            {departments.length === 0 ? (
                              <li className="app-hierarchy-empty">No departments configured</li>
                            ) : (
                              departments.map((department) => (
                                <li key={department.departmentId} role="treeitem" aria-level={3}>
                                  <div className="app-hierarchy-department">
                                    <span>
                                      <strong>{department.departmentName}</strong>{" "}
                                      <code>{department.departmentCode}</code>
                                    </span>
                                    <span>
                                      {department.hodStaffAssignmentId
                                        ? "HOD assigned"
                                        : "HOD not assigned"}
                                    </span>
                                    <span>
                                      {department.facultyCount ?? 0} faculty ·{" "}
                                      {department.studentCount ?? 0} students
                                    </span>
                                    <Link
                                      to={`/admin/setup/structure/${institution.institutionId}/departments/${department.departmentId}`}
                                    >
                                      Open department
                                    </Link>
                                    <Button
                                      size="sm"
                                      variant="secondary"
                                      onClick={() =>
                                        void beginHodAssignment(
                                          institution.institutionId,
                                          department,
                                        )
                                      }
                                    >
                                      {department.hodStaffAssignmentId ? "Change HOD" : "Assign HOD"}
                                    </Button>
                                  </div>
                                </li>
                              ))
                            )}
                          </ul>
                        )}
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </Panel>
          )}
          {hodDepartment && (
            <Modal
              isOpen
              onClose={() => {
                if (!hodLoading) setHodDepartment(null);
              }}
              title={`Assign HOD · ${hodDepartment.departmentName}`}
              titleId="hierarchy-hod-assignment-title"
              description="Select an active faculty member in this department. Assignment is guarded by the department row version."
              size="sm"
            >
              <Form onSubmit={saveHodAssignment}>
                <PersonPicker
                  label="Head of Department"
                  value={hodStaffAssignmentId}
                  options={hodTeachers.map((teacher) => ({
                    id: teacher.staffAssignmentId,
                    name: teacher.fullName,
                    designation: teacher.designation,
                    department: teacher.departmentName ?? undefined,
                  }))}
                  onChange={setHodStaffAssignmentId}
                  disabled={hodLoading}
                />
                {hodLoading && hodTeachers.length === 0 && !hodError && (
                  <p role="status">Loading eligible faculty…</p>
                )}
                {hodError && <Notice tone="danger">{hodError}</Notice>}
                <div className="app-inline-actions">
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={hodLoading}
                    onClick={() => setHodDepartment(null)}
                  >
                    Cancel
                  </Button>
                  <Button
                    type="submit"
                    busy={hodLoading}
                    disabled={hodLoading || !hodStaffAssignmentId}
                  >
                    Save HOD assignment
                  </Button>
                </div>
              </Form>
            </Modal>
          )}
          {editing && (
            <Modal
              isOpen
              onClose={() => {
                if (!savingEdit) setEditing(null);
              }}
              title={`Edit ${editing.institution.institutionName}`}
              description="Change the details and save."
              size="lg"
            >
              <Form onSubmit={saveEdit}>
                <div className="app-form-grid">
                  <TextField
                    id="edit-institution-name"
                    label="Institution name"
                    required
                    maxLength={200}
                    value={editDraft.institutionName}
                    onChange={(event) =>
                      setEditDraft({ ...editDraft, institutionName: event.target.value })
                    }
                  />
                  <TextField
                    id="edit-institution-address"
                    label="Address"
                    maxLength={300}
                    value={editDraft.addressLine}
                    onChange={(event) =>
                      setEditDraft({ ...editDraft, addressLine: event.target.value })
                    }
                  />
                  <TextField
                    id="edit-institution-city"
                    label="City"
                    maxLength={100}
                    value={editDraft.city}
                    onChange={(event) => setEditDraft({ ...editDraft, city: event.target.value })}
                  />
                  <TextField
                    id="edit-institution-state"
                    label="State"
                    maxLength={100}
                    value={editDraft.stateName}
                    onChange={(event) =>
                      setEditDraft({ ...editDraft, stateName: event.target.value })
                    }
                  />
                  <TextField
                    id="edit-institution-postal"
                    label="Postal code"
                    minLength={3}
                    maxLength={12}
                    value={editDraft.postalCode}
                    onChange={(event) =>
                      setEditDraft({ ...editDraft, postalCode: event.target.value })
                    }
                  />
                  <TextField
                    id="edit-institution-principal-email"
                    label="Principal invite email"
                    type="email"
                    maxLength={254}
                    value={editDraft.principalInviteEmail}
                    onChange={(event) =>
                      setEditDraft({ ...editDraft, principalInviteEmail: event.target.value })
                    }
                  />
                </div>
                <CheckboxField
                  id="edit-institution-external-university"
                  checked={editDraft.externalUniversityMode}
                  onChange={(event) =>
                    setEditDraft({ ...editDraft, externalUniversityMode: event.target.checked })
                  }
                  label="College is affiliated with an external university"
                />
                {editError && <Notice tone="danger">{editError}</Notice>}
                <footer className="app-modal__footer">
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={savingEdit}
                    onClick={() => setEditing(null)}
                  >
                    Cancel
                  </Button>
                  <Button type="submit" busy={savingEdit}>
                    Save institution
                  </Button>
                </footer>
              </Form>
            </Modal>
          )}
        </>
      )}
    </div>
  );
}

// --- 1. HOD assignment (HOD_ASSIGN) -----------------------------------------------------------

/** The signed-in person's institution, or a picker when their role covers several. */
function useChosenInstitution(tenantId: string | null | undefined) {
  const activeId = useActiveInstitutionId();
  const { institutions, loading } = useInstitutions(tenantId ?? "", {
    enabled: Boolean(tenantId) && !activeId,
  });
  const [picked, setPicked] = useState("");
  const institutionId = activeId || picked;
  const picker =
    !activeId && institutions.length > 0 ? (
      <InstitutionPicker
        id="setup-institution"
        institutions={institutions}
        value={institutionId}
        onChange={setPicked}
      />
    ) : null;
  return { institutionId, picker, loading: !activeId && loading };
}

export function HodAssignmentPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const {
    institutionId,
    picker: institutionPicker,
    loading: institutionsLoading,
  } = useChosenInstitution(tenantId);
  const [departments, setDepartments] = useState<DepartmentItem[]>([]);
  const [departmentId, setDepartmentId] = useState("");
  const [teachers, setTeachers] = useState<TeacherLookupItem[]>([]);
  const [staffAssignmentId, setStaffAssignmentId] = useState("");
  const [pickerError, setPickerError] = useState("");
  const { status, message, run } = useAction<{
    departmentId: string;
    hodStaffAssignmentId: string;
  }>();

  useEffect(() => {
    if (!tenantId || !institutionId) return undefined; // the page shows NoTenantNotice instead
    let active = true;
    void institutionService
      .listDepartments(tenantId, institutionId)
      .then((rows) => {
        if (active) setDepartments(rows);
      })
      .catch(() => {
        if (active) setPickerError("Could not load departments for the active institution.");
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  useEffect(() => {
    if (!tenantId || !institutionId || !departmentId) return undefined; // cleared in the department onChange
    let active = true;
    void staffService
      .teacherLookup(tenantId, institutionId, "HOD_ASSIGN", departmentId)
      .then((rows) => {
        if (active) {
          setTeachers(rows);
          setPickerError("");
        }
      })
      .catch(() => {
        if (active) setPickerError("Could not load active faculty for this department.");
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, departmentId]);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const invalid =
      !isValidUuid(departmentId) || !isValidUuid(staffAssignmentId)
        ? "Select a department and an active faculty member."
        : null;
    const selectedDepartment = departments.find(
      (department) => department.departmentId === departmentId,
    );
    const missingVersion = !selectedDepartment ? "Reload the department list and try again." : null;
    void run(
      invalid ?? missingVersion,
      () =>
        setupService.assignHod(
          tenantId,
          departmentId,
          staffAssignmentId,
          selectedDepartment?.rowVersion ?? 1,
        ),
      () => "HOD assignment recorded successfully.",
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Assign Head of Department"
        description="Choose a department and assign an active faculty member as its Head of Department."
      />
      {institutionPicker}
      {!tenantId || (!institutionId && !institutionPicker && !institutionsLoading) ? (
        <NoTenantNotice />
      ) : (
        <Panel
          title="Department HOD"
          description="The picker is scoped to the active institution and validates faculty assignments on the server."
        >
          <Form onSubmit={submit} noValidate>
            <SelectField
              id="hod-department-id"
              label="Department"
              required
              value={departmentId}
              onChange={(event) => {
                setDepartmentId(event.target.value);
                setStaffAssignmentId("");
                setTeachers([]);
              }}
              options={[
                { value: "", label: "Select a department" },
                ...departments.map((d) => ({ value: d.departmentId, label: d.departmentName })),
              ]}
            />
            <PersonPicker
              label="New HOD"
              value={staffAssignmentId}
              options={teachers.map((t) => ({
                id: t.staffAssignmentId,
                name: t.fullName,
                designation: t.designation,
                department: t.departmentName ?? undefined,
              }))}
              onChange={setStaffAssignmentId}
              disabled={!departmentId}
            />
            {pickerError && <Notice tone="danger">{pickerError}</Notice>}
            <ResultBanner status={status} message={message} />
            <Button
              type="submit"
              busy={status === "busy"}
              disabled={!departmentId || !staffAssignmentId}
            >
              Assign HOD
            </Button>
          </Form>
        </Panel>
      )}
    </div>
  );
}
export function MentorAssignmentPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { permissions } = useTenantAccess();
  const {
    institutionId,
    picker: institutionPicker,
    loading: institutionsLoading,
  } = useChosenInstitution(tenantId);
  const departmentId = permissions?.departmentId ?? "";
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [teachers, setTeachers] = useState<TeacherLookupItem[]>([]);
  const [sectionId, setSectionId] = useState("");
  const [staffAssignmentId, setStaffAssignmentId] = useState("");
  const [pickerError, setPickerError] = useState("");
  const { status, message, run } = useAction<{
    sectionId: string;
    mentorAssignmentId: string;
    staffAssignmentId: string;
  }>();

  useEffect(() => {
    if (!tenantId || !institutionId) return undefined; // the page shows NoTenantNotice instead
    let active = true;
    void institutionService
      .listSections(tenantId, institutionId)
      .then((rows) => {
        if (active)
          setSections(rows.filter((row) => row.status === "ACTIVE" && row.semesterId !== null));
      })
      .catch(() => {
        if (active) setPickerError("Could not load college sections for the active institution.");
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  useEffect(() => {
    if (!tenantId || !institutionId || !departmentId) return undefined; // the page shows NoTenantNotice instead
    let active = true;
    void staffService
      .teacherLookup(tenantId, institutionId, "MENTOR_ASSIGN", departmentId)
      .then((rows) => {
        if (active) {
          setTeachers(rows);
          setPickerError("");
        }
      })
      .catch(() => {
        if (active) setPickerError("Could not load active faculty for the current department.");
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, departmentId]);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const invalid =
      !isValidUuid(sectionId) || !isValidUuid(staffAssignmentId)
        ? "Select a college section and an active faculty member."
        : null;
    const selectedSection = sections.find((section) => section.sectionId === sectionId);
    const missingVersion = !selectedSection?.rowVersion
      ? "Reload the section list and select a section with a current row version."
      : null;
    void run(
      invalid ?? missingVersion,
      () =>
        setupService.assignMentor(
          tenantId,
          sectionId,
          staffAssignmentId,
          selectedSection?.rowVersion ?? 1,
        ),
      () => "Mentor assigned successfully.",
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Assign mentor"
        description="Choose a college section and assign an active faculty member as its mentor."
      />
      {institutionPicker}
      {!tenantId || (!institutionId && !institutionPicker && !institutionsLoading) ? (
        <NoTenantNotice />
      ) : permissions && !departmentId ? (
        <EmptyState
          title="Your role has no department"
          description="Mentors are chosen by the Head of Department. Ask your Admin to give your role a department."
          icon="user"
        />
      ) : (
        <Panel
          title="Section mentor"
          description="Sections and faculty are limited to the active department."
        >
          <Form onSubmit={submit} noValidate>
            <SectionPicker
              value={sectionId}
              options={sections.map((s) => ({ id: s.sectionId, label: s.sectionName }))}
              onChange={setSectionId}
            />
            <PersonPicker
              label="New mentor"
              value={staffAssignmentId}
              options={teachers.map((t) => ({
                id: t.staffAssignmentId,
                name: t.fullName,
                designation: t.designation,
                department: t.departmentName ?? undefined,
              }))}
              onChange={setStaffAssignmentId}
            />
            {pickerError && <Notice tone="danger">{pickerError}</Notice>}
            <ResultBanner status={status} message={message} />
            <Button
              type="submit"
              busy={status === "busy"}
              disabled={!sectionId || !staffAssignmentId}
            >
              Assign mentor
            </Button>
          </Form>
        </Panel>
      )}
    </div>
  );
}
export function ClassTeacherAssignmentPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const {
    institutionId,
    picker: institutionPicker,
    loading: institutionsLoading,
  } = useChosenInstitution(tenantId);
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [schoolClasses, setSchoolClasses] = useState<SchoolClassItem[]>([]);
  const [teachers, setTeachers] = useState<TeacherLookupItem[]>([]);
  const [sectionId, setSectionId] = useState("");
  const [staffAssignmentId, setStaffAssignmentId] = useState("");
  const [pickerError, setPickerError] = useState("");
  const [current, setCurrent] = useState<CurrentClassTeacherItem[] | null>(null);
  const [currentError, setCurrentError] = useState("");
  const [reloadKey, setReloadKey] = useState(0);
  const [removing, setRemoving] = useState("");
  const toast = feedback;
  const { confirm, dialog } = useConfirm();
  const formRef = useRef<HTMLFormElement>(null);
  const { status, message, run } = useAction<{
    sectionId: string;
    classTeacherAssignmentId: string;
    staffAssignmentId: string;
  }>();

  // Who holds each section today; reloaded after every successful assignment.
  const loadCurrent = useCallback(() => {
    if (!tenantId || !institutionId) return;
    institutionService
      .listClassTeachers(tenantId, institutionId)
      .then((rows) => {
        setCurrent(rows);
        setCurrentError("");
      })
      .catch(() =>
        setCurrentError("Could not load the current class teachers. Reload the page to try again."),
      );
  }, [tenantId, institutionId]);
  useEffect(() => {
    loadCurrent();
  }, [loadCurrent]);
  useEffect(() => {
    // DOC-7: every change gives the section a new version, so the sections are read again as well.
    // Without that, a second change on the same section was refused.
    if (status === "success") {
      loadCurrent();
      setReloadKey((value) => value + 1);
    }
  }, [status, message, loadCurrent]);
  // "Class 5 - A" exists once per year, so the year is added when the list covers more than one.
  const [yearNames, setYearNames] = useState<Record<string, string>>({});
  useEffect(() => {
    if (!tenantId || !institutionId) return undefined;
    let active = true;
    institutionService
      .listAcademicSessions(tenantId, institutionId)
      .then((rows) => {
        if (active && Array.isArray(rows))
          setYearNames(
            Object.fromEntries(rows.map((row) => [row.academicSessionId, row.sessionLabel])),
          );
      })
      .catch(() => {
        // Without the years the plain class and section name is shown.
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);
  const severalYears = new Set(sections.map((section) => section.academicSessionId)).size > 1;
  const sectionText = (section: SectionItem) => {
    const name = sectionDisplayLabel(section, schoolClasses);
    const year = severalYears ? yearNames[section.academicSessionId] : undefined;
    return year ? `${name} (${year})` : name;
  };
  const remove = async (section: SectionItem, label: string, teacherName: string) => {
    const ok = await confirm({
      title: `Remove the class teacher of ${label}?`,
      message: `${teacherName} will no longer be the class teacher. The section has no class teacher until you assign one.`,
      confirmLabel: "Remove class teacher",
    });
    if (!ok || !tenantId) return;
    setRemoving(section.sectionId);
    try {
      await setupService.removeClassTeacher(tenantId, section.sectionId, section.rowVersion ?? 1);
      toast.success("Class teacher removed.");
      loadCurrent();
      setReloadKey((value) => value + 1);
    } catch (cause) {
      toast.error(cause, { title: "Could not remove the class teacher" });
    } finally {
      setRemoving("");
    }
  };
  const teacherOf = (id: string) => current?.find((row) => row.sectionId === id);
  const change = (id: string) => {
    setSectionId(id);
    setStaffAssignmentId("");
    formRef.current?.scrollIntoView?.({ behavior: "smooth", block: "start" });
  };
  const holderNow = sectionId ? teacherOf(sectionId) : undefined;
  // Same view as "Teacher for each subject": open on the sections still missing a class teacher.
  const [listFilter, setListFilter] = useState<"missing" | "assigned" | "all" | null>(null);
  const missingSections = sections.filter((section) => !teacherOf(section.sectionId));
  const activeListFilter = listFilter ?? (missingSections.length > 0 ? "missing" : "all");
  const shownSections =
    activeListFilter === "missing"
      ? missingSections
      : activeListFilter === "assigned"
        ? sections.filter((section) => teacherOf(section.sectionId))
        : [...missingSections, ...sections.filter((section) => teacherOf(section.sectionId))];
  const listFilters: ["missing" | "assigned" | "all", string, number][] = [
    ["missing", "Not assigned", missingSections.length],
    ["assigned", "Assigned", sections.length - missingSections.length],
    ["all", "All", sections.length],
  ];

  useEffect(() => {
    if (!tenantId || !institutionId) return undefined; // the page shows NoTenantNotice instead
    let active = true;
    void institutionService
      .listSections(tenantId, institutionId)
      .then((rows) => {
        if (active)
          setSections(rows.filter((row) => row.status === "ACTIVE" && row.classId !== null));
      })
      .catch(() => {
        if (active) setPickerError("Could not load school sections for the active institution.");
      });
    void institutionService
      .listSchoolClasses(tenantId, institutionId)
      .then((rows) => {
        if (active) setSchoolClasses(rows);
      })
      .catch(() => {
        if (active) setSchoolClasses([]);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, reloadKey]);

  useEffect(() => {
    if (!tenantId || !institutionId) return undefined; // the page shows NoTenantNotice instead
    let active = true;
    void staffService
      .teacherLookup(tenantId, institutionId, "CLASS_TEACHER_ASSIGN")
      .then((rows) => {
        if (active) {
          setTeachers(rows);
          setPickerError("");
        }
      })
      .catch(() => {
        if (active) setPickerError("Could not load active teaching staff for the active school.");
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const invalid =
      !isValidUuid(sectionId) || !isValidUuid(staffAssignmentId)
        ? "Select a school section and an active teaching staff member."
        : null;
    const selectedSection = sections.find((section) => section.sectionId === sectionId);
    const missingVersion = !selectedSection?.rowVersion
      ? "Reload the section list and select a section with a current row version."
      : null;
    void run(
      invalid ?? missingVersion,
      () =>
        setupService.assignClassTeacher(
          tenantId,
          sectionId,
          staffAssignmentId,
          selectedSection?.rowVersion ?? 1,
        ),
      () => "Class Teacher assigned successfully.",
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Class teachers"
        description="Each class section has one class teacher. Choose the section, then the teacher."
      />
      {institutionPicker}
      {!tenantId || (!institutionId && !institutionPicker && !institutionsLoading) ? (
        <NoTenantNotice />
      ) : (
        <Panel
          title="Section Class Teacher"
          description="Sections and staff are limited to the active school."
        >
          <Form ref={formRef} onSubmit={submit} noValidate>
            <SectionPicker
              value={sectionId}
              options={sections.map((s) => ({
                id: s.sectionId,
                label: sectionText(s),
              }))}
              onChange={setSectionId}
            />
            {sectionId && current && (
              <p className="app-hint">
                {holderNow
                  ? `Now: ${holderNow.teacherName}, since ${formatDay(holderNow.since)}. Choosing a new teacher replaces them.`
                  : "This section has no class teacher yet."}
              </p>
            )}
            <PersonPicker
              label="New Class Teacher"
              value={staffAssignmentId}
              options={teachers.map((t) => ({
                id: t.staffAssignmentId,
                name: t.fullName,
                designation: t.designation,
                department: t.departmentName ?? undefined,
              }))}
              onChange={setStaffAssignmentId}
            />
            {pickerError && <Notice tone="danger">{pickerError}</Notice>}
            <ResultBanner status={status} message={message} />
            <Button
              type="submit"
              busy={status === "busy"}
              disabled={!sectionId || !staffAssignmentId}
            >
              Assign Class Teacher
            </Button>
          </Form>
        </Panel>
      )}
      {tenantId && institutionId && (
        <Panel
          title="Class teacher for each section"
          description={
            current === null
              ? "Loading…"
              : `${sections.length - missingSections.length} of ${sections.length} sections have a class teacher.` +
                (missingSections.length > 0 ? ` ${missingSections.length} still need one.` : "")
          }
          action={
            <div className="app-filter-tabs" role="group" aria-label="Filter the class teacher list">
              {listFilters.map(([id, label, count]) => (
                <button
                  key={id}
                  type="button"
                  className={`app-filter-tab${activeListFilter === id ? " app-filter-tab--active" : ""}`}
                  aria-pressed={activeListFilter === id}
                  disabled={current === null}
                  onClick={() => setListFilter(id)}
                >
                  {label} ({current === null ? "…" : count})
                </button>
              ))}
            </div>
          }
        >
          {currentError ? (
            <Notice tone="danger">{currentError}</Notice>
          ) : (
            <DataTable
              key={activeListFilter}
              headers={["Class · Section", "Class teacher", "Since", "Status", ""]}
              ariaLabel="Current class teachers"
              loading={current === null}
              empty={current !== null && shownSections.length === 0}
              emptyMessage={
                sections.length === 0
                  ? "No sections yet. Add them in Setup > Classes and sections."
                  : activeListFilter === "missing"
                    ? "Every section has a class teacher."
                    : "No section has a class teacher yet."
              }
            >
              {shownSections.map((section) => {
                const holder = teacherOf(section.sectionId);
                const label = sectionText(section);
                return (
                  <tr key={section.sectionId}>
                    <td>
                      <strong>{label}</strong>
                    </td>
                    <td>
                      {holder ? holder.teacherName : "—"}
                    </td>
                    <td>{holder ? formatDay(holder.since) : "—"}</td>
                    <td>
                      {holder ? <Badge tone="success">Assigned</Badge> : <Badge tone="warning">Not assigned</Badge>}
                    </td>
                    <td>
                      <Button
                        type="button"
                        size="sm"
                        variant="secondary"
                        aria-label={`${holder ? "Change" : "Assign"} class teacher for ${label}`}
                        onClick={() => change(section.sectionId)}
                      >
                        {holder ? "Change" : "Assign"}
                      </Button>{" "}
                      {holder && (
                        <Button
                          type="button"
                          size="sm"
                          variant="tertiary"
                          busy={removing === section.sectionId}
                          disabled={Boolean(removing)}
                          aria-label={`Remove class teacher for ${label}`}
                          onClick={() => void remove(section, label, holder.teacherName)}
                        >
                          Remove
                        </Button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </DataTable>
          )}
        </Panel>
      )}
      {dialog}
    </div>
  );
}
export function StudentLoginSwitchPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [classId, setClassId] = useState("");
  const [enabled, setEnabled] = useState(false);
  // The last finished lookups, keyed by what they were for. Loading, errors, the class list and the
  // row version are all worked out from them, so changing the institution or class needs no manual reset.
  const classesKey = tenantId && institutionId ? `${tenantId}/${institutionId}` : null;
  const classKey = tenantId && classId ? `${tenantId}/${classId}` : null;
  const [classesState, setClassesState] = useState<{ key: string; items: SchoolClassItem[]; error: string } | null>(null);
  const [classState, setClassState] = useState<{ key: string; rowVersion: number | null; error: string } | null>(null);
  const classesCurrent = classesKey !== null && classesState?.key === classesKey;
  const classCurrent = classKey !== null && classState?.key === classKey;
  const classes = classesCurrent ? classesState.items : [];
  const rowVersion = classCurrent ? classState.rowVersion : null;
  const loading = (classesKey !== null && !classesCurrent) || (classKey !== null && !classCurrent);
  const loadError = (classesCurrent ? classesState.error : "") || (classCurrent ? classState.error : "");
  const { institutions, error: institutionsError } = useInstitutions(tenantId);
  const shownLoadError =
    loadError || (institutionsError ? getApiErrorMessage(institutionsError) : "");
  const { status, message, run } = useAction<{
    classId: string;
    studentLoginEnabled: boolean;
    rowVersion: number;
  }>();
  // Whole-class bulk: create sign-ins for students already on the roll after the switch is turned on.
  const [bulkBusy, setBulkBusy] = useState(false);
  const [bulkError, setBulkError] = useState("");
  const [bulkResult, setBulkResult] = useState<{ created: NewLogin[]; alreadyHad: number } | null>(null);
  const [confirmBulk, setConfirmBulk] = useState(false);

  const runBulk = async () => {
    if (!tenantId || !classId) return;
    setBulkBusy(true);
    setBulkError("");
    try {
      const { data } = await setupService.createClassSignIns<{ created: NewLogin[]; alreadyHad: number }>(
        tenantId,
        classId,
      );
      setConfirmBulk(false);
      setBulkResult(data);
    } catch (cause: unknown) {
      setConfirmBulk(false);
      setBulkError(getApiErrorMessage(cause));
    } finally {
      setBulkBusy(false);
    }
  };

  useEffect(() => {
    if (!tenantId || !institutionId || !classesKey) return undefined;
    let cancelled = false;
    institutionService
      .listSchoolClasses(tenantId, institutionId)
      .then((items) => {
        if (!cancelled)
          setClassesState({ key: classesKey, items: items.filter((item) => item.status === "ACTIVE"), error: "" });
      })
      .catch((cause: unknown) => {
        if (!cancelled) setClassesState({ key: classesKey, items: [], error: getApiErrorMessage(cause) });
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, institutionId, classesKey]);

  useEffect(() => {
    if (!tenantId || !classId || !classKey) return undefined;
    let cancelled = false;
    setupService
      .getClass<{ classId: string; studentLoginEnabled: boolean; rowVersion: number }>(
        tenantId,
        classId,
      )
      .then((response) => {
        if (!cancelled) {
          setEnabled(response.data.studentLoginEnabled);
          setClassState({ key: classKey, rowVersion: response.data.rowVersion, error: "" });
        }
      })
      .catch((cause: unknown) => {
        if (!cancelled) setClassState({ key: classKey, rowVersion: null, error: getApiErrorMessage(cause) });
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, classId, classKey]);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !classId || rowVersion === null) return;
    void run(
      null,
      () => setupService.setStudentLogin(tenantId, classId, enabled, rowVersion),
      (data) => {
        if (classKey) setClassState({ key: classKey, rowVersion: data.rowVersion, error: "" });
        return `Student view-only login for ${classes.find((item) => item.classId === data.classId)?.className ?? "selected class"} is now ${data.studentLoginEnabled ? "ON" : "OFF"}.`;
      },
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Student login"
        description="Turn student sign-in on or off for a school class. Students who can sign in may only view their information. They cannot change it."
      />
      {!tenantId ? (
        <NoTenantNotice />
      ) : (
        <>
        <Panel
          title="Class student-login"
          description="Choose the school and class. EDU 360 loads the current setting automatically."
        >
          <Form onSubmit={submit} noValidate>
            <InstitutionPicker
              id="student-login-institution"
              label="School"
              institutions={institutions}
              kinds={["SCHOOL"]}
              value={institutionId}
              onChange={(val) => {
                setInstitutionId(val);
                setClassId("");
              }}
            />
            <SelectField
              id="student-login-class"
              label="Class or grade *"
              required
              value={classId}
              disabled={!institutionId || loading || classes.length === 0}
              onChange={(event) => setClassId(event.target.value)}
            >
              <option value="">{loading ? "Loading classes…" : "Choose a class"}</option>
              {classes.map((item) => (
                <option key={item.classId} value={item.classId}>
                  {item.className}
                </option>
              ))}
            </SelectField>
            {shownLoadError && <Notice tone="danger" inline>{shownLoadError}</Notice>}
            {institutionId && !loading && classes.length === 0 && !shownLoadError && (
              <Notice tone="warning">
                No active classes found for this school. Create a class first in Academic Structure.
              </Notice>
            )}
            {rowVersion !== null && (
              <Notice tone="info">Current setting loaded for the selected class.</Notice>
            )}
            <CheckboxField
              id="student-login-enabled"
              checked={enabled}
              onChange={(event) => setEnabled(event.target.checked)}
              label="Enable view-only student login for this class"
            />
            <p className="app-hint">
              This switch only allows students of this class to sign in and look. It does not create sign-in
              accounts on its own. Create them below for the whole class, or one at a time from a student's
              profile, then Sign-in &amp; roles. Student ID cards need that account.
            </p>
            <ResultBanner status={status} message={message} />
            <Button
              type="submit"
              busy={status === "busy"}
              disabled={loading || !classId || rowVersion === null}
            >
              {status === "busy" ? "Saving…" : "Save"}
            </Button>
          </Form>
        </Panel>
        {classId && rowVersion !== null && (
          <Panel
            title="Create sign-ins for this class"
            description="Give a sign-in to every student in this class who does not have one yet. Each gets a one-time password, shown once."
          >
            {bulkError && <Notice tone="danger" inline>{bulkError}</Notice>}
            <p className="app-hint">
              This works only when view-only student login is turned on and saved for this class. Students
              added later can still be given a sign-in from their own profile.
            </p>
            <div className="app-inline-actions">
              <Button variant="secondary" busy={bulkBusy} disabled={bulkBusy} onClick={() => setConfirmBulk(true)}>
                Create sign-ins for this class
              </Button>
            </div>
          </Panel>
        )}
        <ConfirmDialog
          isOpen={confirmBulk}
          onClose={() => setConfirmBulk(false)}
          onConfirm={() => void runBulk()}
          busy={bulkBusy}
          title="Create sign-ins for this class?"
          message="Every student in this class who has no sign-in gets one, each with a one-time password shown once. Students who already have a sign-in are left as they are."
          confirmLabel="Create sign-ins"
          confirmTone="primary"
        />
        {bulkResult && (
          <Modal
            isOpen
            onClose={() => setBulkResult(null)}
            kicker="CLASS SIGN-INS CREATED"
            title={
              bulkResult.created.length === 0
                ? "No new sign-ins were needed"
                : `${bulkResult.created.length} sign-in${bulkResult.created.length === 1 ? "" : "s"} created`
            }
            titleId="class-signins-title"
            description={
              bulkResult.alreadyHad > 0
                ? `${bulkResult.alreadyHad} student${bulkResult.alreadyHad === 1 ? " already had" : "s already had"} a sign-in and ${bulkResult.alreadyHad === 1 ? "was" : "were"} left unchanged.`
                : undefined
            }
          >
            {bulkResult.created.length === 0 ? (
              <div className="app-form">
                <Notice tone="info" inline>
                  Every active student in this class already has a sign-in account.
                </Notice>
                <footer className="app-modal__footer">
                  <Button type="button" onClick={() => setBulkResult(null)}>
                    Done
                  </Button>
                </footer>
              </div>
            ) : (
              <NewLogins logins={bulkResult.created} onDone={() => setBulkResult(null)} />
            )}
          </Modal>
        )}
        </>
      )}
    </div>
  );
}

// --- 5. Calendar events (CALENDAR_LOCAL_SET) --------------------------------------------------

type CalendarEvent = {
  academicCalendarEventId: string;
  institutionId: string;
  academicSessionId: string;
  sourceLevel: string;
  eventType: string;
  title: string;
  startDate: string;
  endDate: string;
};

/** `yearsOnly` shows just the Academic years list (the school calendar's own tab). */
export function CalendarEventsPage({ yearsOnly = false }: { yearsOnly?: boolean } = {}) {
  const navigate = useNavigate();
  const authTenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { isSupportSession, tenantId: supportTenantId, session } = useSupportSession();
  const tenantId = authTenantId || supportTenantId || "";
  const { can, permissions: tenantPermissions } = useTenantAccess();
  // Creating and changing years and shared events is refused by the server without this right.
  const canSetMaster = !tenantPermissions || can("CALENDAR_MASTER_SET");
  const [institutionId, setInstitutionId] = useState("");
  const { institutions, error: institutionsError } = useInstitutions(tenantId);
  const institutionOptionsError = institutionsError ? getApiErrorMessage(institutionsError) : "";
  const [academicSessionId, setAcademicSessionId] = useState("");
  const [eventType, setEventType] = useState("LOCAL_HOLIDAY");
  const [title, setTitle] = useState("");
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");

  const [events, setEvents] = useState<CalendarEvent[] | null>(null);
  const [listStatus, setListStatus] = useState<Status>("idle");
  const [listMessage, setListMessage] = useState("");
  const { status, message, run } = useAction<CalendarEvent>();

  // Master Academic Sessions (CALENDAR_MASTER_SET)
  const [sessions, setSessions] = useState<AcademicSessionItem[] | null>(null);
  const [sessionsLoading, setSessionsLoading] = useState(false);
  const [sessionsError, setSessionsError] = useState("");
  const [showAddSessionModal, setShowAddSessionModal] = useState(false);
  // The year being started, closed or reopened (null when that popup is closed).
  const [statusYear, setStatusYear] = useState<AcademicSessionItem | null>(null);
  const [sessionSubmitting, setSessionSubmitting] = useState(false);
  const [sessionModalError, setSessionModalError] = useState("");

  // Master Calendar Events (CALENDAR_MASTER_SET)
  const [masterEvents, setMasterEvents] = useState<MasterCalendarEventItem[] | null>(null);
  const [masterEventsLoading, setMasterEventsLoading] = useState(false);
  const [masterEventsError, setMasterEventsError] = useState("");
  const [showAddMasterEventModal, setShowAddMasterEventModal] = useState(false);
  const [masterEventSubmitting, setMasterEventSubmitting] = useState(false);
  const [masterEventModalError, setMasterEventModalError] = useState("");

  const loadSessions = useCallback(async () => {
    if (!tenantId) return;
    setSessionsLoading(true);
    setSessionsError("");
    try {
      const data = await institutionService.listAcademicSessions(tenantId);
      setSessions(data);
    } catch (err) {
      setSessionsError(getApiErrorMessage(err));
    } finally {
      setSessionsLoading(false);
    }
  }, [tenantId]);

  const loadMasterEvents = useCallback(async () => {
    if (!tenantId) return;
    setMasterEventsLoading(true);
    setMasterEventsError("");
    try {
      const data = await institutionService.listMasterCalendarEvents(tenantId);
      setMasterEvents(data);
    } catch (err) {
      setMasterEventsError(getApiErrorMessage(err));
    } finally {
      setMasterEventsLoading(false);
    }
  }, [tenantId]);

  const loadEvents = useCallback(async () => {
    if (!isValidUuid(institutionId)) {
      setListStatus("error");
      setListMessage("Choose an institution before loading local events.");
      return;
    }
    setListStatus("busy");
    setListMessage("");
    try {
      const res = await setupService.listCalendarEvents<CalendarEvent>(
        tenantId,
        institutionId.trim(),
      );
      setEvents(res.data);
      setListStatus("idle");
    } catch (err) {
      setEvents(null);
      if (axios.isAxiosError(err) && err.response?.status === 403) {
        setListStatus("denied");
      } else {
        setListStatus("error");
      }
      setListMessage(getApiErrorMessage(err));
    }
  }, [tenantId, institutionId]);

  // A school with one institution needs no choosing: pick it and load its events.
  const onlyInstitutionId = institutions.length === 1 ? institutions[0].institutionId : "";
  useEffect(() => {
    if (onlyInstitutionId && !institutionId) setInstitutionId(onlyInstitutionId);
  }, [onlyInstitutionId, institutionId]);
  const autoLoaded = useRef("");
  const canManageEvents = can("CALENDAR_LOCAL_SET");
  useEffect(() => {
    if (!yearsOnly && canManageEvents && institutionId && isValidUuid(institutionId) && autoLoaded.current !== institutionId) {
      autoLoaded.current = institutionId;
      void loadEvents();
    }
  }, [yearsOnly, canManageEvents, institutionId, loadEvents]);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const invalid =
      !isValidUuid(institutionId) ||
      !isValidUuid(academicSessionId) ||
      !title.trim() ||
      !startDate ||
      !endDate
        ? "Choose an institution and academic session, then enter the event title and dates."
        : endDate < startDate
          ? "End date must not be before start date."
          : null;
    void run(
      invalid,
      () =>
        setupService.createCalendarEvent<CalendarEvent>(tenantId, {
          institutionId: institutionId.trim(),
          academicSessionId: academicSessionId.trim(),
          eventType,
          title: title.trim(),
          startDate,
          endDate,
        }),
      (data) => {
        setEvents((prev) => (prev ? [...prev, data] : [data]));
        setTitle("");
        setStartDate("");
        setEndDate("");
        return `"${data.title}" was added (${formatDay(data.startDate)} to ${formatDay(data.endDate)}).`;
      },
    );
  };

  // Load once per tenant; the Refresh buttons reload on demand.
  useEffect(() => {
    if (!tenantId) return;
    void loadSessions();
    void loadMasterEvents();
  }, [tenantId, loadSessions, loadMasterEvents]);

  // Show the events as soon as an institution is chosen (a single institution is chosen for
  // you), so the page is never an empty box that waits for a "Load" click.
  useEffect(() => {
    if (!yearsOnly && tenantId && isValidUuid(institutionId)) void loadEvents();
  }, [yearsOnly, tenantId, institutionId, loadEvents]);

  return (
    <div className="app-page">
      <PageHeader
        title={yearsOnly ? "Academic years" : "Calendar & events"}
        description={yearsOnly ? "Each school year, with its start and end dates. Holidays, events and the timetable belong to a year." : "Add and manage the academic sessions, holidays and events that apply to your institution."}
      />
      {!tenantId ? (
        <NoTenantNotice />
      ) : (
        <>
          {isSupportSession && (
            <div>
              <Notice tone="info" inline>
                <strong>Support Inspection Mode:</strong> Viewing read-only academic calendar and
                sessions under ticket {session?.ticketNumber || ""}. Creating or editing sessions
                and events is disabled.
              </Notice>
            </div>
          )}
          {/* Master Academic Sessions */}
          <Panel
            title="Academic years"
            description="Each school year, with its start and end dates."
          >
            <div className="app-inline-actions app-form">
              <Button
                type="button"
                variant="secondary"
                onClick={() => void loadSessions()}
                busy={sessionsLoading}
              >
                Refresh years
              </Button>
              {!isSupportSession && canSetMaster && (
                <Button
                  type="button"
                  variant="primary"
                  onClick={() => setShowAddSessionModal(true)}
                >
                  New academic year
                </Button>
              )}
            </div>
            {sessionsError && <div className="app-inline-error">{sessionsError}</div>}
            {sessions !== null && sessions.length === 0 && (
              <EmptyState
                title="No academic sessions yet"
                description="Create the current academic year so classes and sections have a place."
                action={
                  !isSupportSession && canSetMaster ? (
                    <Button type="button" onClick={() => setShowAddSessionModal(true)}>
                      Create academic session
                    </Button>
                  ) : undefined
                }
              />
            )}
            {sessions !== null && sessions.length > 0 && !isSupportSession && (
              <div className="app-inline-actions app-form">
                <span>Academic year is ready.</span>
                <Button
                  type="button"
                  onClick={() => navigate("/admin/setup/structure?tab=classes")}
                >
                  Next: add classes and sections
                </Button>
              </div>
            )}
            {sessions !== null && sessions.length > 0 && (
              <DataTable
                headers={
                  isSupportSession
                    ? ["Academic year", "Year", "Starts", "Ends", "Status"]
                    : ["Academic year", "Year", "Starts", "Ends", "Status", ...(canSetMaster ? [""] : [])]
                }
              >
                {sessions.map((s) => (
                  <tr key={s.academicSessionId}>
                    <td>
                      <strong>
                        {s.institutionId ? (
                          <Link
                            to={`/admin/setup/structure/${s.institutionId}/academic-sessions/${s.academicSessionId}`}
                          >
                            {s.sessionLabel}
                          </Link>
                        ) : (
                          s.sessionLabel
                        )}
                      </strong>
                    </td>
                    <td>{s.academicYear}</td>
                    <td>{formatDay(s.startDate)}</td>
                    <td>{formatDay(s.endDate)}</td>
                    <td>
                      <Badge tone={s.status === "ACTIVE" ? "success" : s.status === "PLANNED" ? "info" : "neutral"}>
                        {formatStatusLabel(s.status)}
                      </Badge>
                    </td>
                    {!isSupportSession && canSetMaster && (
                      <td>
                        <Button
                          type="button"
                          variant="secondary"
                          size="sm"
                          onClick={() => setStatusYear(s)}
                          aria-label={`${YEAR_ACTION_LABEL[yearStatusAction(s.status)]} ${s.sessionLabel}`}
                        >
                          {YEAR_ACTION_LABEL[yearStatusAction(s.status)]}
                        </Button>
                      </td>
                    )}
                  </tr>
                ))}
              </DataTable>
            )}
            {statusYear && tenantId && (
              <AcademicYearStatusModal
                tenantId={tenantId}
                year={statusYear}
                allYears={sessions ?? []}
                onClose={() => setStatusYear(null)}
                onChanged={(text) => {
                  setStatusYear(null);
                  toast.success(text);
                  void loadSessions();
                }}
              />
            )}
          </Panel>

          {!yearsOnly && (<>
          {/* Master Calendar Events */}
          <Panel
            title="Calendar events"
            description="Holidays, exam days and other dates that apply to everyone."
          >
            <div className="app-inline-actions app-form">
              <Button
                type="button"
                variant="secondary"
                onClick={() => void loadMasterEvents()}
                busy={masterEventsLoading}
              >
                Refresh events
              </Button>
              {!isSupportSession && canSetMaster && (
                <Button
                  type="button"
                  variant="primary"
                  onClick={() => setShowAddMasterEventModal(true)}
                >
                  Add event for everyone
                </Button>
              )}
            </div>
            {masterEventsError && <div className="app-inline-error">{masterEventsError}</div>}
            {masterEvents !== null && masterEvents.length === 0 && (
              <EmptyState
                title="No calendar events yet"
                description="Add holidays, exam days and other dates for the year."
                action={
                  !isSupportSession && canSetMaster ? (
                    <Button type="button" onClick={() => setShowAddMasterEventModal(true)}>
                      Add master event
                    </Button>
                  ) : undefined
                }
              />
            )}
            {masterEvents !== null && masterEvents.length > 0 && (
              <DataTable headers={["Title", "Type", "Starts", "Ends", "Set by"]}>
                {masterEvents.map((e) => (
                  <tr key={e.academicCalendarEventId}>
                    <td>
                      <strong>{e.title}</strong>
                    </td>
                    <td>
                      <Badge
                        tone={
                          e.eventType === "EXAM_DAY"
                            ? "warning"
                            : e.eventType === "SEMESTER_DATES"
                              ? "info"
                              : "neutral"
                        }
                      >
                        {formatStatusLabel(e.eventType)}
                      </Badge>
                    </td>
                    <td>{formatDay(e.startDate)}</td>
                    <td>{formatDay(e.endDate)}</td>
                    <td>{formatStatusLabel(e.sourceLevel)}</td>
                  </tr>
                ))}
              </DataTable>
            )}
          </Panel>

          <Panel
            title="Choose institution"
            description="Select the institution whose local calendar you want to view or update."
          >
            {institutionOptionsError && <Notice tone="danger">{institutionOptionsError}</Notice>}
            <div className="app-form-grid ia-align-end">
              <InstitutionPicker
                id="cal-institution-select"
                institutions={institutions}
                value={institutionId}
                onChange={(val) => {
                  setInstitutionId(val);
                  setAcademicSessionId("");
                  setEvents(null);
                  setListStatus("idle");
                  setListMessage("");
                }}
              />
              <Button
                type="button"
                variant="secondary"
                onClick={() => void loadEvents()}
                busy={listStatus === "busy"}
                disabled={!institutionId}
              >
                {listStatus === "busy" ? "Loading…" : "Load events"}
              </Button>
            </div>
            <ResultBanner status={listStatus} message={listMessage} />
          </Panel>

          <Panel
            title="Local events"
            description="Local holidays, local events and exam days for this institution."
          >
            {events === null ? (
              <EmptyState
                title="No events loaded yet"
                description="Pick an institution above to see its holidays, events and exam days."
                icon="calendar"
              />
            ) : events.length === 0 ? (
              <EmptyState
                title="No local events recorded"
                description="No local events are recorded for this institution."
                icon="calendar"
              />
            ) : (
              <DataTable headers={["Title", "Type", "Starts", "Ends", "Set by"]}>
                {events.map((event) => (
                  <tr key={event.academicCalendarEventId}>
                    <td>
                      <strong>{event.title}</strong>
                    </td>
                    <td>
                      <Badge
                        tone={
                          event.eventType === "EXAM_DAY"
                            ? "warning"
                            : event.eventType === "LOCAL_HOLIDAY"
                              ? "info"
                              : "neutral"
                        }
                      >
                        {formatStatusLabel(event.eventType)}
                      </Badge>
                    </td>
                    <td>{formatDay(event.startDate)}</td>
                    <td>{formatDay(event.endDate)}</td>
                    <td>{formatStatusLabel(event.sourceLevel)}</td>
                  </tr>
                ))}
              </DataTable>
            )}
          </Panel>

          {!isSupportSession && (
            <Panel
              title="Add a local event"
              description="Choose an academic session for the selected institution."
            >
              <Form onSubmit={submit} noValidate>
                <SelectField
                  id="cal-session-select"
                  label="Academic Session *"
                  required
                  value={academicSessionId}
                  disabled={
                    !institutionId ||
                    !(sessions ?? []).some((session) => session.institutionId === institutionId)
                  }
                  onChange={(event) => setAcademicSessionId(event.target.value)}
                >
                  <option value="">Choose an academic session</option>
                  {(sessions ?? [])
                    .filter((session) => session.institutionId === institutionId)
                    .map((session) => (
                      <option key={session.academicSessionId} value={session.academicSessionId}>
                        {session.sessionLabel} ({formatDay(session.startDate)} – {formatDay(session.endDate)})
                      </option>
                    ))}
                </SelectField>
                <SelectField
                  id="cal-event-type"
                  label="Event type"
                  value={eventType}
                  onChange={(e) => setEventType(e.target.value)}
                  options={[
                    { value: "LOCAL_HOLIDAY", label: "Local holiday" },
                    { value: "LOCAL_EVENT", label: "Local event" },
                    { value: "EXAM_DAY", label: "Exam day" },
                  ]}
                />
                <TextField
                  id="cal-title"
                  label="Title"
                  required
                  maxLength={200}
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  placeholder="e.g. Founder's Day"
                />
                <div className="app-form-grid">
                  <DateField
                    id="cal-start-date"
                    label="Start date"
                    required
                    value={startDate}
                    onChange={(e) => setStartDate(e.target.value)}
                  />
                  <DateField
                    id="cal-end-date"
                    label="End date"
                    required
                    min={startDate || undefined}
                    value={endDate}
                    onChange={(e) => setEndDate(e.target.value)}
                  />
                </div>
                <ResultBanner status={status} message={message} />
                <Button type="submit" busy={status === "busy"}>
                  {status === "busy" ? "Adding…" : "Add event"}
                </Button>
              </Form>
            </Panel>
          )}
          </>)}
        </>
      )}

      {/* Add Academic Session Modal */}
      <AddAcademicSessionModal
        isOpen={showAddSessionModal}
        onClose={() => {
          setShowAddSessionModal(false);
          setSessionModalError("");
        }}
        onSubmit={async (data) => {
          if (!tenantId) return;
          if (!data.sessionLabel || !data.startDate || !data.endDate) {
            setSessionModalError("Session label, start date, and end date are required.");
            return;
          }
          if (data.endDate <= data.startDate) {
            setSessionModalError("End date must be after start date.");
            return;
          }
          setSessionSubmitting(true);
          setSessionModalError("");
          try {
            const created = await institutionService.createAcademicSession(tenantId, data);
            setSessions((prev) => (prev ? [created, ...prev] : [created]));
            setShowAddSessionModal(false);
          } catch (err) {
            setSessionModalError(getApiErrorMessage(err));
          } finally {
            setSessionSubmitting(false);
          }
        }}
        submitting={sessionSubmitting}
        error={sessionModalError}
      />

      {/* Add Master Calendar Event Modal */}
      <AddMasterEventModal
        isOpen={showAddMasterEventModal}
        onClose={() => {
          setShowAddMasterEventModal(false);
          setMasterEventModalError("");
        }}
        sessions={sessions ?? []}
        onSubmit={async (data) => {
          if (!tenantId) return;
          if (!data.academicSessionId || !data.title || !data.startDate || !data.endDate) {
            setMasterEventModalError(
              "Academic session, title, start date, and end date are required.",
            );
            return;
          }
          if (data.endDate < data.startDate) {
            setMasterEventModalError("End date must not be before start date.");
            return;
          }
          setMasterEventSubmitting(true);
          setMasterEventModalError("");
          try {
            const created = await institutionService.createMasterCalendarEvent(tenantId, data);
            setMasterEvents((prev) => (prev ? [...prev, created] : [created]));
            setShowAddMasterEventModal(false);
          } catch (err) {
            setMasterEventModalError(getApiErrorMessage(err));
          } finally {
            setMasterEventSubmitting(false);
          }
        }}
        submitting={masterEventSubmitting}
        error={masterEventModalError}
      />
    </div>
  );
}

// --- 6. Weekly-off rules (WEEKLY_OFF_SET) ------------------------------------------------------

type WeeklyOffRule = {
  weeklyOffRuleId: string;
  institutionId: string;
  dayOfWeek: number;
  occurrence: string;
  effectiveFrom: string;
  effectiveTo: string | null;
};

const DAY_OPTIONS = [
  { value: 1, label: "Monday" },
  { value: 2, label: "Tuesday" },
  { value: 3, label: "Wednesday" },
  { value: 4, label: "Thursday" },
  { value: 5, label: "Friday" },
  { value: 6, label: "Saturday" },
  { value: 7, label: "Sunday" },
];

function dayLabel(dayOfWeek: number): string {
  return DAY_OPTIONS.find((d) => d.value === dayOfWeek)?.label ?? String(dayOfWeek);
}

function formatStatusLabel(value?: string | null): string {
  if (!value) return "—";
  const known: Record<string, string> = {
    ACTIVE: "Active",
    DRAFT: "Draft",
    APPROVED: "Approved",
    PENDING_APPROVAL: "Pending approval",
    REJECTED: "Rejected",
    CANCELLED: "Cancelled",
    EXAM_DAY: "Exam day",
    SEMESTER_DATES: "Semester dates",
    LOCAL_HOLIDAY: "Local holiday",
    LOCAL_EVENT: "Local event",
    UNIVERSITY: "University",
    COLLEGE: "College",
    SCHOOL: "School",
  };
  return (
    known[value] ??
    String(value)
      .replaceAll("_", " ")
      .toLowerCase()
      .replace(/\b\w/g, (letter) => letter.toUpperCase())
  );
}

export function WeeklyOffRulesPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const [pickedInstitutionId, setInstitutionId] = useState("");
  const { institutions, error: institutionsError } = useInstitutions(tenantId);
  const institutionOptionsError = institutionsError ? getApiErrorMessage(institutionsError) : "";
  const [dayOfWeek, setDayOfWeek] = useState(7);
  const [occurrence, setOccurrence] = useState("ALL");
  const [effectiveFrom, setEffectiveFrom] = useState("");
  const [effectiveTo, setEffectiveTo] = useState("");
  const [fieldErrors, setFieldErrors] = useState<{
    institutionId?: string;
    effectiveFrom?: string;
    effectiveTo?: string;
  }>({});

  // Only one institution: use it so the user does not have to pick it.
  const institutionId =
    pickedInstitutionId || (institutions.length === 1 ? institutions[0].institutionId : "");

  const [rules, setRules] = useState<WeeklyOffRule[] | null>(null);
  const [listStatus, setListStatus] = useState<Status>("idle");
  const [listMessage, setListMessage] = useState("");
  const { status, message, run } = useAction<WeeklyOffRule>();

  const loadRules = useCallback(async () => {
    if (!isValidUuid(institutionId)) {
      setFieldErrors((current) => ({
        ...current,
        institutionId: "Choose a registered institution.",
      }));
      return;
    }
    setFieldErrors((current) => ({ ...current, institutionId: undefined }));
    setListStatus("busy");
    setListMessage("");
    try {
      const res = await setupService.listWeeklyOffRules<WeeklyOffRule>(
        tenantId,
        institutionId.trim(),
      );
      setRules(res.data);
      setListStatus("idle");
    } catch (err) {
      setRules(null);
      if (axios.isAxiosError(err) && err.response?.status === 403) {
        setListStatus("denied");
      } else {
        setListStatus("error");
      }
      setListMessage(getApiErrorMessage(err));
    }
  }, [tenantId, institutionId]);

  // Load the rules as soon as the institution is known.
  useEffect(() => {
    // Started just after this effect, so the list's loading state is set by the load itself.
    if (tenantId && isValidUuid(institutionId)) void Promise.resolve().then(loadRules);
  }, [tenantId, institutionId, loadRules]);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const nextErrors: typeof fieldErrors = {};
    if (!isValidUuid(institutionId)) nextErrors.institutionId = "Choose a registered institution.";
    if (!effectiveFrom) nextErrors.effectiveFrom = "Choose an effective-from date.";
    if (effectiveTo && effectiveTo < effectiveFrom)
      nextErrors.effectiveTo = "The end date cannot be earlier than the start date.";
    setFieldErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) return;
    void run(
      null,
      () =>
        setupService.createWeeklyOffRule<WeeklyOffRule>(tenantId, {
          institutionId: institutionId.trim(),
          dayOfWeek,
          occurrence,
          effectiveFrom,
          effectiveTo: effectiveTo || null,
        }),
      (data) => {
        setRules((prev) => (prev ? [...prev, data] : [data]));
        return `Weekly-off rule added: ${dayLabel(data.dayOfWeek)} (${data.occurrence}) from ${data.effectiveFrom}.`;
      },
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Weekly off"
        description="Set the weekly day off for your institution. You can also set a day off that applies only in alternate weeks."
      />
      {!tenantId ? (
        <NoTenantNotice />
      ) : (
        <>
          <Panel
            title="Choose institution"
            description="Select the registered institution whose weekly-off rules you want to manage."
          >
            {institutionOptionsError && <Notice tone="danger">{institutionOptionsError}</Notice>}
            <div className="app-form-grid ia-align-end">
              <InstitutionPicker
                id="wo-institution-select"
                institutions={institutions}
                value={institutionId}
                error={fieldErrors.institutionId}
                onChange={(val) => {
                  setInstitutionId(val);
                  setRules(null);
                  setListStatus("idle");
                  setListMessage("");
                  setFieldErrors((current) => ({ ...current, institutionId: undefined }));
                }}
              />
              <Button
                type="button"
                variant="secondary"
                onClick={() => void loadRules()}
                busy={listStatus === "busy"}
                disabled={!institutionId}
              >
                {listStatus === "busy" ? "Loading…" : "Load rules"}
              </Button>
            </div>
            {listStatus === "error" || listStatus === "denied" ? (
              <Notice tone="danger">
                <div className="app-feedback-row">
                  <span>{listMessage || "Weekly-off rules could not be loaded."}</span>
                  <Button variant="secondary" size="sm" onClick={() => void loadRules()}>
                    Retry
                  </Button>
                </div>
              </Notice>
            ) : listStatus === "busy" ? (
              <SkeletonTable rows={4} columns={4} />
            ) : null}
          </Panel>

          <Panel title="Current weekly-off rules">
            {rules === null && (listStatus === "error" || listStatus === "denied") ? (
              <EmptyState
                title="Rules could not be loaded"
                description="The request did not complete. Retry loading the rules to see the current configuration."
                icon="alert"
                action={
                  <Button variant="secondary" onClick={() => void loadRules()}>
                    Retry
                  </Button>
                }
              />
            ) : rules === null ? (
              <EmptyState
                title="No rules loaded yet"
                description="Choose an institution above and choose Load rules."
                icon="clock"
              />
            ) : rules.length === 0 ? (
              <EmptyState
                title="No weekly-off rules recorded"
                description="No weekly-off rules are recorded for this institution."
                icon="clock"
              />
            ) : (
              <DataTable headers={["Day", "How often", "From", "Until"]}>
                {rules.map((rule) => (
                  <tr key={rule.weeklyOffRuleId}>
                    <td>
                      <strong>{dayLabel(rule.dayOfWeek)}</strong>
                    </td>
                    <td>
                      <Badge tone="neutral">{formatStatusLabel(rule.occurrence)}</Badge>
                    </td>
                    <td>{formatDay(rule.effectiveFrom)}</td>
                    <td>{rule.effectiveTo ? formatDay(rule.effectiveTo) : "Open-ended"}</td>
                  </tr>
                ))}
              </DataTable>
            )}
          </Panel>

          <Panel title="Add a weekly-off rule">
            <Form onSubmit={submit} noValidate>
              <div className="app-form-grid">
                <SelectField
                  id="weekly-off-day"
                  label="Day of week"
                  value={String(dayOfWeek)}
                  onChange={(e) => setDayOfWeek(Number(e.target.value))}
                  options={DAY_OPTIONS.map((d) => ({ value: String(d.value), label: d.label }))}
                />
                <SelectField
                  id="weekly-off-occurrence"
                  label="How often"
                  value={occurrence}
                  onChange={(e) => setOccurrence(e.target.value)}
                  options={[
                    { value: "ALL", label: "Every week" },
                    { value: "ODD", label: "Odd weeks only" },
                    { value: "EVEN", label: "Even weeks only" },
                  ]}
                />
              </div>
              <div className="app-form-grid">
                <DateField
                  id="weekly-off-effective-from"
                  label="Effective from"
                  value={effectiveFrom}
                  onChange={(e) => {
                    setEffectiveFrom(e.target.value);
                    setFieldErrors((current) => ({
                      ...current,
                      effectiveFrom: undefined,
                      effectiveTo: undefined,
                    }));
                  }}
                  required
                  error={fieldErrors.effectiveFrom}
                />
                <DateField
                  id="weekly-off-effective-to"
                  label="Effective to (optional)"
                  value={effectiveTo}
                  onChange={(e) => {
                    setEffectiveTo(e.target.value);
                    setFieldErrors((current) => ({ ...current, effectiveTo: undefined }));
                  }}
                  error={fieldErrors.effectiveTo}
                />
              </div>
              <ResultBanner status={status} message={message} />
              <Button type="submit" busy={status === "busy"}>
                {status === "busy" ? "Saving…" : "Add rule"}
              </Button>
            </Form>
          </Panel>
        </>
      )}
    </div>
  );
}

// --- 7. Academic structure management (STRUCTURE_MANAGE) -------------------------------------

type EditableStructureRecord =
  | { kind: "department"; item: DepartmentItem }
  | { kind: "program"; item: ProgramItem }
  | { kind: "class"; item: SchoolClassItem }
  | { kind: "section"; item: SectionItem };

type StructureEditDraft = {
  code: string;
  name: string;
  departmentId: string;
  durationYears: string;
  semestersPerYear: string;
  displayOrder: string;
  classId: string;
  academicSessionId: string;
  capacity: string;
};

function EditStructureRecordModal({
  record,
  departments,
  classes,
  sessions,
  submitting,
  error,
  onClose,
  onSave,
  onArchiveSection,
}: {
  record: EditableStructureRecord | null;
  departments: DepartmentItem[];
  classes: SchoolClassItem[];
  sessions: AcademicSessionItem[];
  submitting: boolean;
  error: string;
  onClose: () => void;
  onSave: (record: EditableStructureRecord, draft: StructureEditDraft) => void;
  /** Shown only for a section, which has no row of its own in the merged classes table. */
  onArchiveSection?: (section: SectionItem) => void;
}) {
  const [draft, setDraft] = useState<StructureEditDraft>(() => {
    const empty: StructureEditDraft = {
      code: "",
      name: "",
      departmentId: "",
      durationYears: "4",
      semestersPerYear: "2",
      displayOrder: "0",
      classId: "",
      academicSessionId: "",
      capacity: "",
    };
    if (!record) return empty;
    if (record.kind === "department")
      return {
        ...empty,
        code: record.item.departmentCode,
        name: record.item.departmentName,
        departmentId: departments[0]?.departmentId ?? "",
      };
    if (record.kind === "program")
      return {
        ...empty,
        code: record.item.programCode,
        name: record.item.programName,
        departmentId: record.item.departmentId,
        durationYears: String(record.item.durationYears),
        semestersPerYear: String(record.item.semestersPerYear),
      };
    if (record.kind === "class")
      return {
        ...empty,
        name: record.item.className,
        displayOrder: String(record.item.displayOrder),
      };
    return {
      ...empty,
      name: record.item.sectionName,
      classId: record.item.classId ?? classes[0]?.classId ?? "",
      academicSessionId: record.item.academicSessionId,
      capacity: record.item.capacity != null ? String(record.item.capacity) : "",
    };
  });

  if (!record) return null;
  const title =
    record.kind === "department"
      ? "Edit department"
      : record.kind === "program"
        ? "Edit program"
        : record.kind === "class"
          ? "Edit class or grade"
          : "Edit section";

  const submit = (event: FormEvent) => {
    event.preventDefault();
    onSave(record, draft);
  };

  return (
    <Modal
      isOpen
      onClose={onClose}
      title={title}
      titleId="edit-structure-record-title"
      description="If someone else changed this record, refresh the page and try again."
      size="sm"
    >
      <Form onSubmit={submit}>
        {error && <Notice tone="danger">{error}</Notice>}
        {record.kind === "department" && (
          <>
            <TextField
              id="edit-department-code"
              label="Department code"
              required
              maxLength={20}
              pattern="[A-Z0-9_\-]{2,20}"
              patternMessage="Use 2 to 20 capital letters, digits, dashes or underscores."
              value={draft.code}
              onChange={(event) =>
                setDraft((current) => ({ ...current, code: event.target.value }))
              }
            />
            <TextField
              id="edit-department-name"
              label="Department name"
              required
              minLength={2}
              maxLength={150}
              value={draft.name}
              onChange={(event) =>
                setDraft((current) => ({ ...current, name: event.target.value }))
              }
            />
          </>
        )}
        {record.kind === "program" && (
          <>
            <SelectField
              id="edit-program-department"
              label="Department"
              required
              value={draft.departmentId}
              onChange={(event) =>
                setDraft((current) => ({ ...current, departmentId: event.target.value }))
              }
            >
              {departments.map((department) => (
                <option key={department.departmentId} value={department.departmentId}>
                  {department.departmentName}
                </option>
              ))}
            </SelectField>
            <TextField
              id="edit-program-code"
              label="Program code"
              required
              maxLength={20}
              pattern="[A-Z0-9_.\-]{2,20}"
              patternMessage="Use 2 to 20 capital letters, digits, dots, dashes or underscores."
              value={draft.code}
              onChange={(event) =>
                setDraft((current) => ({ ...current, code: event.target.value }))
              }
            />
            <TextField
              id="edit-program-name"
              label="Program name"
              required
              minLength={2}
              maxLength={200}
              value={draft.name}
              onChange={(event) =>
                setDraft((current) => ({ ...current, name: event.target.value }))
              }
            />
            <div className="app-form-grid">
              <TextField
                id="edit-program-duration"
                label="Duration (years)"
                type="number"
                min={1}
                max={10}
                required
                value={draft.durationYears}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, durationYears: event.target.value }))
                }
              />
              <TextField
                id="edit-program-semesters"
                label="Semesters per year"
                type="number"
                min={1}
                max={6}
                required
                value={draft.semestersPerYear}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, semestersPerYear: event.target.value }))
                }
              />
            </div>
          </>
        )}
        {record.kind === "class" && (
          <>
            <TextField
              id="edit-class-name"
              label="Class or grade name"
              required
              maxLength={30}
              value={draft.name}
              onChange={(event) =>
                setDraft((current) => ({ ...current, name: event.target.value }))
              }
            />
          </>
        )}
        {record.kind === "section" && (
          <>
            <SelectField
              id="edit-section-class"
              label="Class or grade"
              required
              value={draft.classId}
              onChange={(event) =>
                setDraft((current) => ({ ...current, classId: event.target.value }))
              }
            >
              {classes.map((schoolClass) => (
                <option key={schoolClass.classId} value={schoolClass.classId}>
                  {schoolClass.className}
                </option>
              ))}
            </SelectField>
            <SelectField
              id="edit-section-session"
              label="Academic session"
              required
              value={draft.academicSessionId}
              onChange={(event) =>
                setDraft((current) => ({ ...current, academicSessionId: event.target.value }))
              }
            >
              {sessions.map((session) => (
                <option key={session.academicSessionId} value={session.academicSessionId}>
                  {session.sessionLabel}
                </option>
              ))}
            </SelectField>
            <TextField
              id="edit-section-name"
              label="Section name"
              required
              maxLength={20}
              value={draft.name}
              onChange={(event) =>
                setDraft((current) => ({ ...current, name: event.target.value }))
              }
            />
            <TextField
              id="edit-section-capacity"
              label="Section capacity"
              type="number"
              min={1}
              max={10000}
              value={draft.capacity}
              onChange={(event) =>
                setDraft((current) => ({ ...current, capacity: event.target.value }))
              }
            />
          </>
        )}
        <div className="app-inline-actions">
          {record.kind === "section" && onArchiveSection && (
            <Button
              type="button"
              variant="danger"
              disabled={submitting || !record.item.rowVersion}
              onClick={() => onArchiveSection(record.item)}
            >
              Archive section
            </Button>
          )}
          <Button type="button" variant="secondary" disabled={submitting} onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" busy={submitting}>
            Save changes
          </Button>
        </div>
      </Form>
    </Modal>
  );
}

export function AcademicStructurePage() {
  const { confirm: confirmAction, dialog: confirmActionDialog } = useConfirm();
  const [editingSubjectsFor, setEditingSubjectsFor] = useState<string | null>(null);
  const navigate = useNavigate();
  const authTenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const roleCode = useAppSelector((state) => state.auth.user?.roleCode);
  const { isSupportSession, tenantId: supportTenantId, session } = useSupportSession();
  const tenantId = authTenantId || supportTenantId || "";
  const [institutionId, setInstitutionId] = useState("");
  const { institutions, error: institutionsError } = useInstitutions(tenantId);
  const [departments, setDepartments] = useState<DepartmentItem[]>([]);
  const [programs, setPrograms] = useState<ProgramItem[]>([]);
  const [selectedProgramId, setSelectedProgramId] = useState("");
  const [programYears, setProgramYears] = useState<ProgramYearItem[]>([]);
  const [selectedProgramYearId, setSelectedProgramYearId] = useState("");
  const [semesters, setSemesters] = useState<SemesterItem[]>([]);
  const [programYearDraft, setProgramYearDraft] = useState({ yearNumber: "1", label: "Year 1" });
  const [semesterDraft, setSemesterDraft] = useState({
    semesterNumber: "1",
    label: "Semester 1",
    startDate: "",
    endDate: "",
  });
  const [catalogBusy, setCatalogBusy] = useState(false);
  const [catalogError, setCatalogError] = useState<string | null>(null);
  const [curriculumVersions, setCurriculumVersions] = useState<CurriculumVersionItem[]>([]);
  const [curriculumJsonDraft, setCurriculumJsonDraft] = useState<Record<string, DocumentValue>>({
    courses: [],
  });
  const [curriculumEffectiveFrom, setCurriculumEffectiveFrom] = useState("");
  const [curriculumEffectiveTo, setCurriculumEffectiveTo] = useState("");
  const [curriculumBusy, setCurriculumBusy] = useState(false);
  const [curriculumError, setCurriculumError] = useState("");

  const [schoolClasses, setSchoolClasses] = useState<SchoolClassItem[]>([]);
  const [schoolSections, setSchoolSections] = useState<SectionItem[]>([]);
  const [schoolSessions, setSchoolSessions] = useState<AcademicSessionItem[]>([]);
  const [classNameDraft, setClassNameDraft] = useState("");
  const [sectionCountDraft, setSectionCountDraft] = useState("1");
  const [sectionStyleDraft, setSectionStyleDraft] = useState<SectionStyle>("letters");
  const [sectionSizeDraft, setSectionSizeDraft] = useState("40");
  const [movingClassId, setMovingClassId] = useState<string | null>(null);
  const [addingSectionFor, setAddingSectionFor] = useState<string | null>(null);
  const [classSaving, setClassSaving] = useState(false);
  const [loading, setLoading] = useState(false);
  // "No classes yet" is shown only after this institution's structure has actually been read (UX-01).
  const [structureLoadedFor, setStructureLoadedFor] = useState("");
  const [loadError, setError] = useState<string | null>(null);
  const error = loadError ?? (institutionsError ? getApiErrorMessage(institutionsError) : null);

  // Modals
  const [showAddDept, setShowAddDept] = useState(false);
  const [deptSubmitting, setDeptSubmitting] = useState(false);
  const [deptError, setDeptError] = useState<string | null>(null);

  const [showAddProg, setShowAddProg] = useState(false);
  const [progSubmitting, setProgSubmitting] = useState(false);
  const [progError, setProgError] = useState<string | null>(null);
  const [hodDepartment, setHodDepartment] = useState<DepartmentItem | null>(null);
  const [hodTeachers, setHodTeachers] = useState<TeacherLookupItem[]>([]);
  const [hodStaffAssignmentId, setHodStaffAssignmentId] = useState("");
  const [hodBusy, setHodBusy] = useState(false);
  const [hodError, setHodError] = useState("");
  const [hodTeachersLoaded, setHodTeachersLoaded] = useState(false);
  const [editingRecord, setEditingRecord] = useState<EditableStructureRecord | null>(null);
  const [editSubmitting, setEditSubmitting] = useState(false);
  const [editError, setEditError] = useState("");
  const [archiveTarget, setArchiveTarget] = useState<{
    kind: EditableStructureRecord["kind"];
    id: string;
    name: string;
    rowVersion?: number;
  } | null>(null);
  const [archiveBusy, setArchiveBusy] = useState(false);
  const [archiveError, setArchiveError] = useState("");
  // The page used to show every panel at once (up to nine forms). Now one section is shown at a time.
  // The setup guide opens this page with ?tab=classes or ?tab=subjects so each guide step lands on its own part.
  const [searchParams] = useSearchParams();
  const [structureTabChoice, setStructureTab] = useState(() => { const t = searchParams.get("tab") ?? ""; return t === "sections" ? "classes" : t; });
  const [subjects, setSubjects] = useState<SubjectItem[]>([]);
  const [editingSubject, setEditingSubject] = useState<SubjectItem | null>(null);
  const [subjectStatusTarget, setSubjectStatusTarget] = useState<{
    subject: SubjectItem;
    action: "archive" | "restore";
  } | null>(null);
  const [subjectCodeDraft, setSubjectCodeDraft] = useState("");
  const [subjectCodeTouched, setSubjectCodeTouched] = useState(false);
  const [subjectNameDraft, setSubjectNameDraft] = useState("");
  const [subjectSaving, setSubjectSaving] = useState(false);
  const [offerings, setOfferings] = useState<CourseOfferingItem[]>([]);
  const [offerSubjectIds, setOfferSubjectIds] = useState<string[]>([]);
  const [offerClassIds, setOfferClassIds] = useState<string[]>([]);
  const [offerSessionId, setOfferSessionId] = useState("");
  const [offerSaving, setOfferSaving] = useState(false);
  const [offerNotice, setOfferNotice] = useState("");
  // FE-STATE-018: remember which institution is on screen and which request is newest.
  const structureRequestRef = useRef(0);
  const loadedInstitutionRef = useRef("");

  // Open the first institution as soon as the list arrives (only if none is chosen yet).
  const openFirstInstitution = useEffectEvent((items: InstitutionItem[]) => {
    if (institutionId || items.length === 0) return;
    const firstId = items[0].institutionId;
    setInstitutionId(firstId);
    void loadStructureFor(firstId, items);
  });
  useEffect(() => {
    if (institutions.length > 0) openFirstInstitution(institutions);
  }, [institutions]);

  if (!tenantId) return <NoTenantNotice />;

  const loadStructureFor = async (
    id: string,
    availableInstitutions: InstitutionItem[] = institutions,
  ) => {
    if (!isValidUuid(id)) {
      setError("Choose a registered institution.");
      return;
    }
    const target = availableInstitutions.find((institution) => institution.institutionId === id);
    const schoolContext = target?.institutionType === "SCHOOL" || roleCode === "SCHOOL_ADMIN";
    const requestId = ++structureRequestRef.current;
    if (loadedInstitutionRef.current !== id) {
      // A different institution: forget everything that belonged to the previous one.
      loadedInstitutionRef.current = id;
      setSelectedProgramId("");
      setProgramYears([]);
      setSelectedProgramYearId("");
      setSemesters([]);
      setCurriculumVersions([]);
      setSubjects([]);
      setOfferings([]);
      setOfferSubjectIds([]);
      setOfferClassIds([]);
      setDepartments([]);
      setPrograms([]);
      setSchoolClasses([]);
      setSchoolSections([]);
      setSchoolSessions([]);
    }
    setLoading(true);
    setError(null);
    try {
      if (schoolContext) {
        const [classes, sections, sessions, subjectList, offeringList] = await Promise.all([
          institutionService.listSchoolClasses(tenantId, id),
          institutionService.listSections(tenantId, id),
          institutionService.listAcademicSessions(tenantId, id),
          institutionService.listSubjects(tenantId, id).catch(() => [] as SubjectItem[]),
          institutionService
            .listCourseOfferings(tenantId, id)
            .catch(() => [] as CourseOfferingItem[]),
        ]);
        if (requestId !== structureRequestRef.current) return;
        setSubjects(subjectList);
        setOfferings(offeringList);
        setOfferSessionId((current) =>
          sessions.some((item) => item.academicSessionId === current)
            ? current
            : (sessions.find((item) => item.status === "ACTIVE")?.academicSessionId ??
              sessions[0]?.academicSessionId ??
              ""),
        );
        setSchoolClasses(classes);
        setSchoolSections(sections);
        setSchoolSessions(sessions);
        setDepartments([]);
        setPrograms([]);
      } else {
        const [deptRes, progRes, subjectList] = await Promise.all([
          institutionService.listDepartments(tenantId, id),
          institutionService.listPrograms(tenantId, id),
          institutionService.listSubjects(tenantId, id).catch(() => [] as SubjectItem[]),
        ]);
        if (requestId !== structureRequestRef.current) return;
        setSubjects(subjectList);
        setDepartments(deptRes);
        setPrograms(progRes);
        setSchoolClasses([]);
        setSchoolSections([]);
        setSchoolSessions([]);
      }
    } catch (err) {
      if (requestId !== structureRequestRef.current) return;
      setDepartments([]);
      setPrograms([]);
      setSchoolClasses([]);
      setSchoolSections([]);
      setSchoolSessions([]);
      setError(getApiErrorMessage(err));
    } finally {
      if (requestId === structureRequestRef.current) {
        setLoading(false);
        setStructureLoadedFor(id);
      }
    }
  };

  const loadStructure = async () => {
    await loadStructureFor(institutionId);
  };

  const currentSessionId =
    schoolSessions.find((item) => item.status === "ACTIVE")?.academicSessionId ??
    schoolSessions[0]?.academicSessionId ??
    "";
  const sectionsOf = (classId: string) =>
    schoolSections.filter(
      (item) => item.classId === classId && item.academicSessionId === currentSessionId && item.status === "ACTIVE",
    );

  const createSchoolClass = async (event: FormEvent) => {
    event.preventDefault();
    if (!isValidUuid(institutionId) || !classNameDraft.trim()) {
      setError("Enter a class name before creating the class.");
      return;
    }
    const count = sectionCountDraft.trim() === "" ? 0 : Number(sectionCountDraft);
    if (!Number.isInteger(count) || count < 0 || count > MAX_BULK_SECTIONS) {
      setError(`Number of sections must be a whole number from 0 to ${MAX_BULK_SECTIONS}.`);
      return;
    }
    const capacity = Number(sectionSizeDraft);
    if (count > 0 && (!Number.isInteger(capacity) || capacity < 1 || capacity > 10000)) {
      setError("Students per section must be a whole number between 1 and 10,000.");
      return;
    }
    if (count > 0 && !currentSessionId) {
      setError("Create the academic year first, then add sections. Or set sections to 0 to add the class only.");
      return;
    }
    setClassSaving(true);
    setError(null);
    try {
      const created = await institutionService.createSchoolClass(tenantId, institutionId, {
        className: classNameDraft.trim(),
        displayOrder: nextClassOrder(schoolClasses),
      });
      const failed: string[] = [];
      for (const sectionName of autoSectionNames(count, sectionStyleDraft)) {
        try {
          await institutionService.createSection(tenantId, institutionId, {
            academicSessionId: currentSessionId,
            classId: created.classId,
            sectionName,
            capacity,
          });
        } catch (cause) {
          failed.push(`Section ${sectionName}: ${getApiErrorMessage(cause)}`);
        }
      }
      setClassNameDraft("");
      await loadStructureFor(institutionId);
      if (failed.length) setError(`The class was added, but some sections were not. ${failed.join(" ")}`);
      else feedback.success(`${created.className ?? "Class"} was added.`);
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setClassSaving(false);
    }
  };

  /** Asks first, then adds the next section to a class: D after A, B, C; or 4 after 1, 2, 3. Capacity copies the last section. */
  const addNextSection = async (schoolClass: SchoolClassItem) => {
    if (!currentSessionId) {
      setError("Create the academic year first, then add sections.");
      return;
    }
    const existing = sectionsOf(schoolClass.classId);
    const usesNumbers = existing.length > 0 && existing.every((item) => /^\d+$/.test(item.sectionName));
    const taken = new Set(existing.map((item) => item.sectionName.toUpperCase()));
    const name = autoSectionNames(MAX_BULK_SECTIONS, usesNumbers ? "numbers" : "letters").find((n) => !taken.has(n));
    if (!name) {
      setError(`A class can have at most ${MAX_BULK_SECTIONS} sections here.`);
      return;
    }
    const capacity = existing[existing.length - 1]?.capacity ?? 40;
    const ok = await confirmAction({
      title: `Add section ${name} to ${schoolClass.className}?`,
      message: `It will allow ${capacity} students. You can change this later.`,
      kicker: "ADD SECTION",
      confirmLabel: "Add section",
      confirmTone: "primary",
    });
    if (!ok) return;
    setAddingSectionFor(schoolClass.classId);
    setError(null);
    try {
      await institutionService.createSection(tenantId, institutionId, {
        academicSessionId: currentSessionId,
        classId: schoolClass.classId,
        sectionName: name,
        capacity,
      });
      await loadStructureFor(institutionId);
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setAddingSectionFor(null);
    }
  };

  /** Swaps a class with its neighbour. Two saves, each with its own version check. */
  const moveClass = async (index: number, direction: -1 | 1) => {
    const ordered = sortClasses(schoolClasses);
    const a = ordered[index];
    const b = ordered[index + direction];
    if (!a || !b) return;
    const [upper, lower] = direction === -1 ? [b, a] : [a, b];
    const next = swapOrders(upper, lower);
    setMovingClassId(a.classId);
    setError(null);
    try {
      await institutionService.updateSchoolClass(tenantId, institutionId, upper.classId, upper.rowVersion ?? 0, {
        className: upper.className,
        displayOrder: next.upper,
      });
      await institutionService.updateSchoolClass(tenantId, institutionId, lower.classId, lower.rowVersion ?? 0, {
        className: lower.className,
        displayOrder: next.lower,
      });
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      await loadStructureFor(institutionId);
      setMovingClassId(null);
    }
  };

  const createSubject = async (event: FormEvent) => {
    event.preventDefault();
    const code = subjectCodeDraft.trim().toUpperCase();
    const name = subjectNameDraft.trim();
    if (!isValidUuid(institutionId) || !name) {
      setError("Enter a subject name before creating the subject.");
      return;
    }
    if (!/^[A-Z0-9_.-]{2,20}$/.test(code)) {
      setError("Subject code must be 2 to 20 letters or numbers, for example MATH.");
      return;
    }
    if (subjects.some((s) => s.status === "ACTIVE" && s.subjectName.trim().toLowerCase() === name.toLowerCase())) {
      setError(`A subject named "${name}" already exists. Use a different name, for example "${name} (Advanced)".`);
      return;
    }
    setSubjectSaving(true);
    setError(null);
    try {
      await institutionService.createSubject(tenantId, institutionId, {
        subjectCode: code,
        subjectName: name,
        credits: 0,
        isElective: false,
      });
      setSubjectCodeDraft("");
      setSubjectCodeTouched(false);
      setSubjectNameDraft("");
      await loadStructureFor(institutionId);
      feedback.success(`Subject "${name}" was added.`);
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setSubjectSaving(false);
    }
  };

  /** Every ticked subject in every ticked class. Pairs already taught that year are skipped, never sent twice. */
  const offeringPlan = (() => {
    const taken = existingOfferingKeys(offerings, offerSessionId);
    const pairs = offerSubjectIds.flatMap((subjectId) => offerClassIds.map((classId) => ({ subjectId, classId })));
    const fresh = pairs.filter((pair) => !taken.has(offeringKey(pair.classId, pair.subjectId)));
    return { fresh, skipped: pairs.length - fresh.length };
  })();

  const createOffering = async (event: FormEvent) => {
    event.preventDefault();
    if (!isValidUuid(institutionId) || offerSubjectIds.length === 0 || offerClassIds.length === 0 || !offerSessionId) {
      setError("Choose at least one subject, at least one class and an academic session.");
      return;
    }
    setOfferSaving(true);
    setError(null);
    setOfferNotice("");
    const subjectName = (id: string) => subjects.find((item) => item.subjectId === id)?.subjectName ?? "Subject";
    const className = (id: string) => schoolClasses.find((item) => item.classId === id)?.className ?? "Class";
    const failed: string[] = [];
    let added = 0;
    try {
      for (const pair of offeringPlan.fresh) {
        try {
          await institutionService.createCourseOffering(tenantId, institutionId, {
            subjectId: pair.subjectId,
            classId: pair.classId,
            academicSessionId: offerSessionId,
          });
          added += 1;
        } catch (err) {
          failed.push(`${subjectName(pair.subjectId)} in ${className(pair.classId)}: ${getApiErrorMessage(err)}`);
        }
      }
      setOfferSubjectIds([]);
      setOfferClassIds([]);
      const skippedText = offeringPlan.skipped ? ` ${offeringPlan.skipped} were already added, so they were skipped.` : "";
      setOfferNotice(`Added ${added} subject${added === 1 ? "" : "s"} to classes.${skippedText}`);
      if (failed.length) setError(`${failed.length} could not be added. ${failed.join(" ")}`);
      await loadStructureFor(institutionId);
    } finally {
      setOfferSaving(false);
    }
  };

  const subjectNameOf = (id: string) => subjects.find((item) => item.subjectId === id)?.subjectName ?? "Subject";
  const classNameOf = (id: string | null) => schoolClasses.find((item) => item.classId === id)?.className ?? "Class";

  const loadCurriculumVersions = async (programId: string = selectedProgramId) => {
    if (!isValidUuid(institutionId) || !programId) {
      setCurriculumError("Choose an institution and program before loading curriculum history.");
      return;
    }
    setCurriculumBusy(true);
    setCurriculumError("");
    try {
      // FE-ERROR-007: the version is saved; a failed refresh must not read as a failed save.
      try {
        setCurriculumVersions(
          await institutionService.listCurriculumVersions(
            tenantId,
            institutionId,
            programId,
          ),
        );
      } catch {
        setCurriculumError(
          "Saved, but the list could not be refreshed. Reload the page to see it.",
        );
      }
    } catch (cause) {
      setCurriculumError(getApiErrorMessage(cause));
      setCurriculumVersions([]);
    } finally {
      setCurriculumBusy(false);
    }
  };

  const createCurriculumVersion = async (event: FormEvent) => {
    event.preventDefault();
    if (!selectedProgramId || !curriculumEffectiveFrom) {
      setCurriculumError("Choose a program and effective-from date.");
      return;
    }
    let curriculumJson: Record<string, unknown>;
    try {
      curriculumJson = curriculumJsonDraft as Record<string, unknown>;
    } catch {
      setCurriculumError("Curriculum must contain a valid structured document.");
      return;
    }
    if (curriculumEffectiveTo && curriculumEffectiveTo < curriculumEffectiveFrom) {
      setCurriculumError("Effective-to date must be on or after effective-from date.");
      return;
    }
    setCurriculumBusy(true);
    setCurriculumError("");
    try {
      await institutionService.createCurriculumVersion(tenantId, institutionId, selectedProgramId, {
        curriculumJson,
        effectiveFrom: curriculumEffectiveFrom,
        effectiveTo: curriculumEffectiveTo || null,
      });
      setCurriculumVersions(
        await institutionService.listCurriculumVersions(tenantId, institutionId, selectedProgramId),
      );
    } catch (cause) {
      setCurriculumError(getApiErrorMessage(cause));
    } finally {
      setCurriculumBusy(false);
    }
  };

  const loadProgramYears = async (programId: string = selectedProgramId) => {
    if (!isValidUuid(institutionId) || !programId) {
      setCatalogError("Choose an institution and program before loading program years.");
      return;
    }
    setCatalogBusy(true);
    setCatalogError(null);
    try {
      const items = await institutionService.listProgramYears(
        tenantId,
        institutionId,
        programId,
      );
      setProgramYears(items);
      setSelectedProgramYearId(items[0]?.programYearId ?? "");
      setSemesters(
        items[0]
          ? await institutionService.listSemesters(tenantId, institutionId, items[0].programYearId)
          : [],
      );
    } catch (cause) {
      setCatalogError(getApiErrorMessage(cause));
      setProgramYears([]);
      setSemesters([]);
    } finally {
      setCatalogBusy(false);
    }
  };

  const createProgramYear = async (event: FormEvent) => {
    event.preventDefault();
    const yearNumber = Number(programYearDraft.yearNumber);
    if (
      !selectedProgramId ||
      !Number.isInteger(yearNumber) ||
      yearNumber < 1 ||
      !programYearDraft.label.trim()
    ) {
      setCatalogError("Choose a program and enter a valid year number and label.");
      return;
    }
    setCatalogBusy(true);
    setCatalogError(null);
    try {
      const created = await institutionService.createProgramYear(
        tenantId,
        institutionId,
        selectedProgramId,
        {
          yearNumber,
          label: programYearDraft.label.trim(),
        },
      );
      try {
        const items = await institutionService.listProgramYears(
          tenantId,
          institutionId,
          selectedProgramId,
        );
        setProgramYears(items);
        setSelectedProgramYearId(created.programYearId);
        setSemesters(
          await institutionService.listSemesters(tenantId, institutionId, created.programYearId),
        );
      } catch {
        setCatalogError("Saved, but the list could not be refreshed. Reload the page to see it.");
      }
    } catch (cause) {
      setCatalogError(getApiErrorMessage(cause));
    } finally {
      setCatalogBusy(false);
    }
  };

  const selectProgramYear = async (programYearId: string) => {
    setSelectedProgramYearId(programYearId);
    setCatalogBusy(true);
    setCatalogError(null);
    try {
      setSemesters(await institutionService.listSemesters(tenantId, institutionId, programYearId));
    } catch (cause) {
      setCatalogError(getApiErrorMessage(cause));
      setSemesters([]);
    } finally {
      setCatalogBusy(false);
    }
  };

  const createSemester = async (event: FormEvent) => {
    event.preventDefault();
    const semesterNumber = Number(semesterDraft.semesterNumber);
    if (
      !selectedProgramYearId ||
      !Number.isInteger(semesterNumber) ||
      semesterNumber < 1 ||
      !semesterDraft.label.trim() ||
      !semesterDraft.startDate ||
      !semesterDraft.endDate
    ) {
      setCatalogError(
        "Choose a program year and provide a number, label, start date and end date.",
      );
      return;
    }
    if (semesterDraft.endDate < semesterDraft.startDate) {
      setCatalogError("Semester end date must be on or after its start date.");
      return;
    }
    setCatalogBusy(true);
    setCatalogError(null);
    try {
      await institutionService.createSemester(tenantId, institutionId, selectedProgramYearId, {
        semesterNumber,
        label: semesterDraft.label.trim(),
        startDate: semesterDraft.startDate,
        endDate: semesterDraft.endDate,
      });
      try {
        setSemesters(
          await institutionService.listSemesters(tenantId, institutionId, selectedProgramYearId),
        );
      } catch {
        setCatalogError("Saved, but the list could not be refreshed. Reload the page to see it.");
      }
    } catch (cause) {
      setCatalogError(getApiErrorMessage(cause));
    } finally {
      setCatalogBusy(false);
    }
  };

  const saveStructureRecord = async (
    record: EditableStructureRecord,
    draft: StructureEditDraft,
  ) => {
    if (!isValidUuid(institutionId) || !record.item.rowVersion) {
      setEditError(
        "The current record version is unavailable. Reload the structure before editing.",
      );
      return;
    }
    setEditSubmitting(true);
    setEditError("");
    try {
      if (record.kind === "department") {
        if (!draft.code.trim() || !draft.name.trim())
          throw new Error("Department code and name are required.");
        await institutionService.updateDepartment(
          tenantId,
          institutionId,
          record.item.departmentId,
          record.item.rowVersion,
          {
            departmentCode: draft.code.trim(),
            departmentName: draft.name.trim(),
          },
        );
      } else if (record.kind === "program") {
        const durationYears = Number(draft.durationYears);
        const semestersPerYear = Number(draft.semestersPerYear);
        if (
          !draft.departmentId ||
          !draft.code.trim() ||
          !draft.name.trim() ||
          !Number.isInteger(durationYears) ||
          durationYears < 1 ||
          durationYears > 10 ||
          !Number.isInteger(semestersPerYear) ||
          semestersPerYear < 1 ||
          semestersPerYear > 6
        ) {
          throw new Error(
            "Enter a department, program code and name, and valid duration/semester counts.",
          );
        }
        await institutionService.updateProgram(
          tenantId,
          institutionId,
          record.item.programId,
          record.item.rowVersion,
          {
            departmentId: draft.departmentId,
            programCode: draft.code.trim(),
            programName: draft.name.trim(),
            durationYears,
            semestersPerYear,
          },
        );
      } else if (record.kind === "class") {
        const displayOrder = Number(draft.displayOrder);
        if (!draft.name.trim() || !Number.isInteger(displayOrder) || displayOrder < 0)
          throw new Error("Enter a class name.");
        await institutionService.updateSchoolClass(
          tenantId,
          institutionId,
          record.item.classId,
          record.item.rowVersion,
          {
            className: draft.name.trim(),
            displayOrder,
          },
        );
      } else {
        const capacity = draft.capacity.trim() ? Number(draft.capacity) : undefined;
        if (
          !draft.name.trim() ||
          !draft.classId ||
          !draft.academicSessionId ||
          (capacity !== undefined &&
            (!Number.isInteger(capacity) || capacity < 1 || capacity > 10000))
        ) {
          throw new Error(
            "Enter a section name, class, academic session and valid optional capacity.",
          );
        }
        await institutionService.updateSection(
          tenantId,
          institutionId,
          record.item.sectionId,
          record.item.rowVersion,
          {
            sectionName: draft.name.trim(),
            classId: draft.classId,
            academicSessionId: draft.academicSessionId,
            capacity,
            semesterId: record.item.semesterId,
          },
        );
      }
      setEditingRecord(null);
      await loadStructureFor(institutionId);
    } catch (cause) {
      setEditError(getApiErrorMessage(cause));
    } finally {
      setEditSubmitting(false);
    }
  };

  const archiveStructureRecord = async () => {
    if (!archiveTarget || !isValidUuid(institutionId)) return;
    if (!archiveTarget.rowVersion) {
      setArchiveError(
        "The current record version is unavailable. Reload the structure before archiving.",
      );
      return;
    }
    setArchiveBusy(true);
    setArchiveError("");
    try {
      if (archiveTarget.kind === "department")
        await institutionService.archiveDepartment(
          tenantId,
          institutionId,
          archiveTarget.id,
          archiveTarget.rowVersion,
        );
      else if (archiveTarget.kind === "program")
        await institutionService.archiveProgram(
          tenantId,
          institutionId,
          archiveTarget.id,
          archiveTarget.rowVersion,
        );
      else if (archiveTarget.kind === "class")
        await institutionService.archiveSchoolClass(
          tenantId,
          institutionId,
          archiveTarget.id,
          archiveTarget.rowVersion,
        );
      else
        await institutionService.archiveSection(
          tenantId,
          institutionId,
          archiveTarget.id,
          archiveTarget.rowVersion,
        );
      setArchiveTarget(null);
      await loadStructureFor(institutionId);
    } catch (cause) {
      setArchiveError(getApiErrorMessage(cause));
    } finally {
      setArchiveBusy(false);
    }
  };

  const openHodAssignment = async (department: DepartmentItem) => {
    setHodDepartment(department);
    setHodStaffAssignmentId("");
    setHodTeachers([]);
    setHodTeachersLoaded(false);
    setHodError("");
    try {
      const teachers = await staffService.teacherLookup(
        tenantId,
        institutionId,
        "HOD_ASSIGN",
        department.departmentId,
      );
      setHodTeachers(teachers);
      setHodTeachersLoaded(true);
    } catch (cause) {
      setHodError(getApiErrorMessage(cause));
    }
  };

  const submitHodAssignment = async (event: FormEvent) => {
    event.preventDefault();
    if (!hodDepartment || !isValidUuid(hodStaffAssignmentId)) {
      setHodError("Select an active faculty member for this department.");
      return;
    }
    setHodBusy(true);
    setHodError("");
    try {
      await setupService.assignHod(
        tenantId,
        hodDepartment.departmentId,
        hodStaffAssignmentId,
        hodDepartment.rowVersion ?? 1,
      );
      setHodDepartment(null);
      await loadStructureFor(institutionId);
    } catch (cause) {
      setHodError(getApiErrorMessage(cause));
    } finally {
      setHodBusy(false);
    }
  };

  const selectedInst = institutions.find((i) => i.institutionId === institutionId);
  const isSchool = selectedInst?.institutionType === "SCHOOL" || roleCode === "SCHOOL_ADMIN";
  const structureTab = structureTabChoice || (isSchool ? "classes" : "departments");

  const subjectsPanel = (
    <Panel
      title={isSchool ? "School subjects" : "Subjects"}
      description={
        isSchool
          ? "List the subjects your school teaches. Give them to classes and teachers later."
          : "List the subjects your college teaches."
      }
      className="app-structure-data-panel"
    >
      {!isSupportSession && (
        <Form onSubmit={createSubject} className="app-form">
          <div className="app-form-grid">
            <TextField
              id="school-subject-name"
              label="Subject name"
              required
              minLength={2}
              maxLength={200}
              value={subjectNameDraft}
              onChange={(event) => {
                setSubjectNameDraft(event.target.value);
                if (!subjectCodeTouched)
                  setSubjectCodeDraft(
                    suggestSubjectCode(
                      event.target.value,
                      subjects.map((item) => item.subjectCode),
                    ),
                  );
              }}
              placeholder="For example, Mathematics"
            />
            <TextField
              id="school-subject-code"
              label="Short code"
              required
              maxLength={20}
              pattern="[A-Z0-9_.\-]{2,20}"
              patternMessage="Use 2 to 20 capital letters, digits, dots, dashes or underscores."
              value={subjectCodeDraft}
              onChange={(event) => {
                setSubjectCodeTouched(true);
                setSubjectCodeDraft(event.target.value.toUpperCase());
              }}
              placeholder="For example, MATH"
              hint="Filled in from the name. Change it only if you want a different one."
            />
          </div>
          <div className="app-inline-actions">
            <Button type="submit" busy={subjectSaving}>
              Create subject
            </Button>
          </div>
        </Form>
      )}
      {!loading && !error && subjects.length === 0 ? (
        <EmptyState
          title="No subjects yet"
          description="Add the first subject above, for example Mathematics."
        />
      ) : subjects.length > 0 ? (
        <DataTable
          headers={["Subject", "Code", "Status", ...(!isSupportSession ? ["Actions"] : [])]}
          ariaLabel="Subjects"
        >
          {subjects.map((subject) => (
            <tr key={subject.subjectId}>
              <td>
                <strong>{subject.subjectName}</strong>
              </td>
              <td>{subject.subjectCode}</td>
              <td>
                <Badge tone={subject.status === "ACTIVE" ? "success" : "neutral"}>
                  {subject.status === "ACTIVE" ? "Active" : subject.status === "ARCHIVED" ? "Archived" : subject.status}
                </Badge>
              </td>
              {!isSupportSession && (
                <td>
                  <div className="app-inline-actions">
                    {subject.status === "ACTIVE" ? (
                      <>
                        <Button
                          size="sm"
                          variant="secondary"
                          aria-label={`Edit ${subject.subjectName}`}
                          disabled={!subject.rowVersion}
                          onClick={() => setEditingSubject(subject)}
                        >
                          Edit
                        </Button>
                        <Button
                          size="sm"
                          variant="danger"
                          aria-label={`Archive ${subject.subjectName}`}
                          disabled={!subject.rowVersion}
                          onClick={() => setSubjectStatusTarget({ subject, action: "archive" })}
                        >
                          Archive
                        </Button>
                      </>
                    ) : (
                      <Button
                        size="sm"
                        variant="secondary"
                        aria-label={`Restore ${subject.subjectName}`}
                        disabled={!subject.rowVersion}
                        onClick={() => setSubjectStatusTarget({ subject, action: "restore" })}
                      >
                        Restore
                      </Button>
                    )}
                  </div>
                </td>
              )}
            </tr>
          ))}
        </DataTable>
      ) : null}
    </Panel>
  );

  return (
    <div className="app-page">
      <PageHeader
        title={isSchool ? "Classes & structure" : "Academic structure"}
        description={
          isSchool
            ? "Set up your school’s classes, sections and academic sessions."
            : "Set up your college’s academic departments and degree programmes."
        }
      />
      {isSupportSession && (
        <div className="app-structure-support-note">
          <Notice tone="info" inline>
            <strong>Support Inspection Mode:</strong> Viewing read-only academic structure under
            ticket {session?.ticketNumber || ""}. Form creation and edits are disabled.
          </Notice>
        </div>
      )}

      {institutions.length === 1 ? (
        <>
          <div className="app-context-note" role="note">
            <Icon name="building" size={16} />
            <span>
              Institution: <strong>{institutions[0].institutionName}</strong>
            </span>
          </div>
          {error && <Toast variant="error" description={error} />}
        </>
      ) : (
        <Panel
          title="Institution context"
          description="Choose the registered institution whose academic structure you want to manage."
          className="app-structure-context"
        >
          <div className="app-structure-context__body">
            <div className="app-structure-context__selector">
              <SelectField
                id="quick-inst-select"
                label="Choose from registered institutions"
                value={institutionId}
                onChange={(e) => {
                  const val = e.target.value;
                  setInstitutionId(val);
                  setDepartments([]);
                  setPrograms([]);
                  setSchoolClasses([]);
                  setSchoolSections([]);
                  setSchoolSessions([]);
                  if (val && isValidUuid(val)) {
                    void loadStructureFor(val);
                  }
                }}
              >
                <option value="">-- Select an institution --</option>
                {institutions.map((inst, idx) => (
                  <option
                    key={inst.institutionId || inst.institutionCode || idx}
                    value={inst.institutionId}
                  >
                    {inst.institutionName} (
                    {inst.institutionType === "COLLEGE" ? "College" : "School"}) [
                    {inst.institutionCode}]
                  </option>
                ))}
              </SelectField>
            </div>
            <div className="app-structure-context__controls">
              <div className="app-inline-actions">
                <Button
                  type="button"
                  onClick={() => void loadStructure()}
                  busy={loading}
                  disabled={!institutionId}
                >
                  {loading ? "Loading…" : "Load structure"}
                </Button>
              </div>
              {institutions.length === 0 && !error && (
                <Notice tone="warning">
                  No institutions are available in this tenant yet. Create an institution before
                  managing its academic structure.
                </Notice>
              )}
            </div>
            {error && (
              <div className="app-structure-context__error">
                <Toast variant="error" description={error} />
              </div>
            )}
          </div>
        </Panel>
      )}

      {institutionId && (
        <Tabs
          ariaLabel="Academic structure sections"
          items={
            isSchool
              ? [
                  { id: "classes", label: "Classes and sections", count: schoolClasses.length },
                  { id: "subjects", label: "Subjects", count: subjects.length },
                  { id: "bell", label: "Bell schedule" },
                  { id: "groups", label: "Subject groups" },
                ]
              : [
                  { id: "departments", label: "Departments", count: departments.length },
                  { id: "programmes", label: "Programmes", count: programs.length },
                  { id: "subjects", label: "Subjects", count: subjects.length },
                  { id: "curriculum", label: "Curriculum" },
                  { id: "semesters", label: "Years & semesters" },
                  { id: "periods", label: "Period timings" },
                  { id: "groups", label: "Subject groups" },
                ]
          }
          activeId={structureTab}
          onChange={setStructureTab}
        />
      )}

      {isSchool && institutionId && (
        <>
          <div
            role="tabpanel"
            id="structure-panel-classes"
            aria-labelledby="tab-classes"
            hidden={structureTab !== "classes"}
            className="app-stack"
          >
            <Panel
              title="Classes and sections"
              description="Add a class with its sections in one step. Use the arrows to change the order classes appear in. Click a section to rename it or change its size."
              className="app-structure-data-panel"
            >
              {!isSupportSession && (
                <div className="app-form">
                  <Form onSubmit={createSchoolClass}>
                    <div className="app-form-grid">
                      <TextField
                        id="school-class-name"
                        label="Class or grade name"
                        required
                        maxLength={30}
                        value={classNameDraft}
                        onChange={(event) => setClassNameDraft(event.target.value)}
                        placeholder="For example, Grade 1"
                      />
                      <TextField
                        id="school-class-section-count"
                        label="Number of sections"
                        type="number"
                        min={0}
                        max={MAX_BULK_SECTIONS}
                        step={1}
                        value={sectionCountDraft}
                        onChange={(event) => setSectionCountDraft(event.target.value)}
                        hint="Use 0 to add the class only."
                      />
                      <SelectField
                        id="school-class-section-style"
                        label="Name sections as"
                        value={sectionStyleDraft}
                        onChange={(event) => setSectionStyleDraft(event.target.value as SectionStyle)}
                      >
                        <option value="letters">Letters (A, B, C)</option>
                        <option value="numbers">Numbers (1, 2, 3)</option>
                      </SelectField>
                      <TextField
                        id="school-class-section-size"
                        label="Students per section"
                        type="number"
                        min={1}
                        max={10000}
                        step={1}
                        value={sectionSizeDraft}
                        onChange={(event) => setSectionSizeDraft(event.target.value)}
                        hint="You can change each section later."
                      />
                    </div>
                    {!currentSessionId && (
                      <Notice tone="warning">
                        Sections belong to an academic year, and none exists yet. You can add classes now and their
                        sections later.{" "}
                        <Button type="button" size="sm" variant="secondary" onClick={() => navigate("/calendar?tab=years")}>
                          Create academic year
                        </Button>
                      </Notice>
                    )}
                    {classNameDraft.trim() && Number(sectionCountDraft) > 0 && (
                      <p className="app-hint">
                        Will add {classNameDraft.trim()} with sections{" "}
                        {autoSectionNames(Number(sectionCountDraft), sectionStyleDraft).join(", ")}
                        {currentSessionId
                          ? ` for ${schoolSessions.find((item) => item.academicSessionId === currentSessionId)?.sessionLabel ?? "the current year"}.`
                          : ". Create the academic year first to add sections."}
                      </p>
                    )}
                    <div className="app-inline-actions">
                      <Button type="submit" busy={classSaving}>
                        Add class
                      </Button>
                    </div>
                  </Form>
                </div>
              )}
              {(loading || structureLoadedFor !== institutionId) && schoolClasses.length === 0 && !error ? (
                <SkeletonTable rows={4} columns={4} />
              ) : null}
              {!loading && !error && structureLoadedFor === institutionId && schoolClasses.length === 0 ? (
                <EmptyState
                  title="No classes yet"
                  description="Add the first class or grade, with its sections, using the form above."
                />
              ) : schoolClasses.length > 0 ? (
                <DataTable
                  headers={[
                    ...(!isSupportSession ? ["Order"] : []),
                    "Class or grade",
                    "Sections",
                    "Status",
                    ...(!isSupportSession ? ["Actions"] : []),
                  ]}
                  ariaLabel="Classes and sections"
                >
                  {sortClasses(schoolClasses).map((schoolClass, index, ordered) => (
                    <tr key={schoolClass.classId}>
                      {!isSupportSession && (
                        <td>
                          <div className="app-inline-actions">
                            <Button
                              size="sm"
                              variant="tertiary"
                              aria-label={`Move ${schoolClass.className} up`}
                              title="Move up"
                              disabled={index === 0 || movingClassId !== null}
                              onClick={() => void moveClass(index, -1)}
                            >
                              ↑
                            </Button>
                            <Button
                              size="sm"
                              variant="tertiary"
                              aria-label={`Move ${schoolClass.className} down`}
                              title="Move down"
                              disabled={index === ordered.length - 1 || movingClassId !== null}
                              onClick={() => void moveClass(index, 1)}
                            >
                              ↓
                            </Button>
                          </div>
                        </td>
                      )}
                      <td>
                        <strong>{schoolClass.className}</strong>
                      </td>
                      <td>
                        <div className="app-inline-actions">
                          {sectionsOf(schoolClass.classId).length === 0 && (
                            <span className="app-hint">No sections</span>
                          )}
                          {sectionsOf(schoolClass.classId).map((section) =>
                            isSupportSession ? (
                              <Link
                                key={section.sectionId}
                                to={`/admin/setup/structure/${institutionId}/sections/${section.sectionId}`}
                              >
                                {section.sectionName}
                              </Link>
                            ) : (
                              <Button
                                key={section.sectionId}
                                size="sm"
                                variant="secondary"
                                aria-label={`Edit section ${section.sectionName} of ${schoolClass.className}`}
                                title={`Section ${section.sectionName}, ${section.capacity ?? "no limit"} students. Click to edit.`}
                                onClick={() => {
                                  setEditError("");
                                  setEditingRecord({ kind: "section", item: section });
                                }}
                              >
                                {section.sectionName}
                                {section.capacity ? ` · ${section.capacity}` : ""}
                              </Button>
                            ),
                          )}
                          {!isSupportSession && schoolClass.status === "ACTIVE" && (
                            <Button
                              size="sm"
                              variant="tertiary"
                              busy={addingSectionFor === schoolClass.classId}
                              disabled={addingSectionFor !== null}
                              aria-label={`Add a section to ${schoolClass.className}`}
                              onClick={() => void addNextSection(schoolClass)}
                            >
                              + Section
                            </Button>
                          )}
                        </div>
                      </td>
                      <td>
                        <Badge tone={schoolClass.status === "ACTIVE" ? "success" : "neutral"}>
                          {schoolClass.status === "ACTIVE" ? "Active" : schoolClass.status}
                        </Badge>
                      </td>
                      {!isSupportSession && (
                        <td>
                          <div className="app-inline-actions">
                            <Button
                              size="sm"
                              variant="secondary"
                              aria-label={`Edit ${schoolClass.className}`}
                              onClick={() => {
                                setEditError("");
                                setEditingRecord({ kind: "class", item: schoolClass });
                              }}
                            >
                              Edit
                            </Button>
                            <Button
                              size="sm"
                              variant="danger"
                              disabled={!schoolClass.rowVersion || schoolClass.status !== "ACTIVE"}
                              onClick={() => {
                                setArchiveError("");
                                setArchiveTarget({
                                  kind: "class",
                                  id: schoolClass.classId,
                                  name: schoolClass.className,
                                  rowVersion: schoolClass.rowVersion,
                                });
                              }}
                            >
                              Archive
                            </Button>
                          </div>
                        </td>
                      )}
                    </tr>
                  ))}
                </DataTable>
              ) : null}
            </Panel>
            {!isSupportSession && (
              <div className="app-inline-actions">
                <Button type="button" onClick={() => setStructureTab("subjects")}>
                  Next: add subjects
                </Button>
              </div>
            )}
          </div>

          <div
            role="tabpanel"
            id="structure-panel-subjects"
            aria-labelledby="tab-subjects"
            hidden={structureTab !== "subjects"}
            className="app-stack"
          >
            {subjectsPanel}
            {structureTab === "subjects" && (
              <Panel
                title="Teach a subject in a class"
                description="Choose which classes learn each subject. Exams, the timetable and teacher allocation use this list."
                className="app-structure-data-panel"
              >
                {offerNotice && <Notice tone="success">{offerNotice}</Notice>}
                {!isSupportSession && (
                  <Form onSubmit={createOffering} className="app-form">
                    <div className="app-form-grid">
                      <MultiSelectField
                        id="offer-subject"
                        label="Subjects"
                        required
                        placeholder="Type to search subjects"
                        options={subjects
                          .filter((item) => item.status === "ACTIVE")
                          .map((item) => ({ value: item.subjectId, label: item.subjectName }))}
                        selected={offerSubjectIds}
                        onChange={setOfferSubjectIds}
                        emptyText="Create a subject first."
                        disabled={offerSaving}
                        className="app-form-grid__full"
                      />
                      <MultiSelectField
                        id="offer-class"
                        label="Classes"
                        className="app-form-grid__full"
                        required
                        placeholder="Type to search classes"
                        options={sortClasses(schoolClasses)
                          .filter((item) => item.status === "ACTIVE")
                          .map((item) => ({ value: item.classId, label: item.className }))}
                        selected={offerClassIds}
                        onChange={setOfferClassIds}
                        emptyText="Create a class first."
                        disabled={offerSaving}
                      />
                      <SelectField
                        id="offer-session"
                        label="Academic session"
                        required
                        value={offerSessionId}
                        onChange={(event) => setOfferSessionId(event.target.value)}
                      >
                        <option value="">Choose a session</option>
                        {schoolSessions.map((item) => (
                          <option key={item.academicSessionId} value={item.academicSessionId}>
                            {item.sessionLabel}
                          </option>
                        ))}
                      </SelectField>
                    </div>
                    <div className="app-inline-actions">
                      <Button
                        type="submit"
                        busy={offerSaving}
                        disabled={offeringPlan.fresh.length === 0 || !offerSessionId}
                      >
                        {offeringPlan.fresh.length > 1
                          ? `Add ${offeringPlan.fresh.length} subject-class pairs`
                          : "Add to class"}
                      </Button>
                    </div>
                  </Form>
                )}
                {offerings.filter((item) => item.academicSessionId === offerSessionId).length === 0 ? (
                  <EmptyState
                    title="No subject is taught in a class yet"
                    description="Choose subjects and classes above, for example Mathematics in Class 1."
                  />
                ) : (
                  <DataTable
                    headers={[
                      "Class",
                      `Subjects taught in ${schoolSessions.find((item) => item.academicSessionId === offerSessionId)?.sessionLabel ?? "this year"}`,
                      ...(!isSupportSession ? ["Actions"] : []),
                    ]}
                    ariaLabel="Subjects taught in each class"
                  >
                    {sortClasses(schoolClasses)
                      .map((schoolClass) => ({
                        schoolClass,
                        items: offerings
                          .filter((item) => item.classId === schoolClass.classId && item.academicSessionId === offerSessionId)
                          .sort((x, y) => subjectNameOf(x.subjectId).localeCompare(subjectNameOf(y.subjectId))),
                      }))
                      .filter((row) => row.items.length > 0)
                      .map(({ schoolClass, items }) => (
                        <tr key={schoolClass.classId}>
                          <td>
                            <strong>{schoolClass.className}</strong>
                          </td>
                          <td>
                            {items.map((offering) => subjectNameOf(offering.subjectId)).join(", ")}
                          </td>
                          {!isSupportSession && (
                            <td>
                              <Button
                                size="sm"
                                variant="secondary"
                                aria-label={`Edit subjects for ${schoolClass.className}`}
                                onClick={() => setEditingSubjectsFor(schoolClass.classId)}
                              >
                                Edit
                              </Button>
                            </td>
                          )}
                        </tr>
                      ))}
                  </DataTable>
                )}
              </Panel>
            )}
            <div className="app-inline-actions">
              <Button type="button" variant="secondary" onClick={() => setStructureTab("classes")}>
                Back: classes and sections
              </Button>
              <Button type="button" onClick={() => setStructureTab("bell")}>
                Next: bell schedule
              </Button>
            </div>
          </div>
          {structureTab === "bell" && (
            <div role="tabpanel" id="structure-panel-bell" aria-labelledby="tab-bell" className="app-stack">
              {selectedInst && institutionId && (
                <AcademicSchedulePanel
                  tenantId={tenantId}
                  institution={selectedInst}
                  schoolClasses={schoolClasses}
                  programs={programs}
                  readOnly={isSupportSession}
                  onAddClasses={() => setStructureTab("classes")}
                />
              )}
              <Panel
                title="What next"
                description="Back to the setup guide, or continue with teachers and the calendar."
                className="app-structure-shortcuts"
              >
                <div className="app-structure-shortcuts__links">
                  <Link to="/admin/setup/guide">Back to the setup guide</Link>
                  <Link to="/admin/setup/class-teacher">Assign class teachers</Link>
                  <Link to="/admin/setup/weekly-off">Configure weekly off</Link>
                  <Link to="/admin/setup/calendar-events">Manage academic sessions and calendar events</Link>
                </div>
              </Panel>
            </div>
          )}
        </>
      )}

      {institutionId && !isSchool && (
        <>
          {structureTab === "subjects" && (
            <div
              role="tabpanel"
              id="structure-panel-subjects"
              aria-labelledby="tab-subjects"
              className="app-stack"
            >
              {subjectsPanel}
            </div>
          )}
          <div
            role="tabpanel"
            id="structure-panel-departments"
            aria-labelledby="tab-departments"
            hidden={structureTab !== "departments"}
            className="app-stack"
          >
            {/* Departments Panel */}
            <Panel
              title="Academic Departments"
              description="Organise departments, faculty leadership and student groups."
              action={
                !isSupportSession ? (
                  <Button type="button" onClick={() => setShowAddDept(true)}>
                    Add Department
                  </Button>
                ) : undefined
              }
              className="app-structure-data-panel"
            >
              <div className="app-structure-panel-body">
                {departments.length === 0 ? (
                  <EmptyState
                    title="No departments yet"
                    description="Add the first academic department to start organising programmes and faculty."
                  />
                ) : (
                  <DataTable
                    headers={[
                      "Code",
                      "Department name",
                      "Faculty",
                      "Students",
                      "Status",
                      "HOD",
                      ...(!isSupportSession ? ["Actions"] : []),
                    ]}
                    ariaLabel="Departments"
                  >
                    {departments.map((d) => (
                      <tr key={d.departmentId}>
                        <td>
                          <strong>
                            <code>{d.departmentCode}</code>
                          </strong>
                        </td>
                        <td>
                          <Link
                            to={`/admin/setup/structure/${institutionId}/departments/${d.departmentId}`}
                          >
                            {d.departmentName}
                          </Link>
                        </td>
                        <td>{d.facultyCount ?? 0}</td>
                        <td>{d.studentCount ?? 0}</td>
                        <td>
                          <Badge tone={d.status === "ACTIVE" ? "success" : "neutral"}>
                            {d.status}
                          </Badge>
                        </td>
                        <td>{d.hodStaffAssignmentId ? d.hodName || "Assigned" : "No HOD yet"}</td>
                        {!isSupportSession && (
                          <td>
                            <div className="app-inline-actions">
                              <Button
                                size="sm"
                                variant="secondary"
                                onClick={() => {
                                  setEditError("");
                                  setEditingRecord({ kind: "department", item: d });
                                }}
                              >
                                Edit
                              </Button>
                              <Button
                                size="sm"
                                variant="secondary"
                                onClick={() => void openHodAssignment(d)}
                              >
                                {d.hodStaffAssignmentId ? "Change HOD" : "Assign HOD"}
                              </Button>
                              <Button
                                size="sm"
                                variant="danger"
                                disabled={!d.rowVersion}
                                onClick={() => {
                                  setArchiveError("");
                                  setArchiveTarget({
                                    kind: "department",
                                    id: d.departmentId,
                                    name: d.departmentName,
                                    rowVersion: d.rowVersion,
                                  });
                                }}
                              >
                                Archive
                              </Button>
                            </div>
                          </td>
                        )}
                      </tr>
                    ))}
                  </DataTable>
                )}
              </div>
            </Panel>

            {hodDepartment && (
              <Modal
                isOpen
                onClose={() => setHodDepartment(null)}
                size="md"
                title={`${hodDepartment.hodStaffAssignmentId ? "Change" : "Assign"} HOD — ${hodDepartment.departmentName}`}
                description="Choose an active faculty assignment in this department. The server validates institution and department scope."
              >
                <Form onSubmit={submitHodAssignment} className="app-form">
                  {hodTeachersLoaded && hodTeachers.length === 0 ? (
                    <NoDepartmentFaculty />
                  ) : (
                    <PersonPicker
                      label="Faculty member"
                      value={hodStaffAssignmentId}
                      options={hodTeachers.map((teacher) => ({
                        id: teacher.staffAssignmentId,
                        name: teacher.fullName,
                        designation: teacher.designation,
                        department: teacher.departmentName ?? undefined,
                      }))}
                      onChange={setHodStaffAssignmentId}
                    />
                  )}
                  {hodError && <Notice tone="danger">{hodError}</Notice>}
                  <footer className="app-modal__footer">
                    <Button
                      type="button"
                      variant="secondary"
                      disabled={hodBusy}
                      onClick={() => setHodDepartment(null)}
                    >
                      Cancel
                    </Button>
                    <Button type="submit" busy={hodBusy} disabled={!hodStaffAssignmentId}>
                      Save HOD assignment
                    </Button>
                  </footer>
                </Form>
              </Modal>
            )}
          </div>

          <div
            role="tabpanel"
            id="structure-panel-programmes"
            aria-labelledby="tab-programmes"
            hidden={structureTab !== "programmes"}
            className="app-stack"
          >
            {/* Programs Panel */}
            <Panel
              title="Degree Programs"
              description="Manage degree and certification programmes within academic departments."
              action={
                !isSupportSession ? (
                  <Button
                    type="button"
                    disabled={departments.length === 0}
                    onClick={() => setShowAddProg(true)}
                    title={departments.length === 0 ? "Create a department first" : ""}
                  >
                    Add Program
                  </Button>
                ) : undefined
              }
              className="app-structure-data-panel"
            >
              <div className="app-structure-panel-body">
                {programs.length === 0 ? (
                  <EmptyState
                    title="No degree programmes yet"
                    description={
                      departments.length === 0
                        ? "Create a department before adding a degree programme."
                        : "Add the first degree or certification programme for this institution."
                    }
                  />
                ) : (
                  <DataTable
                    headers={[
                      "Program code",
                      "Program name",
                      "Duration",
                      "Semesters per year",
                      "Status",
                      ...(!isSupportSession ? ["Actions"] : []),
                    ]}
                    ariaLabel="Programs"
                  >
                    {programs.map((p) => (
                      <tr key={p.programId}>
                        <td>
                          <strong>
                            <code>{p.programCode}</code>
                          </strong>
                        </td>
                        <td>
                          <Link
                            to={`/admin/setup/structure/${institutionId}/programs/${p.programId}`}
                          >
                            {p.programName}
                          </Link>
                        </td>
                        <td>
                          {p.durationYears} {p.durationYears === 1 ? "Year" : "Years"}
                        </td>
                        <td>{p.semestersPerYear}</td>
                        <td>
                          <Badge tone={p.status === "ACTIVE" ? "success" : "neutral"}>
                            {p.status}
                          </Badge>
                        </td>
                        {!isSupportSession && (
                          <td>
                            <div className="app-inline-actions">
                              <Button
                                size="sm"
                                variant="secondary"
                                onClick={() => {
                                  setEditError("");
                                  setEditingRecord({ kind: "program", item: p });
                                }}
                              >
                                Edit
                              </Button>
                              <Button
                                size="sm"
                                variant="danger"
                                disabled={!p.rowVersion}
                                onClick={() => {
                                  setArchiveError("");
                                  setArchiveTarget({
                                    kind: "program",
                                    id: p.programId,
                                    name: p.programName,
                                    rowVersion: p.rowVersion,
                                  });
                                }}
                              >
                                Archive
                              </Button>
                            </div>
                          </td>
                        )}
                      </tr>
                    ))}
                  </DataTable>
                )}
              </div>
            </Panel>
          </div>

          <div
            role="tabpanel"
            id="structure-panel-curriculum"
            aria-labelledby="tab-curriculum"
            hidden={structureTab !== "curriculum"}
            className="app-stack"
          >
            <Panel
              title="Curriculum version history"
              description="Curriculum snapshots are append-only. Each change creates a new numbered version with an effective date range."
              className="app-structure-advanced-panel"
            >
              {curriculumError && <Notice tone="danger">{curriculumError}</Notice>}
              <div className="app-form">
                <SelectField
                  id="curriculum-program"
                  label="Program"
                  value={selectedProgramId}
                  onChange={(event) => {
                    setSelectedProgramId(event.target.value);
                    setCurriculumVersions([]);
                    setCurriculumError("");
                    if (event.target.value) void loadCurriculumVersions(event.target.value);
                  }}
                >
                  <option value="">Choose a program</option>
                  {programs.map((program) => (
                    <option key={program.programId} value={program.programId}>
                      {program.programName}
                    </option>
                  ))}
                </SelectField>
                <div className="app-inline-actions">
                  <Button
                    type="button"
                    variant="secondary"
                    busy={curriculumBusy}
                    disabled={!selectedProgramId}
                    onClick={() => void loadCurriculumVersions()}
                  >
                    Load curriculum history
                  </Button>
                </div>
                {!isSupportSession && (
                  <Form onSubmit={createCurriculumVersion}>
                    <JsonDocumentBuilder
                      title="Curriculum document"
                      description="Build the curriculum snapshot using structured fields and lists."
                      value={curriculumJsonDraft}
                      onChange={setCurriculumJsonDraft}
                      hideAddField
                    />
                    <div className="app-form-grid">
                      <TextField
                        id="curriculum-effective-from"
                        label="Effective from"
                        type="date"
                        required
                        value={curriculumEffectiveFrom}
                        onChange={(event) => setCurriculumEffectiveFrom(event.target.value)}
                      />
                      <TextField
                        id="curriculum-effective-to"
                        label="Effective to"
                        type="date"
                        value={curriculumEffectiveTo}
                        onChange={(event) => setCurriculumEffectiveTo(event.target.value)}
                      />
                    </div>
                    <div className="app-inline-actions">
                      <Button type="submit" busy={curriculumBusy} disabled={!selectedProgramId}>
                        Create immutable version
                      </Button>
                    </div>
                  </Form>
                )}
                {curriculumVersions.length === 0 ? (
                  <EmptyState
                    title="No curriculum versions"
                    description="Load the program history or create the first curriculum snapshot."
                  />
                ) : (
                  <div className="app-stack">
                    {curriculumVersions.map((version) => (
                      <div key={version.programCurriculumVersionId} className="app-list-row">
                        <div>
                          <strong>Version {version.versionNumber}</strong>
                          <div>
                            {version.effectiveFrom} – {version.effectiveTo ?? "Open-ended"}
                          </div>
                        </div>
                        <details>
                          <summary>View snapshot</summary>
                          <pre className="app-structure-json">
                            {JSON.stringify(version.curriculumJson, null, 2)}
                          </pre>
                        </details>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </Panel>
          </div>

          <div
            role="tabpanel"
            id="structure-panel-semesters"
            aria-labelledby="tab-semesters"
            hidden={structureTab !== "semesters"}
            className="app-stack"
          >
            <Panel
              title="Program years and semester calendar"
              description="Set up the years and semesters of the program, with their dates. Term dates cannot overlap with other terms in your institution."
              className="app-structure-advanced-panel"
            >
              {catalogError && <Toast variant="error" description={catalogError} />}
              <div className="app-form">
                <div className="app-form-grid">
                  <SelectField
                    id="catalog-program"
                    label="Program"
                    value={selectedProgramId}
                    onChange={(event) => {
                      setSelectedProgramId(event.target.value);
                      setProgramYears([]);
                      setSelectedProgramYearId("");
                      setSemesters([]);
                      setCurriculumVersions([]);
                      setCurriculumError("");
                      if (event.target.value) void loadProgramYears(event.target.value);
                    }}
                  >
                    <option value="">Choose a program</option>
                    {programs.map((program) => (
                      <option key={program.programId} value={program.programId}>
                        {program.programName}
                      </option>
                    ))}
                  </SelectField>
                  <div className="app-inline-actions">
                    <Button
                      type="button"
                      variant="secondary"
                      busy={catalogBusy}
                      disabled={!selectedProgramId}
                      onClick={() => void loadProgramYears()}
                    >
                      Load program years
                    </Button>
                  </div>
                </div>
                {!isSupportSession && (
                  <Form onSubmit={createProgramYear}>
                    <div className="app-form-grid">
                      <TextField
                        id="program-year-number"
                        label="Year number"
                        type="number"
                        min={1}
                        max={10}
                        step={1}
                        required
                        value={programYearDraft.yearNumber}
                        onChange={(event) =>
                          setProgramYearDraft({
                            ...programYearDraft,
                            yearNumber: event.target.value,
                          })
                        }
                      />
                      <TextField
                        id="program-year-label"
                        label="Year label"
                        required
                        maxLength={30}
                        value={programYearDraft.label}
                        onChange={(event) =>
                          setProgramYearDraft({ ...programYearDraft, label: event.target.value })
                        }
                      />
                    </div>
                    <div className="app-inline-actions">
                      <Button type="submit" busy={catalogBusy} disabled={!selectedProgramId}>
                        Create program year
                      </Button>
                    </div>
                  </Form>
                )}
                {programYears.length > 0 && (
                  <>
                    <SelectField
                      id="program-year-select"
                      label="Program year"
                      value={selectedProgramYearId}
                      onChange={(event) => void selectProgramYear(event.target.value)}
                    >
                      {programYears.map((year) => (
                        <option key={year.programYearId} value={year.programYearId}>
                          {year.label}
                        </option>
                      ))}
                    </SelectField>
                    {!isSupportSession && (
                      <Form onSubmit={createSemester}>
                        <div className="app-form-grid">
                          <TextField
                            id="semester-number"
                            label="Semester number"
                            type="number"
                            min={1}
                            max={60}
                            step={1}
                            required
                            value={semesterDraft.semesterNumber}
                            onChange={(event) =>
                              setSemesterDraft({
                                ...semesterDraft,
                                semesterNumber: event.target.value,
                              })
                            }
                          />
                          <TextField
                            id="semester-label"
                            label="Semester label"
                            required
                            maxLength={30}
                            value={semesterDraft.label}
                            onChange={(event) =>
                              setSemesterDraft({ ...semesterDraft, label: event.target.value })
                            }
                          />
                          <TextField
                            id="semester-start-date"
                            label="Start date"
                            type="date"
                            required
                            value={semesterDraft.startDate}
                            onChange={(event) =>
                              setSemesterDraft({ ...semesterDraft, startDate: event.target.value })
                            }
                          />
                          <TextField
                            id="semester-end-date"
                            label="End date"
                            type="date"
                            required
                            value={semesterDraft.endDate}
                            onChange={(event) =>
                              setSemesterDraft({ ...semesterDraft, endDate: event.target.value })
                            }
                          />
                        </div>
                        <div className="app-inline-actions">
                          <Button
                            type="submit"
                            busy={catalogBusy}
                            disabled={!selectedProgramYearId}
                          >
                            Create dated semester
                          </Button>
                        </div>
                      </Form>
                    )}
                    {semesters.length > 0 ? (
                      <DataTable headers={["Term", "Start", "End"]} ariaLabel="Semesters">
                        {semesters.map((semester) => (
                          <tr key={semester.semesterId}>
                            <td>{semester.label}</td>
                            <td>{semester.startDate ?? "Not set"}</td>
                            <td>{semester.endDate ?? "Not set"}</td>
                          </tr>
                        ))}
                      </DataTable>
                    ) : (
                      <EmptyState
                        title="No semesters configured"
                        description="Create the first dated semester for this program year."
                      />
                    )}
                  </>
                )}
              </div>
              {programYears.length > 0 && semesters.length > 0 && (
                <SemesterSections
                  key={institutionId}
                  tenantId={tenantId}
                  institutionId={institutionId}
                  semesters={semesters}
                  departmentId={
                    programs.find((program) => program.programId === selectedProgramId)?.departmentId ?? ""
                  }
                  readOnly={isSupportSession}
                />
              )}
            </Panel>
          </div>
          {structureTab === "periods" && (
            <div role="tabpanel" id="structure-panel-periods" aria-labelledby="tab-periods" className="app-stack">
              <CollegePeriodTimings
                key={institutionId}
                tenantId={tenantId}
                institutionId={institutionId}
                programs={programs}
                readOnly={isSupportSession}
              />
            </div>
          )}
        </>
      )}

      {institutionId && structureTab === "groups" && (
        <div role="tabpanel" id="structure-panel-groups" aria-labelledby="tab-groups" className="app-stack">
          <SubjectGroupsPanel
            key={institutionId}
            tenantId={tenantId}
            institutionId={institutionId}
            readOnly={isSupportSession}
          />
        </div>
      )}

      {confirmActionDialog}
      {editingSubject && (
        <SubjectEditModal
          key={editingSubject.subjectId}
          tenantId={tenantId}
          institutionId={institutionId}
          subject={editingSubject}
          subjects={subjects}
          onClose={() => setEditingSubject(null)}
          onSaved={async () => {
            const savedName = editingSubject.subjectName;
            setEditingSubject(null);
            await loadStructureFor(institutionId);
            feedback.success(`Changes to "${savedName}" were saved.`);
          }}
        />
      )}
      {subjectStatusTarget && (
        <SubjectStatusModal
          key={`${subjectStatusTarget.action}-${subjectStatusTarget.subject.subjectId}`}
          tenantId={tenantId}
          institutionId={institutionId}
          subject={subjectStatusTarget.subject}
          action={subjectStatusTarget.action}
          onClose={() => setSubjectStatusTarget(null)}
          onDone={async () => {
            const done = subjectStatusTarget;
            setSubjectStatusTarget(null);
            await loadStructureFor(institutionId);
            feedback.success(done.action === "archive"
              ? `"${done.subject.subjectName}" was archived. You can restore it later.`
              : `"${done.subject.subjectName}" was restored.`);
          }}
        />
      )}
      {editingSubjectsFor && (
        <ClassSubjectsModal
          tenantId={tenantId}
          institutionId={institutionId}
          classId={editingSubjectsFor}
          className={classNameOf(editingSubjectsFor)}
          academicSessionId={offerSessionId}
          yearLabel={schoolSessions.find((item) => item.academicSessionId === offerSessionId)?.sessionLabel ?? "this year"}
          subjects={subjects}
          current={offerings.filter(
            (item) => item.classId === editingSubjectsFor && item.academicSessionId === offerSessionId,
          )}
          onClose={() => setEditingSubjectsFor(null)}
          onChanged={() => loadStructureFor(institutionId)}
        />
      )}
      {editingRecord?.kind === "class" && (
        <ClassEditModal
          key={editingRecord.item.classId}
          tenantId={tenantId}
          institutionId={institutionId}
          schoolClass={schoolClasses.find((item) => item.classId === editingRecord.item.classId) ?? editingRecord.item}
          sections={sectionsOf(editingRecord.item.classId)}
          academicSessionId={currentSessionId}
          onClose={() => setEditingRecord(null)}
          onChanged={() => loadStructureFor(institutionId)}
        />
      )}
      <EditStructureRecordModal
        key={
          editingRecord
            ? `${editingRecord.kind}-${editingRecord.kind === "department" ? editingRecord.item.departmentId : editingRecord.kind === "program" ? editingRecord.item.programId : editingRecord.kind === "class" ? editingRecord.item.classId : editingRecord.item.sectionId}`
            : "none"
        }
        record={editingRecord?.kind === "class" ? null : editingRecord}
        departments={departments}
        classes={schoolClasses}
        sessions={schoolSessions}
        submitting={editSubmitting}
        error={editError}
        onClose={() => {
          if (!editSubmitting) {
            setEditingRecord(null);
            setEditError("");
          }
        }}
        onSave={(record, draft) =>
          void (async () => {
            const ok = await confirmAction({
              title: "Save these changes?",
              message: `The ${record.kind} will be updated everywhere it is used.`,
              confirmLabel: "Save changes",
              confirmTone: "primary",
            });
            if (ok) await saveStructureRecord(record, draft);
          })()
        }
        onArchiveSection={(section) => {
          const className = schoolClasses.find((item) => item.classId === section.classId)?.className;
          setEditingRecord(null);
          setArchiveError("");
          setArchiveTarget({
            kind: "section",
            id: section.sectionId,
            name: `Section ${section.sectionName}${className ? ` of ${className}` : ""}`,
            rowVersion: section.rowVersion,
          });
        }}
      />
      {archiveTarget && (() => {
        // CI-002: a class cannot be archived while any of its sections are still active - the server
        // rejects it. Checking the already-loaded sections here warns up front, inside the confirm
        // dialog, instead of letting the user confirm and only then see an error toast.
        const blockingSections = archiveTarget.kind === "class"
          ? schoolSections.filter((s) => s.classId === archiveTarget.id && s.status === "ACTIVE")
          : [];
        const blocked = blockingSections.length > 0;
        return (
        <Modal
          isOpen
          onClose={() => {
            if (!archiveBusy) {
              setArchiveTarget(null);
              setArchiveError("");
            }
          }}
          title={`Archive ${archiveTarget.kind}?`}
          titleId="archive-structure-record-title"
          description={`Are you sure you want to archive “${archiveTarget.name}”? It will no longer be used for new students, timetables or teachers. It is kept in the records and is not deleted.`}
          size="sm"
        >
          {blocked && (
            <Notice tone="warning" inline>
              This class still has {blockingSections.length} active section
              {blockingSections.length === 1 ? "" : "s"} ({blockingSections.map((s) => s.sectionName).join(", ")}).
              Archive its sections first, then archive the class.
            </Notice>
          )}
          {archiveError && <Notice tone="danger">{archiveError}</Notice>}
          <footer className="app-modal__footer">
            <Button
              type="button"
              variant="secondary"
              disabled={archiveBusy}
              onClick={() => setArchiveTarget(null)}
            >
              Cancel
            </Button>
            {/* TC-13: a disabled red button still looked clickable, so it is hidden while archiving cannot succeed. */}
            {!blocked && (
              <Button
                type="button"
                variant="danger"
                busy={archiveBusy}
                onClick={() => void archiveStructureRecord()}
              >
                Archive record
              </Button>
            )}
          </footer>
        </Modal>
        );
      })()}

      {/* Add Department Modal */}
      <AddDepartmentModal
        isOpen={!isSchool && showAddDept}
        onClose={() => {
          setShowAddDept(false);
          setDeptError(null);
        }}
        onSubmit={async (deptCode, deptName) => {
          setDeptSubmitting(true);
          setDeptError(null);
          try {
            await institutionService.createDepartment(tenantId, institutionId, {
              departmentCode: deptCode.trim().toUpperCase(),
              departmentName: deptName.trim(),
            });
            setShowAddDept(false);
            feedback.success(`Department "${deptName.trim()}" was added.`);
            void loadStructure();
          } catch (err) {
            setDeptError(getApiErrorMessage(err));
          } finally {
            setDeptSubmitting(false);
          }
        }}
        submitting={deptSubmitting}
        error={deptError}
      />

      {/* Add Program Modal */}
      <AddProgramModal
        isOpen={!isSchool && showAddProg}
        onClose={() => {
          setShowAddProg(false);
          setProgError(null);
        }}
        departments={departments}
        onSubmit={async (data) => {
          setProgSubmitting(true);
          setProgError(null);
          try {
            await institutionService.createProgram(tenantId, institutionId, {
              departmentId: data.departmentId,
              programCode: data.programCode.trim().toUpperCase(),
              programName: data.programName.trim(),
              durationYears: Number(data.durationYears),
              semestersPerYear: Number(data.semestersPerYear),
            });
            setShowAddProg(false);
            feedback.success(`Programme "${data.programName.trim()}" was added.`);
            void loadStructure();
          } catch (err) {
            setProgError(getApiErrorMessage(err));
          } finally {
            setProgSubmitting(false);
          }
        }}
        submitting={progSubmitting}
        error={progError}
      />
    </div>
  );
}

// ============================================================================
// STORY #43 & #44: TERM_LOCK & TERM_UNLOCK (Academic Term Locking)
// ============================================================================
export function TermLockPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const { can } = useTenantAccess();
  const [pickedInstitutionId, setInstitutionId] = useState("");
  const { institutions, error: institutionsError } = useInstitutions(tenantId);
  // Until the user picks one, work on the first institution in the list.
  const institutionId = pickedInstitutionId || institutions[0]?.institutionId || "";
  const { confirm, dialog: confirmDialog } = useConfirm();
  const [academicSessions, setAcademicSessions] = useState<AcademicSessionItem[]>([]);
  const [sessionsLoadError, setSessionsLoadError] = useState("");
  const [sessionId, setSessionId] = useState("");
  const [lockNotes, setLockNotes] = useState("");
  const [locks, setLocks] = useState<TermLockItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [locking, setLocking] = useState(false);
  const [feedback, setFeedback] = useState<{ tone: "success" | "danger"; message: string } | null>(
    null,
  );
  const [lockLoadError, setLockLoadError] = useState("");
  const institutionLoadError = institutionsError ? getApiErrorMessage(institutionsError) : "";
  const {
    fieldErrors,
    formError: lockFormError,
    setFieldError: setLockFieldError,
    handleApiError: handleLockApiError,
    clearFieldError: clearLockFieldError,
    clearAll: clearLockAll,
  } = useFormErrors();

  const fetchLocks = useCallback(
    (instId: string) => {
      if (!tenantId || !isValidUuid(instId)) return;
      setLoading(true);
      setLockLoadError("");
      termLockService
        .listTermLocks(tenantId, instId.trim())
        .then((data) => setLocks(data || []))
        .catch((err) => setLockLoadError(getApiErrorMessage(err)))
        .finally(() => setLoading(false));
    },
    [tenantId],
  );

  // Load the locks whenever the institution changes (once per change, not on every render).
  useEffect(() => {
    if (isValidUuid(institutionId)) fetchLocks(institutionId);
  }, [institutionId, fetchLocks]);

  useEffect(() => {
    if (!tenantId || !institutionId || !isValidUuid(institutionId)) {
      setAcademicSessions([]);
      setSessionId("");
      return;
    }
    let cancelled = false;
    setSessionsLoadError("");
    setSessionId("");
    institutionService
      .listAcademicSessions(tenantId, institutionId)
      .then((items) => {
        if (!cancelled) setAcademicSessions(items);
      })
      .catch((err) => {
        if (!cancelled) {
          setAcademicSessions([]);
          setSessionsLoadError(getApiErrorMessage(err));
        }
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, institutionId]);

  // Unlock modal state
  const [unlockModalItem, setUnlockModalItem] = useState<TermLockItem | null>(null);
  const [unlocking, setUnlocking] = useState(false);

  const handleLockSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!tenantId) return;
    clearLockAll();
    let invalid = false;
    if (!isValidUuid(institutionId)) {
      setLockFieldError("institutionId", "Choose a registered institution.");
      invalid = true;
    }
    if (!isValidUuid(sessionId)) {
      setLockFieldError(
        "academicSessionId",
        "Choose an academic session for the selected institution.",
      );
      invalid = true;
    }
    if (invalid) return;
    const sessionLabel =
      academicSessions.find((item) => item.academicSessionId === sessionId)?.sessionLabel ??
      "this session";
    const ok = await confirm({
      title: `Lock ${sessionLabel}?`,
      message:
        "Marks and attendance for this term can no longer be changed. Unlocking later needs a written reason and only lasts a short time.",
      confirmLabel: "Lock term",
    });
    if (!ok) return;
    setLocking(true);
    clearLockAll();
    try {
      const res = await termLockService.lockTerm(tenantId, institutionId.trim(), {
        academicSessionId: sessionId.trim(),
        notes: lockNotes.trim() || undefined,
      });
      const msg =
        "Term locked successfully. Attendance and marks can no longer be changed for this term.";
      setFeedback({ tone: "success", message: msg });

      setLocks((prev) => [res, ...prev.filter((l) => l.termLockId !== res.termLockId)]);
      setLockNotes("");
    } catch (err: unknown) {
      handleLockApiError(err);
      const msg = getApiErrorMessage(err);
      setFeedback({ tone: "danger", message: msg });
    } finally {
      setLocking(false);
    }
  };

  if (!tenantId) return <NoTenantNotice />;

  return (
    <div className="app-page">
      <PageHeader
        title="Term lock"
        description="Lock an academic term to protect its marks and attendance records from changes. To unlock a term for a short time, you must give a reason. It locks again automatically."
      />

      {institutionLoadError && <Notice tone="danger" inline>{institutionLoadError}</Notice>}
      {sessionsLoadError && <Notice tone="danger" inline>{sessionsLoadError}</Notice>}
      {lockFormError && <Notice tone="danger">{lockFormError}</Notice>}
      {feedback && (
        <Notice tone={feedback.tone} className="mb-4" onDismiss={() => setFeedback(null)}>
          {feedback.message}
        </Notice>
      )}

      <Panel
        title="Lock academic term"
        description="Authorized principals can lock a term after final marks and attendance have been submitted."
      >
        <Form onSubmit={handleLockSubmit} className="app-form" noValidate>
          <div className="ia-narrow">
            <InstitutionPicker
              id="quick-lock-inst-select"
              institutions={institutions}
              value={institutionId}
              error={fieldErrors.institutionId}
              onChange={(val) => {
                setInstitutionId(val);
                setSessionId("");
                clearLockFieldError("institutionId");
                if (!isValidUuid(val)) {
                  setLocks([]);
                  setLockLoadError("");
                }
              }}
            />
          </div>
          <div className="app-form-grid">
            <SelectField
              id="term-lock-session-select"
              label="Academic session"
              required
              value={sessionId}
              error={fieldErrors.academicSessionId}
              disabled={!institutionId || academicSessions.length === 0}
              hint={
                institutionId && academicSessions.length === 0
                  ? "No academic sessions yet. Create one under Academic structure first."
                  : undefined
              }
              onChange={(event) => {
                setSessionId(event.target.value);
                clearLockFieldError("academicSessionId");
              }}
            >
              <option value="">
                {academicSessions.length === 0 ? "No sessions available" : "Choose a session"}
              </option>
              {academicSessions.map((item) => (
                <option key={item.academicSessionId} value={item.academicSessionId}>
                  {item.sessionLabel}
                </option>
              ))}
            </SelectField>
            <TextField
              id="term-lock-notes"
              label="Lock notes"
              value={lockNotes}
              onChange={(e) => {
                setLockNotes(e.target.value);
                clearLockFieldError("notes");
              }}
              placeholder="e.g. End of term marks finalised"
              hint="Why the records are being frozen"
              error={fieldErrors.notes}
            />
          </div>
          <div className="ia-actions">
            {!can("TERM_LOCK") && (
              <span className="ia-muted">You do not have permission to lock terms.</span>
            )}
            <Button type="submit" busy={locking} disabled={locking || !can("TERM_LOCK")}>
              Lock term
            </Button>
          </div>
        </Form>
      </Panel>

      <Panel
        title="Active term locks"
        description="Review locked terms. Principals can temporarily unlock for grievances or corrections."
      >
        {lockLoadError ? (
          <ErrorState
            title="Term locks could not load"
            message={lockLoadError}
            action={
              <Button variant="secondary" onClick={() => fetchLocks(institutionId)}>
                Retry
              </Button>
            }
          />
        ) : !isValidUuid(institutionId) ? (
          <EmptyState
            title="Choose an institution"
            description="Select a registered institution to load its term locks."
          />
        ) : locks.length === 0 && !loading ? (
          <EmptyState
            title="No active term locks"
            description="No active term locks recorded for this institution."
            icon="lock"
          />
        ) : (
          <DataTable
            headers={["Academic session", "Semester", "Status", "Unlocked until", "Actions"]}
            ariaLabel="Term locks"
            loading={loading && locks.length === 0}
            loadingLabel="Loading term locks"
            loadingRows={4}
          >
            {locks.map((lock) => (
              <tr key={lock.termLockId}>
                <td>
                  {academicSessions.find(
                    (session) => session.academicSessionId === lock.academicSessionId,
                  )?.sessionLabel ?? lock.academicSessionId}
                </td>
                <td>{lock.semesterId ? "Semester-level" : "Whole session"}</td>
                <td>
                  <Badge tone={lock.lockState === "LOCKED" ? "danger" : "warning"}>
                    {lock.lockState === "LOCKED" ? "Locked" : "Temporarily unlocked"}
                  </Badge>
                  {lock.lockState === "LOCKED" && (
                    <small className="app-cell-sub ia-muted" role="status">
                      Term Locked: Records are immutable
                    </small>
                  )}
                </td>
                <td>{lock.unlockUntil ? formatDateTime(lock.unlockUntil) : "—"}</td>
                <td>
                  {lock.lockState === "LOCKED" && can("TERM_UNLOCK") ? (
                    <Button variant="secondary" size="sm" onClick={() => setUnlockModalItem(lock)}>
                      Unlock term
                    </Button>
                  ) : (
                    <span className="ia-muted">
                      {lock.lockState === "LOCKED" ? "Locked" : "Unlocked"}
                    </span>
                  )}
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>

      {/* Unlock Term Modal (Story #44: TERM_UNLOCK / Rule AT-09) */}
      <UnlockTermModal
        isOpen={!!unlockModalItem}
        onClose={() => setUnlockModalItem(null)}
        onSubmit={async (reason, hours) => {
          if (!tenantId || !unlockModalItem) return;
          setUnlocking(true);
          try {
            const targetInstId = unlockModalItem.institutionId || institutionId;
            const targetLockId =
              unlockModalItem.termLockId || (unlockModalItem as { id?: string }).id || "";
            const res = await termLockService.unlockTerm(tenantId, targetInstId, targetLockId, {
              reason: reason.trim(),
              unlockDurationHours: Number(hours) || 72,
            });
            setFeedback({
              tone: "success",
              message: `Term temporarily unlocked until ${res.unlockUntil || "in three days"}. It will automatically relock.`,
            });
            setLocks((prev) => prev.map((l) => (l.termLockId === res.termLockId ? res : l)));
            setUnlockModalItem(null);
          } catch (err: unknown) {
            setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
          } finally {
            setUnlocking(false);
          }
        }}
        unlocking={unlocking}
      />
      {confirmDialog}
    </div>
  );
}

// ============================================================================
// STORIES #20 & #21: APPROVAL_DELEGATE & APPROVAL_BULK
// ============================================================================
/** What a waiting request is about, in words: "Exam Cycle: Mid term 2026". */
function approvalWhat(item: ApprovalInboxItem): string {
  if (!item.processCode) return "Approval request";
  const kind = formatStatusLabel(item.processCode);
  return item.subjectDisplay ? `${kind}: ${item.subjectDisplay}` : kind;
}

export function DelegationsApprovalsPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const { ask, dialog } = useReasonDialog();
  const { confirm, dialog: confirmDialog } = useConfirm();
  const { can } = useTenantAccess();
  const canDelegate = can("APPROVAL_DELEGATE");
  const [delegations, setDelegations] = useState<DelegationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [feedback, setFeedback] = useState<{ tone: "success" | "danger"; message: string } | null>(
    null,
  );
  const {
    fieldErrors: delegFieldErrors,
    formError: delegationFormError,
    setFieldError: setDelegFieldError,
    handleApiError: handleDelegApiError,
    clearFieldError: clearDelegFieldError,
    clearAll: clearDelegAll,
  } = useFormErrors();
  const {
    fieldErrors: bulkFieldErrors,
    formError: bulkFormError,
    setFieldError: setBulkFieldError,
    handleApiError: handleBulkApiError,
    clearFieldError: clearBulkFieldError,
    clearAll: clearBulkAll,
  } = useFormErrors();

  // New delegation state
  const [delegateUserId, setDelegateUserId] = useState("");
  const [eligibleDelegates, setEligibleDelegates] = useState<EligibleDelegate[]>([]);
  const [eligibleDelegatesError, setEligibleDelegatesError] = useState("");
  const [eligibleDelegatesLoading, setEligibleDelegatesLoading] = useState(false);
  const [delegationBasis, setDelegationBasis] = useState<"SAME_OR_HIGHER" | "DESIGNATED_DEPUTY">(
    "SAME_OR_HIGHER",
  );
  const [startsAt, setStartsAt] = useState("");
  const [endsAt, setEndsAt] = useState("");
  const [creating, setCreating] = useState(false);

  // Bulk approvals state
  const [selectedApprovalIds, setSelectedApprovalIds] = useState<string[]>([]);
  const [bulkDecision, setBulkDecision] = useState<"APPROVED" | "REJECTED">("APPROVED");
  const [bulkComment, setBulkComment] = useState("");
  const [bulkSubmitting, setBulkSubmitting] = useState(false);

  // Approval Inbox state
  const [inboxItems, setInboxItems] = useState<ApprovalInboxItem[]>([]);
  const [inboxLoading, setInboxLoading] = useState(true);
  const [delegationsError, setDelegationsError] = useState("");
  const [inboxError, setInboxError] = useState("");
  const [decidingId, setDecidingId] = useState<string | null>(null);

  const fetchDelegations = useCallback(() => {
    if (!tenantId) return;
    setLoading(true);
    setDelegationsError("");
    approvalDelegationService
      .listDelegations(tenantId)
      .then((data) => setDelegations(data || []))
      .catch((err) => setDelegationsError(getApiErrorMessage(err)))
      .finally(() => setLoading(false));
  }, [tenantId]);

  const fetchInbox = useCallback(() => {
    if (!tenantId) return;
    setInboxLoading(true);
    setInboxError("");
    approvalDelegationService
      .listInbox(tenantId)
      .then((items) => setInboxItems(items || []))
      .catch((err) => setInboxError(getApiErrorMessage(err)))
      .finally(() => setInboxLoading(false));
  }, [tenantId]);

  useEffect(() => {
    if (!tenantId || !canDelegate) {
      setEligibleDelegates([]);
      setEligibleDelegatesLoading(false);
      return;
    }
    let cancelled = false;
    setEligibleDelegatesLoading(true);
    setEligibleDelegatesError("");
    approvalDelegationService
      .listEligibleDelegates(tenantId)
      .then((items) => {
        if (!cancelled) setEligibleDelegates(items);
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          setEligibleDelegates([]);
          setEligibleDelegatesError(getApiErrorMessage(error));
        }
      })
      .finally(() => {
        if (!cancelled) setEligibleDelegatesLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, canDelegate]);

  useEffect(() => {
    if (!tenantId) return;
    fetchDelegations();
    fetchInbox();
  }, [fetchDelegations, fetchInbox, tenantId]);

  const handleDecideStep = async (step: ApprovalInboxItem, decision: "APPROVED" | "REJECTED") => {
    const requestId = step.approvalRequestId || "";
    if (!requestId) return;
    let remark: string | undefined;
    if (decision === "APPROVED") {
      const ok = await confirm({
        title: "Approve this request?",
        message: `${approvalWhat(step)}. You cannot take this back from here.`,
        confirmLabel: "Yes, approve",
        confirmTone: "primary",
      });
      if (!ok) return;
    }
    if (decision === "REJECTED") {
      const promptRemark = await ask({
        title: "Reject this approval",
        description: "The reason is recorded and the person who asked can read it.",
        label: "Reason for rejecting",
        confirmLabel: "Reject",
        confirmTone: "danger",
      });
      if (!promptRemark) return;
      remark = promptRemark;
    }
    setDecidingId(requestId);
    try {
      await approvalDelegationService.decideApproval(
        tenantId,
        requestId,
        decision,
        remark,
        step.stepNo,
      );
      const done = decision === "APPROVED" ? "Request approved." : "Request rejected.";
      setFeedback({ tone: "success", message: done });
      toast.success(done);
      fetchInbox();
    } catch (err: unknown) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
    } finally {
      setDecidingId(null);
    }
  };

  const handleCreateDelegation = async (e: FormEvent) => {
    e.preventDefault();
    clearDelegAll();
    let invalid = false;
    if (!eligibleDelegates.some((user) => user.userAccountId === delegateUserId)) {
      setDelegFieldError("delegateUserId", "Choose an eligible colleague from the list.");
      invalid = true;
    }
    if (!startsAt) {
      setDelegFieldError("startsAt", "Choose when the delegation begins.");
      invalid = true;
    }
    if (!endsAt) {
      setDelegFieldError("endsAt", "Choose when the delegation ends.");
      invalid = true;
    }
    if (
      startsAt &&
      endsAt &&
      (!Number.isFinite(new Date(startsAt).getTime()) ||
        !Number.isFinite(new Date(endsAt).getTime()) ||
        new Date(endsAt).getTime() <= new Date(startsAt).getTime())
    ) {
      setDelegFieldError("endsAt", "The end time must be later than the start time.");
      invalid = true;
    }
    if (invalid) return;
    setCreating(true);
    try {
      const res = await approvalDelegationService.createDelegation(tenantId, {
        delegateUserId,
        delegationBasis,
        startsAt: new Date(startsAt).toISOString(),
        endsAt: new Date(endsAt).toISOString(),
      });
      const msg = "Approval authority delegated successfully. Self-approval remains prohibited.";
      setFeedback({
        tone: "success",
        message: msg,
      });
      toast.success("Approval authority delegated", "Self-approval remains prohibited.");
      setDelegations((prev) => [res, ...prev]);
      setDelegateUserId("");
    } catch (err: unknown) {
      handleDelegApiError(err);
      const msg = getApiErrorMessage(err);
      setFeedback({ tone: "danger", message: msg });
      toast.error("Failed to delegate approval", msg);
    } finally {
      setCreating(false);
    }
  };

  const handleCancelDelegation = async (delegationId: string) => {
    const ok = await confirm({
      title: "Cancel this delegation?",
      message: "The other person can no longer approve your requests.",
      confirmLabel: "Yes, cancel delegation",
      cancelLabel: "Keep it",
    });
    if (!ok) return;
    try {
      const res = await approvalDelegationService.cancelDelegation(tenantId, delegationId);
      const msg = `Delegation cancelled successfully.`;
      setFeedback({ tone: "success", message: msg });
      toast.success("Delegation cancelled");
      setDelegations((prev) => prev.map((d) => (d.delegationId === res.delegationId ? res : d)));
    } catch (err: unknown) {
      const msg = getApiErrorMessage(err);
      setFeedback({ tone: "danger", message: msg });
      toast.error("Failed to cancel delegation", msg);
    }
  };

  const handleBulkDecision = async (e: FormEvent) => {
    e.preventDefault();
    clearBulkAll();
    const availableIds = new Set(
      inboxItems.map((item) => item.approvalRequestId).filter((id): id is string => Boolean(id)),
    );
    const ids = [...new Set(selectedApprovalIds)].filter((id) => availableIds.has(id));
    if (ids.length === 0) {
      setBulkFieldError(
        "approvalRequestIds",
        "Select at least one request from your pending approval inbox.",
      );
      return;
    }

    const approving = bulkDecision === "APPROVED";
    const countText = ids.length === 1 ? "1 request" : `${ids.length} requests`;
    const ok = await confirm({
      title: approving ? `Approve ${countText}?` : `Reject ${countText}?`,
      message: "This applies to every request you selected. You cannot take it back from here.",
      confirmLabel: approving ? "Yes, approve" : "Yes, reject",
      confirmTone: approving ? "primary" : "danger",
    });
    if (!ok) return;

    setBulkSubmitting(true);
    try {
      const res = await approvalDelegationService.bulkDecide(tenantId, {
        approvalRequestIds: ids,
        decision: bulkDecision,
        comment: bulkComment.trim() || undefined,
      });
      const msg = `Bulk decision applied: ${res.succeeded} items processed successfully.`;
      setFeedback({
        tone: "success",
        message: msg,
      });
      toast.success("Bulk decision applied", `${res.succeeded} items processed successfully.`);
      setSelectedApprovalIds([]);
      setBulkComment("");
    } catch (err: unknown) {
      handleBulkApiError(err);
      const msg = getApiErrorMessage(err);
      setFeedback({ tone: "danger", message: msg });
      toast.error("Failed to apply bulk decision", msg);
    } finally {
      setBulkSubmitting(false);
    }
  };

  if (!tenantId) return <NoTenantNotice />;

  return (
    <div className="app-page">
      {dialog}
      {confirmDialog}
      <PageHeader
        title="Approvals & delegations"
        description="Hand over your approval duties to someone else for a fixed period, or review several requests together in one place."
      />

      {feedback && (
        <Notice tone={feedback.tone} className="mb-4" onDismiss={() => setFeedback(null)}>
          {feedback.message}
        </Notice>
      )}

      {/* Delegation Form */}
      <Panel
        title="Delegate approval authority"
        description="Hand over your approval responsibilities to an eligible colleague for a defined period."
      >
        {!canDelegate ? (
          <Notice tone="info">
            Your active role assignment does not hold delegable approval authority. Any approval
            requests assigned or delegated to you appear in the Approval Inbox below.
          </Notice>
        ) : (
          <Form onSubmit={handleCreateDelegation} className="app-form" noValidate>
            <SelectField
              id="delegate-user"
              label="Choose eligible colleague *"
              required
              value={delegateUserId}
              disabled={eligibleDelegatesLoading || eligibleDelegates.length === 0}
              onChange={(e) => {
                setDelegateUserId(e.target.value);
                clearDelegFieldError("delegateUserId");
              }}
              error={delegFieldErrors.delegateUserId}
            >
              <option value="">
                {eligibleDelegatesLoading ? "Loading eligible colleagues…" : "Choose a colleague"}
              </option>
              {eligibleDelegates.map((user) => (
                <option key={user.userAccountId} value={user.userAccountId}>
                  {user.displayName} · {user.email}
                </option>
              ))}
            </SelectField>
            {eligibleDelegatesError && <Notice tone="danger">{eligibleDelegatesError}</Notice>}
            {!eligibleDelegatesLoading &&
              !eligibleDelegatesError &&
              eligibleDelegates.length === 0 && (
                <Notice tone="warning">
                  No one can take your approvals yet. Someone appears here only after they have
                  activated their sign-in, work within your scope and are your Vice Principal, the
                  management, or a staff member who can already approve a kind of request you
                  approve.
                </Notice>
              )}

            <SelectField
              id="delegation-basis"
              label="Delegation Basis"
              value={delegationBasis}
              onChange={(e) =>
                setDelegationBasis(e.target.value as "SAME_OR_HIGHER" | "DESIGNATED_DEPUTY")
              }
              options={[
                { value: "SAME_OR_HIGHER", label: "Same or higher role" },
                {
                  value: "DESIGNATED_DEPUTY",
                  label: "Designated deputy (for example, Principal to Vice-Principal)",
                },
              ]}
            />

            <div className="app-form-grid">
              <DateTimeField
                id="delegation-start"
                label="Effective from"
                required
                value={startsAt}
                onChange={(e) => {
                  setStartsAt(e.target.value);
                  clearDelegFieldError("startsAt");
                  clearDelegFieldError("endsAt");
                }}
                error={delegFieldErrors.startsAt}
              />
              <DateTimeField
                id="delegation-end"
                label="Effective until"
                required
                value={endsAt}
                onChange={(e) => {
                  setEndsAt(e.target.value);
                  clearDelegFieldError("endsAt");
                }}
                error={delegFieldErrors.endsAt}
              />
            </div>

            {delegationFormError && (
              <Notice tone="danger" inline>
                {delegationFormError}
              </Notice>
            )}
            <div className="ia-actions">
              <Button type="submit" busy={creating} disabled={creating}>
                Create delegation
              </Button>
            </div>
          </Form>
        )}
      </Panel>

      {/* Bulk Approvals Form */}
      <Panel
        title="Bulk approval decision"
        description="Review and decide several eligible requests together, with an optional comment."
      >
        <Form onSubmit={handleBulkDecision} className="app-form" noValidate>
          <fieldset
            className="ia-fieldset"
            aria-describedby={
              bulkFieldErrors.approvalRequestIds ? "bulk-approval-ids-error" : undefined
            }
          >
            <legend>Select pending requests from your inbox (required)</legend>
            {inboxItems.filter((item) => item.approvalRequestId).length === 0 ? (
              <p className="app-empty-inline">
                There are no pending requests available for bulk selection. Review your inbox below.
              </p>
            ) : (
              inboxItems
                .filter((item) => item.approvalRequestId)
                .map((item, index) => {
                  const requestId = item.approvalRequestId as string;
                  const checked = selectedApprovalIds.includes(requestId);
                  return (
                    <CheckboxField
                      key={`${requestId}-${item.stepNo}-${index}`}
                      id={`bulk-request-${requestId}-${item.stepNo}-${index}`}
                      checked={checked}
                      onChange={(event) => {
                        setSelectedApprovalIds((current) =>
                          event.target.checked
                            ? [...new Set([...current, requestId])]
                            : current.filter((id) => id !== requestId),
                        );
                        clearBulkFieldError("approvalRequestIds");
                      }}
                      label={
                        item.processCode
                          ? `${approvalWhat(item)} · from ${formatStatusLabel(item.requesterActiveRole)} · ${formatDay(item.requestedAt)} · Step ${item.stepNo}`
                          : `Request awaiting ${formatStatusLabel(item.approverRoleCode)} · Step ${item.stepNo}`
                      }
                    />
                  );
                })
            )}
            {bulkFieldErrors.approvalRequestIds && (
              <p id="bulk-approval-ids-error" className="eds-field__error" role="alert">
                {bulkFieldErrors.approvalRequestIds}
              </p>
            )}
          </fieldset>

          <div className="app-form-grid">
            <SelectField
              id="bulk-decision-type"
              label="Decision"
              value={bulkDecision}
              onChange={(e) => setBulkDecision(e.target.value as "APPROVED" | "REJECTED")}
              options={[
                { value: "APPROVED", label: "Approve all selected requests" },
                { value: "REJECTED", label: "Reject all selected requests" },
              ]}
            />

            <TextField
              id="bulk-comment"
              label="Batch comment (optional)"
              placeholder="e.g. Moderated marks verified and approved by Dean"
              value={bulkComment}
              onChange={(e) => {
                setBulkComment(e.target.value);
                clearBulkFieldError("comment");
              }}
              error={bulkFieldErrors.comment}
            />
          </div>

          {bulkFormError && (
            <Notice tone="danger" inline>
              {bulkFormError}
            </Notice>
          )}
          <div className="ia-actions">
            <Button type="submit" busy={bulkSubmitting} disabled={bulkSubmitting}>
              Apply bulk decision
            </Button>
          </div>
        </Form>
      </Panel>

      <Panel
        title="Pending approval requests"
        description="Requests waiting for your decision, or for one you were asked to cover."
      >
        <p className="app-hint">
          <Link to="/approvals">Open the approvals inbox</Link> to read the full details before you
          decide.
        </p>
        {inboxError ? (
          <ErrorState
            title="Your inbox could not load"
            message={inboxError}
            action={
              <Button variant="secondary" onClick={fetchInbox}>
                Retry
              </Button>
            }
          />
        ) : !inboxLoading && inboxItems.length === 0 ? (
          <EmptyState
            title="No pending approvals"
            description="No pending approval requests in your inbox."
            icon="check-circle"
          />
        ) : (
          <DataTable
            headers={["What", "Asked by", "Asked on", "Step", "Status", "Actions"]}
            ariaLabel="Pending approval requests"
            loading={inboxLoading && inboxItems.length === 0}
            loadingLabel="Loading your inbox"
            loadingRows={4}
          >
            {inboxItems.map((item, idx) => (
              <tr key={`${item.approvalRequestId ?? "step"}-${item.stepNo}-${idx}`}>
                <td>{approvalWhat(item)}</td>
                <td>{formatStatusLabel(item.requesterActiveRole)}</td>
                <td>{formatDay(item.requestedAt)}</td>
                <td>
                  {item.stepNo} · {formatStatusLabel(item.approverRoleCode)}
                </td>
                <td>
                  <Badge tone="warning">{formatStatusLabel(item.decision)}</Badge>
                </td>
                <td>
                  <div className="ia-row">
                    <Button
                      size="sm"
                      disabled={decidingId !== null}
                      onClick={() => handleDecideStep(item, "APPROVED")}
                    >
                      Approve
                    </Button>
                    <Button
                      variant="secondary"
                      size="sm"
                      disabled={decidingId !== null}
                      onClick={() => handleDecideStep(item, "REJECTED")}
                    >
                      Reject
                    </Button>
                  </div>
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>

      <Panel
        title="My active delegations"
        description="Review approval responsibilities you have delegated. You cannot approve your own request."
      >
        {delegationsError ? (
          <ErrorState
            title="Delegations could not load"
            message={delegationsError}
            action={
              <Button variant="secondary" onClick={fetchDelegations}>
                Retry
              </Button>
            }
          />
        ) : !loading && delegations.length === 0 ? (
          <EmptyState
            title="No active delegations"
            description="No active delegations created."
            icon="user"
          />
        ) : (
          <DataTable
            headers={["Delegate", "Basis", "Starts", "Ends", "Status", "Actions"]}
            ariaLabel="My delegations"
            loading={loading && delegations.length === 0}
            loadingLabel="Loading delegations"
            loadingRows={4}
          >
            {delegations.map((d) => {
              const delegate = eligibleDelegates.find(
                (user) => user.userAccountId === d.delegateUserId,
              );
              return (
                <tr key={d.delegationId}>
                  <td>
                    {delegate?.displayName ?? "Account not available"}
                    {delegate?.email && (
                      <small className="app-cell-sub ia-muted">{delegate.email}</small>
                    )}
                  </td>
                  <td>{formatStatusLabel(d.delegationBasis)}</td>
                  <td>{d.startsAt ? formatDateTime(d.startsAt) : "—"}</td>
                  <td>{d.endsAt ? formatDateTime(d.endsAt) : "—"}</td>
                  <td>
                    <Badge tone={d.status === "ACTIVE" ? "success" : "neutral"}>
                      {formatStatusLabel(d.status)}
                    </Badge>
                  </td>
                  <td>
                    {d.status === "ACTIVE" ? (
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => handleCancelDelegation(d.delegationId)}
                      >
                        Cancel delegation
                      </Button>
                    ) : (
                      <span className="ia-muted">Cancelled</span>
                    )}
                  </td>
                </tr>
              );
            })}
          </DataTable>
        )}
      </Panel>
    </div>
  );
}

/** Stored rules such as {"minCredits": 160} as plain lines: "Min credits: 160". */
function ruleLines(rules: unknown): string[] {
  let value = rules;
  if (typeof rules === "string") {
    try {
      value = JSON.parse(rules);
    } catch {
      return [rules];
    }
  }
  const label = (key: string) =>
    formatStatusLabel(key.replace(/([a-z0-9])([A-Z])/g, "$1_$2"))
      .toLowerCase()
      .replace(/^\w/, (letter) => letter.toUpperCase());
  const text = (item: unknown): string => {
    if (Array.isArray(item)) return item.map(text).join(", ");
    if (item && typeof item === "object")
      return Object.entries(item)
        .map(([key, inner]) => `${label(key)}: ${text(inner)}`)
        .join("; ");
    if (typeof item === "boolean") return item ? "Yes" : "No";
    return String(item ?? "—");
  };
  if (!value || typeof value !== "object" || Array.isArray(value)) return [text(value)];
  const lines = Object.entries(value).map(([key, inner]) => `${label(key)}: ${text(inner)}`);
  return lines.length > 0 ? lines : ["No rules set"];
}

const GOVERNANCE_TABS = [
  "rules",
  "grading",
  "exam-rules",
  "exam-patterns",
  "allocation",
  "promotion",
] as const;
type GovernanceTab = (typeof GOVERNANCE_TABS)[number];
/** Someone who may only set exam rules or patterns sees only those two tabs. */
const EXAM_SETUP_TABS: readonly GovernanceTab[] = ["exam-rules", "exam-patterns"];
const OTHER_GOVERNANCE_ACTIONS = [
  "PROGRAM_RULES_SET",
  "GRADING_SCHEME_SET",
  "SUBJECT_ALLOCATE",
  "PROMOTION_RUN",
  "PROMOTION_APPROVE",
];

export function AcademicGovernancePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const { can: canTenantAction, permissions: tenantPermissions } = useTenantAccess();
  // The setup guide opens this page with ?tab=allocation so "Pick teachers" lands on the teacher list.
  const [governanceParams] = useSearchParams();
  const requestedTab = governanceParams.get("tab");
  const examSetupOnly =
    (canTenantAction("EXAM_RULES_SET") || canTenantAction("EXAM_PATTERN_SET")) &&
    !OTHER_GOVERNANCE_ACTIONS.some((action) => canTenantAction(action));
  // The server refuses these three lists without the right, so the tab is not offered.
  const tabAllowed = (tab: GovernanceTab) => {
    if (!tenantPermissions) return true;
    if (tab === "rules") return canTenantAction("PROGRAM_RULES_SET");
    if (tab === "grading") return canTenantAction("GRADING_SCHEME_SET");
    if (tab === "promotion")
      return canTenantAction("PROMOTION_RUN") || canTenantAction("PROMOTION_APPROVE");
    return true;
  };
  const governanceTabs: readonly GovernanceTab[] = (
    examSetupOnly ? EXAM_SETUP_TABS : GOVERNANCE_TABS
  ).filter(tabAllowed);
  const [chosenTab, setActiveTab] = useState<GovernanceTab>(
    GOVERNANCE_TABS.find((tab) => tab === requestedTab) ?? "rules",
  );
  const activeTab = governanceTabs.includes(chosenTab) ? chosenTab : governanceTabs[0];
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [feedback, setFeedback] = useState<{ tone: "success" | "danger"; message: string } | null>(
    null,
  );

  // Program rules state (Story #30: PROGRAM_RULES_SET)
  const [rules, setRules] = useState<ProgramRuleSetItem[]>([]);
  const [ruleModalOpen, setRuleModalOpen] = useState(false);

  // Grading scheme state (Story #34: GRADING_SCHEME_SET)
  const [schemes, setSchemes] = useState<GradingSchemeItem[]>([]);
  const [schemeModalOpen, setSchemeModalOpen] = useState(false);

  // Subject allocation state (Story #36: SUBJECT_ALLOCATE)
  const [allocationModalOpen, setAllocationModalOpen] = useState(false);
  const [allocationPreset, setAllocationPreset] = useState<{
    institutionId: string;
    courseOfferingId: string;
    sectionId: string;
  } | null>(null);
  const [allocationReload, setAllocationReload] = useState(0);
  // The coverage list is for one institution: the role's own, the only one, or the one picked here.
  const activeInstitutionId = useActiveInstitutionId();
  const { institutions: allocationInstitutions, loading: allocationInstitutionsLoading } = useInstitutions(tenantId, {
    enabled: activeTab === "allocation" && !activeInstitutionId,
  });
  const [pickedAllocationInstitutionId, setPickedAllocationInstitutionId] = useState("");
  const allocationInstitutionId =
    activeInstitutionId ||
    pickedAllocationInstitutionId ||
    allocationInstitutions[0]?.institutionId ||
    "";
  // The subject whose teachers are being edited (SubjectTeachersModal), or null.
  const [editingTeachersRow, setEditingTeachersRow] = useState<CoverageRow | null>(null);
  const openAllocation = (row?: CoverageRow) => {
    setAllocationPreset(
      row && allocationInstitutionId
        ? {
            institutionId: allocationInstitutionId,
            courseOfferingId: row.courseOfferingId,
            sectionId: row.sectionId,
          }
        : null,
    );
    setAllocationModalOpen(true);
  };

  // Promotion run state (Stories #39 & #40: PROMOTION_RUN / PROMOTION_APPROVE)
  const [promotionRuns, setPromotionRuns] = useState<PromotionRunItem[]>([]);
  const [promotionModalOpen, setPromotionModalOpen] = useState(false);

  const [saving, setSaving] = useState(false);
  const { confirm, dialog: confirmDialog } = useConfirm();
  const { ask: askRejectReason, dialog: rejectReasonDialog } = useReasonDialog();

  const fetchCurrentTab = useCallback(() => {
    if (!tenantId) return;
    setLoading(true);
    setLoadError("");
    if (activeTab === "rules") {
      academicService
        .listProgramRules(tenantId)
        .then(setRules)
        .catch((err) => setLoadError(getApiErrorMessage(err)))
        .finally(() => setLoading(false));
    } else if (activeTab === "grading") {
      academicService
        .listGradingSchemes(tenantId)
        .then(setSchemes)
        .catch((err) => setLoadError(getApiErrorMessage(err)))
        .finally(() => setLoading(false));
    } else if (activeTab === "promotion") {
      academicService
        .listPromotionRuns(tenantId)
        .then(setPromotionRuns)
        .catch((err) => setLoadError(getApiErrorMessage(err)))
        .finally(() => setLoading(false));
    } else {
      setLoading(false);
    }
  }, [activeTab, tenantId]);

  useEffect(() => {
    if (tenantId) fetchCurrentTab();
  }, [fetchCurrentTab, tenantId]);

  const handleSubmitPromotionRun = async (id: string) => {
    if (!tenantId) return;
    try {
      const res = await academicService.submitPromotionRun(tenantId, id);
      setPromotionRuns((prev) => prev.map((run) => (run.promotionRunId === id ? res : run)));
      setFeedback({ tone: "success", message: "Promotion run submitted for Principal approval." });
    } catch (err: unknown) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
    }
  };

  // The session names for the promotion table.
  const [sessionLabels, setSessionLabels] = useState<Record<string, string>>({});
  const promotionInstitutionKey = [...new Set(promotionRuns.map((run) => run.institutionId))]
    .filter(Boolean)
    .sort()
    .join(",");
  useEffect(() => {
    if (!tenantId || !promotionInstitutionKey) return undefined;
    let cancelled = false;
    Promise.all(
      promotionInstitutionKey
        .split(",")
        .map((id) => institutionService.listAcademicSessions(tenantId, id)),
    )
      .then((lists) => {
        if (cancelled) return;
        setSessionLabels(
          Object.fromEntries(
            lists
              .flatMap((list) => list ?? [])
              .map((session) => [session.academicSessionId, session.sessionLabel]),
          ),
        );
      })
      .catch(() => {
        // The table then says the name is not available; the run can still be handled.
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, promotionInstitutionKey]);

  const handleRejectPromotion = async (id: string) => {
    if (!tenantId) return;
    const reason = await askRejectReason({
      title: "Reject this promotion run",
      description: "No student is moved. The person who created the run can read your reason.",
      label: "Reason for rejecting",
      confirmLabel: "Reject run",
      confirmTone: "danger",
    });
    if (!reason) return;
    try {
      const res = await academicService.decidePromotionRun(tenantId, id, {
        decision: "REJECTED",
        comment: reason,
      });
      setPromotionRuns((prev) => prev.map((p) => (p.promotionRunId === id ? res : p)));
      setFeedback({ tone: "success", message: "Promotion run rejected." });
    } catch (err: unknown) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
    }
  };

  const handleApprovePromotion = async (id: string) => {
    if (!tenantId) return;
    const ok = await confirm({
      title: "Approve this promotion run?",
      message:
        "Students in this run move to the next academic session. Check the run before you approve it.",
      confirmLabel: "Approve promotion",
      confirmTone: "primary",
    });
    if (!ok) return;
    try {
      const res = await academicService.decidePromotionRun(tenantId, id, {
        decision: "APPROVED",
        comment: "Verified and approved",
      });
      setPromotionRuns((prev) => prev.map((p) => (p.promotionRunId === id ? res : p)));
      setFeedback({ tone: "success", message: "Promotion run approved by Principal." });
    } catch (err: unknown) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
    }
  };

  // Retest 22 Dec (school results): a draft scheme with grades becomes the one used for results. The active one
  // before it is retired by the server.
  async function activateScheme(scheme: GradingSchemeItem) {
    if (!tenantId) return;
    const ok = await confirm({
      title: `Make "${scheme.schemeName}" active?`,
      message: "Results will use these grades from now on. The scheme that is active now will be retired.",
      confirmLabel: "Make active",
      confirmTone: "primary",
    });
    if (!ok) return;
    setSaving(true);
    try {
      await academicService.activateGradingScheme(tenantId, scheme.gradingSchemeVersionId);
      setFeedback({ tone: "success", message: `"${scheme.schemeName}" is now the active grading scheme.` });
      fetchCurrentTab();
    } catch (err: unknown) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
    } finally {
      setSaving(false);
    }
  }

  if (!tenantId) return <NoTenantNotice />;

  return (
    <div className="app-page">
      <PageHeader
        title="Academic setup & governance"
        description="Configure curriculum requirements, grading schemes, subject allocations and year-end student promotions."
        actions={
          activeTab === "rules" ? (
            <Button onClick={() => setRuleModalOpen(true)}>+ Set Program Rules</Button>
          ) : activeTab === "grading" ? (
            <Button onClick={() => setSchemeModalOpen(true)}>+ Set Grading Scheme</Button>
          ) : activeTab === "allocation" &&
            (!tenantPermissions || canTenantAction("SUBJECT_ALLOCATE")) ? (
            <Button onClick={() => openAllocation()}>+ Allocate Subject</Button>
          ) : activeTab === "promotion" &&
            (!tenantPermissions || canTenantAction("PROMOTION_RUN")) ? (
            <Button onClick={() => setPromotionModalOpen(true)}>+ New Promotion Run</Button>
          ) : undefined
        }
      />

      <Tabs
        ariaLabel="Academic governance sections"
        activeId={activeTab}
        onChange={(id) => setActiveTab(id as GovernanceTab)}
        items={[
          { id: "rules", label: "Curriculum and programme rules" },
          { id: "grading", label: "Grading schemes" },
          { id: "exam-rules", label: "Exam rules" },
          { id: "exam-patterns", label: "Exam patterns" },
          { id: "allocation", label: "Subject allocations" },
          { id: "promotion", label: "Year-end promotions" },
        ].filter((tab) => governanceTabs.some((id) => id === tab.id))}
      />

      {feedback && (
        <Toast
          variant={feedback.tone === "danger" ? "error" : "success"}
          description={feedback.message}
          onDismiss={() => setFeedback(null)}
          className="mb-4"
        />
      )}

      {loading && (
        <SkeletonPage
          title="Loading academic configuration"
          showTable
          tableRows={5}
          tableColumns={5}
        />
      )}
      {loadError && !loading && (
        <ErrorState
          title="This section could not load"
          message={loadError}
          action={
            <Button variant="secondary" onClick={fetchCurrentTab}>
              Retry
            </Button>
          }
        />
      )}

      <div
        id="panel-rules"
        role="tabpanel"
        aria-labelledby="tab-rules"
        tabIndex={0}
        hidden={activeTab !== "rules"}
      >
        {!loading && !loadError && activeTab === "rules" && (
          <Panel
            title="Curriculum and programme rules"
            description="Versioned curriculum requirements set by the Registrar."
          >
            <DataTable
              headers={["Rule set", "Version", "Effective from", "Status", "Rules"]}
              ariaLabel="Programme rule sets"
              empty={rules.length === 0}
              emptyMessage="No program rule sets defined."
            >
              {rules.map((r) => (
                <tr key={r.programRuleSetId}>
                  <td>Curriculum requirement set</td>
                  <td>v{r.versionNo}</td>
                  <td>{formatDay(r.effectiveFrom)}</td>
                  <td>
                    <Badge tone={r.status === "ACTIVE" ? "success" : "neutral"}>
                      {formatStatusLabel(r.status)}
                    </Badge>
                  </td>
                  <td>
                    {ruleLines(r.rules).map((line) => (
                      <div key={line}>{line}</div>
                    ))}
                  </td>
                </tr>
              ))}
            </DataTable>
          </Panel>
        )}
      </div>

      <div
        id="panel-grading"
        role="tabpanel"
        aria-labelledby="tab-grading"
        tabIndex={0}
        hidden={activeTab !== "grading"}
      >
        {!loading && !loadError && activeTab === "grading" && (
          <Panel
            title="Grading schemes"
            description="University-wide or standalone institution grade points and bands."
          >
            <DataTable
              headers={["Scheme name", "Version", "Effective from", "Grades", "Status", ""]}
              ariaLabel="Grading schemes"
              empty={schemes.length === 0}
              emptyMessage="No grading schemes configured."
            >
              {schemes.map((s) => (
                <tr key={s.gradingSchemeVersionId}>
                  <td>
                    <strong>{s.schemeName}</strong>
                  </td>
                  <td>v{s.versionNo}</td>
                  <td>{formatDay(s.effectiveFrom)}</td>
                  <td>
                    {s.bands && s.bands.length > 0 ? (
                      s.bands
                        .map((b) => `${b.label} ${Number(b.lowerPercent)}%+${b.pass ? "" : " (fail)"}`)
                        .join(", ")
                    ) : (
                      <span className="app-hint">No grades set</span>
                    )}
                  </td>
                  <td>
                    <Badge tone={s.status === "ACTIVE" ? "success" : "neutral"}>
                      {formatStatusLabel(s.status)}
                    </Badge>
                  </td>
                  <td>
                    {s.status === "DRAFT" && (
                      <Button
                        type="button"
                        size="sm"
                        variant="secondary"
                        disabled={saving || !s.bands || s.bands.length === 0}
                        onClick={() => void activateScheme(s)}
                      >
                        Make active
                      </Button>
                    )}
                  </td>
                </tr>
              ))}
            </DataTable>
          </Panel>
        )}
      </div>

      <div
        id="panel-exam-rules"
        role="tabpanel"
        aria-labelledby="tab-exam-rules"
        tabIndex={0}
        hidden={activeTab !== "exam-rules"}
      >
        {activeTab === "exam-rules" && (
          <ExamRulesPanel tenantId={tenantId} institutionId={activeInstitutionId || undefined} />
        )}
      </div>

      <div
        id="panel-exam-patterns"
        role="tabpanel"
        aria-labelledby="tab-exam-patterns"
        tabIndex={0}
        hidden={activeTab !== "exam-patterns"}
      >
        {activeTab === "exam-patterns" && (
          <ExamPatternsPanel tenantId={tenantId} institutionId={activeInstitutionId || undefined} />
        )}
      </div>

      <div
        id="panel-allocation"
        role="tabpanel"
        aria-labelledby="tab-allocation"
        tabIndex={0}
        hidden={activeTab !== "allocation"}
      >
        {activeTab === "allocation" &&
          (allocationInstitutionId ? (
            <div className="app-stack">
              {!activeInstitutionId && allocationInstitutions.length > 1 && (
                <InstitutionPicker
                  id="allocation-institution"
                  institutions={allocationInstitutions}
                  value={allocationInstitutionId}
                  onChange={setPickedAllocationInstitutionId}
                />
              )}
              <SubjectCoveragePanel
                tenantId={tenantId}
                institutionId={allocationInstitutionId}
                reloadKey={allocationReload}
                college={
                  allocationInstitutions.find(
                    (item) => item.institutionId === allocationInstitutionId,
                  )?.institutionType === "COLLEGE"
                }
                canAllocate={canTenantAction("SUBJECT_ALLOCATE")}
                onAssign={openAllocation}
                onChangeTeacher={setEditingTeachersRow}
              />
            </div>
          ) : allocationInstitutionsLoading ? (
            <SkeletonTable rows={6} columns={4} />
          ) : (
            <EmptyState
              title="No institution found"
              description="Subject allocations belong to a school or college. Add one first."
              icon="book"
            />
          ))}
      </div>

      <div
        id="panel-promotion"
        role="tabpanel"
        aria-labelledby="tab-promotion"
        tabIndex={0}
        hidden={activeTab !== "promotion"}
      >
        {!loading && !loadError && activeTab === "promotion" && (
          <Panel
            title="Year-end promotions"
            description="Promote students across academic sessions; Principal approves before execution."
          >
            <DataTable
              headers={["From session", "To session", "Status", "Actions"]}
              ariaLabel="Promotion runs"
              empty={promotionRuns.length === 0}
              emptyMessage="No promotion runs initiated."
            >
              {promotionRuns.map((p) => (
                <tr key={p.promotionRunId}>
                  <td>{sessionLabels[p.fromSessionId] ?? "Name not available"}</td>
                  <td>{sessionLabels[p.toSessionId] ?? "Name not available"}</td>
                  <td>
                    <Badge tone={p.status === "APPROVED" ? "success" : "neutral"}>
                      {formatStatusLabel(p.status)}
                    </Badge>
                  </td>
                  <td>
                    <div className="ia-row">
                      {p.status === "DRAFT" && canTenantAction("PROMOTION_RUN") && (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={() => void handleSubmitPromotionRun(p.promotionRunId)}
                        >
                          Submit for approval
                        </Button>
                      )}
                      {p.status === "PENDING_APPROVAL" && canTenantAction("PROMOTION_APPROVE") && (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={() => void handleApprovePromotion(p.promotionRunId)}
                        >
                          Approve
                        </Button>
                      )}
                      {p.status === "PENDING_APPROVAL" && canTenantAction("PROMOTION_APPROVE") && (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={() => void handleRejectPromotion(p.promotionRunId)}
                        >
                          Reject
                        </Button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </DataTable>
          </Panel>
        )}
      </div>

      {/* Program Rule Set Modal */}
      <SetProgramRulesModal
        isOpen={ruleModalOpen}
        onClose={() => setRuleModalOpen(false)}
        onSubmit={async (rules, effectiveFrom) => {
          setSaving(true);
          try {
            await academicService.createProgramRules(tenantId, {
              rules,
              effectiveFrom,
            });
            setFeedback({ tone: "success", message: "Program rule set created in draft." });
            setRuleModalOpen(false);
            fetchCurrentTab();
          } catch (err: unknown) {
            setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
            throw err;
          } finally {
            setSaving(false);
          }
        }}
        saving={saving}
      />

      {/* Grading Scheme Modal */}
      <SetGradingSchemeModal
        isOpen={schemeModalOpen}
        onClose={() => setSchemeModalOpen(false)}
        onSubmit={async (name, effectiveFrom, bands) => {
          setSaving(true);
          try {
            await academicService.createGradingScheme(tenantId, {
              schemeName: name,
              effectiveFrom,
              bands,
            });
            setFeedback({ tone: "success", message: `Grading scheme "${name}" created in draft.` });
            setSchemeModalOpen(false);
            fetchCurrentTab();
          } catch (err: unknown) {
            setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
            throw err;
          } finally {
            setSaving(false);
          }
        }}
        saving={saving}
      />

      {editingTeachersRow && allocationInstitutionId && (
        <SubjectTeachersModal
          tenantId={tenantId}
          institutionId={allocationInstitutionId}
          row={editingTeachersRow}
          onClose={() => setEditingTeachersRow(null)}
          onChanged={() => setAllocationReload((n) => n + 1)}
        />
      )}

      {/* Subject Allocation Modal */}
      <AllocateSubjectModal
        tenantId={tenantId}
        isOpen={allocationModalOpen}
        preset={allocationPreset}
        onClose={() => {
          setAllocationModalOpen(false);
          setAllocationPreset(null);
        }}
        onSubmit={async (data) => {
          setSaving(true);
          try {
            await academicService.allocateSubject(tenantId, data);
            setFeedback({ tone: "success", message: "Subject allocated to teacher." });
            setAllocationModalOpen(false);
            setAllocationPreset(null);
            setAllocationReload((n) => n + 1);
          } catch (err: unknown) {
            setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
            throw err;
          } finally {
            setSaving(false);
          }
        }}
        saving={saving}
      />

      {/* Promotion Run Modal */}
      <PromotionRunModal
        tenantId={tenantId}
        isOpen={promotionModalOpen}
        onClose={() => setPromotionModalOpen(false)}
        onSubmit={async (data) => {
          setSaving(true);
          try {
            const res = await academicService.createPromotionRun(tenantId, data);
            setFeedback({ tone: "success", message: "Year-end promotion run created in draft." });
            setPromotionRuns((prev) => [res, ...prev]);
            setPromotionModalOpen(false);
          } catch (err: unknown) {
            setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
            throw err;
          } finally {
            setSaving(false);
          }
        }}
        saving={saving}
      />
      {confirmDialog}
      {rejectReasonDialog}
    </div>
  );
}
