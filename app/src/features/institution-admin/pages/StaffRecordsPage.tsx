import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { useNavigate, useParams } from "react-router-dom";
import "./StaffRecordsPage.css";
import {
  Badge,
  Button,
  DateField,
  EmptyState,
  ErrorState,
  Modal,
  ErrorSummary,
  Notice,
  PageHeader,
  Panel,
  PhoneField,
  SearchBox,
  SelectField,
  SkeletonCard,
  SkeletonText,
  Tabs,
  TextAreaField,
  TextField,
  DataTable,
  ActionMenu,
  validateEmail,
  validatePhoneNumber,
  isPhoneBlank,
  useReasonDialog,
} from "../../../design-system/components";
import { getApiErrorMessage, getApiFieldErrors } from "../../../services/apiHelper";
import { useConfirm, useFormErrors, useInstitutions } from "../../../hooks";
import { useDebounce } from "../../../hooks/useDebounce";
import { focusFormField } from "../../../lib/focusFormField";
import { useAppSelector } from "../../../store/hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { FileDrop } from "../../../components/common/FileDrop";
import { GovernanceUsersPanel } from "../components/staff/GovernanceUsersPanel";
import { governanceRoleLabel, governanceStatusLabel } from "../components/staff/governanceLabels";
import { StaffIdFormatModal } from "../components/staff/StaffIdFormatModal";
import { CreateTopUserModal } from "../../user-management/components/users/CreateTopUserModal";
import type { TopUserListItem } from "../../user-management/api/userManagementService";
import {
  CreatedCredentialsModal,
  type ProvisionedUserCredentials,
} from "../../user-management/components/users/CreatedCredentialsModal";
import {
  staffService,
  type StaffAssignment,
  type StaffDocument,
  type StaffProfile,
  type StaffProfilePayload,
  type StaffProfileSummary,
  type StaffServiceRecord,
} from "../api/staffService";
import { institutionService, type DepartmentItem } from "../api/institutionService";
import { RoleSelect } from "../components/RoleSelect";
import { StaffImportModal } from "../components/staff/StaffImportModal";
import { StaffLeaveTab, StaffPayTab } from "../components/staff/StaffMoneyTabs";
import { downloadCsv, printAsPdf, type ExportColumn } from "../../../components/common/exportList";
import { PersonRolesCard } from "../../../components/common/PersonRolesCard";
import { SignInAccountCard } from "../../../components/common/SignInAccountCard";
import { PersonPhoto } from "../../../components/common/PersonPhoto";
import { EmergencyContactPanel } from "../../../components/common/EmergencyContactPanel";
import { StaffPersonalDetailsPanel } from "../components/staff/StaffPersonalDetailsPanel";
import api from "../../../services/axios";
import { StaffOverviewTab } from "../components/staff/StaffOverviewTab";
import { StaffOnboardingChecklistPanel } from "../components/staff/StaffOnboardingChecklistPanel";
import { formatDay, getLocalDateString } from "../../../utils/dateUtils";
import { emergencyContactProblems } from "../../../lib/emergencyContactRule";

type LoadState = "idle" | "loading" | "loaded" | "error";
const EVENT_OPTIONS = [
  { value: "JOINED", label: "Joined" },
  { value: "DESIGNATION_CHANGE", label: "Designation change" },
  { value: "TRANSFER", label: "Transfer" },
  { value: "CONFIRMATION", label: "Confirmation" },
  { value: "LEAVE_OF_ABSENCE", label: "Leave of absence" },
  { value: "LEFT", label: "Left service" },
  { value: "OTHER", label: "Other" },
];
const EMPLOYMENT_TYPE_OPTIONS = [
  { value: "", label: "Not set" },
  { value: "PERMANENT", label: "Permanent" },
  { value: "CONTRACT", label: "Contract" },
  { value: "PART_TIME", label: "Part time" },
  { value: "VISITING", label: "Visiting" },
];

/** Experience is typed as text; the server wants a number or nothing. */
const yearsOrUndefined = (value: number | string | null | undefined) =>
  value === undefined || value === null || String(value).trim() === "" ? undefined : Number(value);

function humanize(value: string) {
  return value
    .replaceAll("_", " ")
    .toLowerCase()
    .split(" ")
    .map((word) => (word ? word[0].toUpperCase() + word.slice(1) : ""))
    .join(" ");
}
const today = () => getLocalDateString();
const CREATE_FIELD_IDS: Record<string, string> = {
  fullName: "new-staff-full-name",
  staffCode: "new-staff-code",
  officialEmail: "new-staff-official-email",
  personalMobile: "new-staff-mobile",
  joinedOn: "new-staff-joined-on",
  staffCategory: "new-staff-category",
  personalEmail: "new-staff-personal-email",
  dateOfBirth: "new-staff-dob",
  nationalIdLast4: "new-staff-national-id",
  emergencyName: "new-staff-emergency-name",
  emergencyRelationship: "new-staff-emergency-relationship",
  emergencyMobile: "new-staff-emergency-mobile",
  initialRoleCode: "new-staff-role",
  employmentType: "new-staff-employment-type",
  qualification: "new-staff-qualification",
  experienceYears: "new-staff-experience",
};
/** Visible labels for the "Add staff member" error summary, in form order. */
const CREATE_FIELD_LABELS: Record<string, string> = {
  fullName: "Full name",
  staffCode: "Staff ID",
  officialEmail: "Official email (login)",
  initialRoleCode: "Role",
  personalMobile: "Mobile number",
  joinedOn: "Joined on",
  staffCategory: "Staff category",
  employmentType: "Employment type",
  qualification: "Highest qualification",
  experienceYears: "Experience (years)",
  personalEmail: "Personal email",
  dateOfBirth: "Date of birth",
  nationalIdLast4: "National ID (last 4)",
  emergencyName: "Emergency contact name",
  emergencyRelationship: "Emergency contact relationship",
  emergencyMobile: "Emergency contact mobile",
};
/**
 * The server names some fields differently from this form (QA bug 4: a duplicate login came back as
 * "email", so nothing turned red). Map them onto the form's own field names.
 */
const CREATE_FIELD_ALIASES: Record<string, string> = {
  email: "officialEmail",
  username: "officialEmail",
  mobile: "personalMobile",
  displayName: "fullName",
  roleCode: "initialRoleCode",
};
/** Splits server field errors into the ones this form can show and whether any could not be placed. */
function toCreateFieldErrors(fields: Record<string, string>): { known: Record<string, string>; unplaced: boolean } {
  const known: Record<string, string> = {};
  let unplaced = false;
  for (const [key, message] of Object.entries(fields)) {
    const field = CREATE_FIELD_ALIASES[key] ?? key;
    if (CREATE_FIELD_IDS[field]) known[field] = message;
    else unplaced = true;
  }
  return { known, unplaced };
}
/** Moves the cursor to the first field with a problem, opening "More details" if it is hidden there. */
function focusFirstProblem(ids: Record<string, string>, fields: string[]) {
  const first = fields.find((field) => ids[field]);
  if (!first) return;
  window.setTimeout(() => focusFormField(ids[first]), 0);
}
/** QA S4a (decided 2026-12-13): any joining date from 1 Jan 1950 up to today, on create and edit. Mirrors the server. */
const JOINING_DATE_MIN = "1950-01-01";
const STAFF_CODE_PATTERN = /^[A-Za-z0-9][A-Za-z0-9/_-]*$/;
/** "{INST}-ST-{YY}-{SEQ:4}" -> "SAN-ST-26-0001": what the next generated Staff ID will roughly look like. */
function previewStaffCode(format: string | null | undefined, institutionCode: string | undefined): string | null {
  if (!institutionCode) return null;
  const year = new Date().getFullYear();
  return (format || "{INST}-ST-{YY}-{SEQ:4}")
    .replaceAll("{YYYY}", String(year))
    .replaceAll("{YY}", String(year % 100).padStart(2, "0"))
    .replaceAll("{INST}", institutionCode.trim().toUpperCase())
    .replace(/\{SEQ:(\d+)\}/, (_, width: string) => "1".padStart(Number(width), "0"));
}
/** Letters, spaces and . ' - only: for a name or a relationship such as "Spouse". */
const LETTERS_ONLY = /^[\p{L}][\p{L} .'-]*$/u;
const STAFF_EXPORT: ExportColumn<StaffProfile>[] = [
  [(p) => p.fullName, "Name"],
  [(p) => p.staffCode, "Staff ID"],
  [(p) => (p.roleNames ?? []).join(", "), "Role"],
  [(p) => (p.staffCategory ? humanize(p.staffCategory) : ""), "Category"],
  [(p) => p.joinedOn, "Joined on"],
  [(p) => humanize(p.employmentStatus), "Status"],
];
/** QA S8: the Governance tab exports its own rows, not the staff list. */
const GOVERNANCE_EXPORT: ExportColumn<TopUserListItem>[] = [
  [(p) => p.displayName, "Name"],
  [(p) => governanceRoleLabel(p), "Role"],
  [(p) => p.email ?? "", "Email"],
  [(p) => p.mobile ?? "", "Mobile"],
  [(p) => governanceStatusLabel(p), "Status"],
];

export default function StaffRecordsPage() {
  const navigate = useNavigate();
  const { staffId } = useParams<{ staffId: string }>();
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const userId = useAppSelector((state) => state.auth.user?.id);
  const { can, permissions } = useTenantAccess();
  const isAdminRole = ["COLLEGE_ADMIN", "UNIVERSITY_ADMIN", "TENANT_ADMIN"].includes(
    permissions?.activeRoleCode ?? "",
  );
  const canManage = can("STAFF_RECORD_MANAGE") || isAdminRole;
  const canVerify = can("STAFF_DOCUMENT_VERIFY") || isAdminRole;
  // Leave figures follow record management; the server still decides who may read attendance.
  const isOwner = ["SCHOOL_ADMIN", "COLLEGE_ADMIN"].includes(permissions?.activeRoleCode ?? "");
  const canViewSalary = can("SALARY_INDIVIDUAL_VIEW") || (isOwner && can("STAFF_RECORD_VIEW"));
  const [emergency, setEmergency] = useState({ name: "", relationship: "", mobile: "" });
  const [statusFilter, setStatusFilter] = useState("");
  const [categoryFilter, setCategoryFilter] = useState("");
  const [roleFilter, setRoleFilter] = useState("");
  const canViewOverview = can("STAFF_ATTENDANCE_CHECKIN_REVIEW") || canManage;
  const [query, setQuery] = useState("");
  const [chosenTab, setTab] = useState("");
  const tab = chosenTab || (canViewOverview ? "overview" : "profile");
  const [dialog, setDialog] = useState<
    "" | "profile" | "status" | "assignment" | "document" | "service"
  >("");
  const [state, setState] = useState<LoadState>("idle");
  const [staff, setStaff] = useState<StaffProfile[]>([]);
  const [listError, setListError] = useState("");
  const [selected, setSelected] = useState<StaffProfile | null>(null);

  useEffect(() => {
    setDialogError("");
  }, [dialog]);

  const handleSelectStaff = useCallback(
    (id: string) => {
      setTab("");
      navigate(`/admin/staff/${id}`);
    },
    [navigate],
  );
  const [etag, setEtag] = useState("");
  const [assignments, setAssignments] = useState<StaffAssignment[]>([]);
  const [summary, setSummary] = useState<StaffProfileSummary | null>(null);
  const [documents, setDocuments] = useState<StaffDocument[]>([]);
  const [records, setRecords] = useState<StaffServiceRecord[]>([]);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState("");
  // Errors from a pop-up stay inside that pop-up and are cleared when any pop-up opens or closes.
  const [dialogError, setDialogError] = useState("");
  const [feedback, setFeedback] = useState<{ tone: "success" | "danger"; message: string } | null>(
    null,
  );
  const [createOpen, setCreateOpen] = useState(
    () => new URLSearchParams(window.location.search).get("add") === "1",
  );
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState("");
  // The error summary belongs to a save attempt; checks while typing or on blur only mark the field itself.
  const [createAttempted, setCreateAttempted] = useState(false);
  const [draft, setDraft] = useState<StaffProfilePayload>({
    fullName: "",
    officialEmail: "",
    employmentStatus: "ACTIVE",
    joinedOn: today(),
  });
  const {
    fieldErrors: assignErrors,
    setFieldError: setAssignError,
    clearFieldError: clearAssignError,
    clearAll: clearAssignAll,
    setFieldErrors: setAssignErrors,
  } = useFormErrors();
  const [profileDraft, setProfileDraft] = useState<StaffProfilePayload | null>(null);
  const [savingProfile, setSavingProfile] = useState(false);
  const {
    fieldErrors: editFieldErrors,
    setFieldError: setEditFieldError,
    clearFieldError: clearEditFieldError,
    clearAll: clearEditAll,
    handleApiError: handleEditApiError,
  } = useFormErrors();

  const {
    fieldErrors: createFieldErrors,
    setFieldError: setCreateFieldError,
    clearFieldError: clearCreateFieldError,
    clearAll: clearCreateAll,
    setFieldErrors: setCreateFieldErrors,
  } = useFormErrors();
  const [assignmentDraft, setAssignmentDraft] = useState({
    institutionId: "",
    departmentId: "",
    designation: "",
    effectiveFrom: today(),
  });
  const [savingAssignment, setSavingAssignment] = useState(false);
  const [documentType, setDocumentType] = useState("DEGREE");
  const [qualificationDraft, setQualificationDraft] = useState({
    title: "",
    awardingInstitution: "",
    level: "UNDERGRADUATE",
    awardedOn: "",
  });
  const [documentFile, setDocumentFile] = useState<File | null>(null);
  const [uploading, setUploading] = useState(false);
  const [verifyingId, setVerifyingId] = useState<string | null>(null);
  const [verifyRemark, setVerifyRemark] = useState("");
  const [serviceDraft, setServiceDraft] = useState({
    eventType: "OTHER" as
      | "JOINED"
      | "DESIGNATION_CHANGE"
      | "TRANSFER"
      | "CONFIRMATION"
      | "LEAVE_OF_ABSENCE"
      | "LEFT"
      | "OTHER",
    effectiveOn: today(),
    details: "",
  });
  const [savingService, setSavingService] = useState(false);
  const [newStaffCreds, setNewStaffCreds] = useState<ProvisionedUserCredentials | null>(null);
  const [governanceOpen, setGovernanceOpen] = useState(false);
  const [idStyleOpen, setIdStyleOpen] = useState(false);
  const [directoryTab, setDirectoryTab] = useState<"staff" | "governance">("staff");
  const [governanceReload, setGovernanceReload] = useState(0);
  const [governanceRows, setGovernanceRows] = useState<TopUserListItem[]>([]);
  const onGovernanceTab = directoryTab === "governance";
  // QA S8: adding a governance member is its own action; reset and edit use the generic user actions.
  const canAddGovernance = can("TENANT_TOP_USERS_CREATE");
  // TPA-24: only the owner Admin, whose role covers the whole tenant. The server checks this too.
  const canDeactivateGovernance =
    can("USER_DEACTIVATE") &&
    permissions?.scopeType === "TENANT" &&
    ["SCHOOL_ADMIN", "COLLEGE_ADMIN", "UNIVERSITY_ADMIN"].includes(permissions.activeRoleCode ?? "");
  const [staffImportOpen, setStaffImportOpen] = useState(false);
  const [importInstitutionId, setImportInstitutionId] = useState("");
  const checklistInstitutionId =
    assignments.find((item) => item.status === "ACTIVE" && item.institutionId)?.institutionId ?? "";
  const { institutions } = useInstitutions(tenantId);
  // QA S4d: show what the generated Staff ID will look like, so "leave it empty" visibly means something.
  const createInstitution =
    institutions.find((item) => item.institutionId === importInstitutionId) ?? institutions[0];
  const [staffIdFormat, setStaffIdFormat] = useState<string | null>(null);
  useEffect(() => {
    if (!createOpen || !tenantId || !createInstitution?.institutionId) return undefined;
    let active = true;
    institutionService
      .getStaffIdFormat(tenantId, createInstitution.institutionId)
      .then((formats) => {
        if (active) setStaffIdFormat(formats.staffIdFormat);
      })
      .catch(() => {
        /* No preview: the hint falls back to the default style. */
      });
    return () => {
      active = false;
    };
  }, [createOpen, tenantId, createInstitution?.institutionId]);
  const staffCodePreview = previewStaffCode(staffIdFormat, createInstitution?.institutionCode);
  const [departments, setDepartments] = useState<DepartmentItem[]>([]);
  const latestStaffIdRef = useRef<string | null>(staffId ?? null);

  useEffect(() => {
    if (!tenantId || !assignmentDraft.institutionId) {
      setDepartments([]);
      return;
    }
    let active = true;
    institutionService
      .listDepartments(tenantId, assignmentDraft.institutionId)
      .then((res) => {
        if (active) setDepartments(Array.isArray(res) ? res : []);
      })
      .catch(() => {
        if (active) setDepartments([]);
      });
    return () => {
      active = false;
    };
  }, [tenantId, assignmentDraft.institutionId]);

  const directoryRequestRef = useRef(0);
  const loadDirectory = useCallback(
    async (search: string) => {
      if (!tenantId) return;
      const requestId = ++directoryRequestRef.current; // FE-UX-042: newest search wins
      setState("loading");
      setListError("");
      try {
        const result = await staffService.list(tenantId, search.trim());
        if (requestId !== directoryRequestRef.current) return;
        setStaff(result.items ?? []);
        setState("loaded");
      } catch (error) {
        if (requestId !== directoryRequestRef.current) return;
        setStaff([]);
        setListError(getApiErrorMessage(error));
        setState("error");
      }
    },
    [tenantId],
  );

  const loadProfile = useCallback(
    async (id: string) => {
      if (!tenantId) return;
      latestStaffIdRef.current = id;
      setDetailLoading(true);
      setDetailError("");
      try {
        const [profile, assignmentRows, documentRows, serviceRows] = await Promise.all([
          staffService.get(tenantId, id),
          staffService.listAssignments(tenantId, id),
          staffService.listDocuments(tenantId, id),
          staffService.listServiceRecords(tenantId, id),
        ]);
        if (latestStaffIdRef.current !== id) return;
        setSelected(profile.data);
        setEtag(profile.etag || `"${profile.data.version}"`);
        setProfileDraft({
          staffCode: profile.data.staffCode,
          fullName: profile.data.fullName,
          dateOfBirth: profile.data.dateOfBirth ?? "",
          personalEmail: profile.data.personalEmail ?? "",
          personalMobile: profile.data.personalMobile ?? "",
          nationalIdLast4: profile.data.nationalIdLast4 ?? "",
          employmentStatus: profile.data.employmentStatus,
          joinedOn: profile.data.joinedOn ?? "",
          leftOn: profile.data.leftOn ?? "",
          // Without this the Edit form forgot the saved category and asked for it again every time.
          staffCategory: (profile.data.staffCategory as StaffProfilePayload["staffCategory"]) ?? "",
          employmentType:
            (profile.data.employmentType as StaffProfilePayload["employmentType"]) ?? "",
          qualification: profile.data.qualification ?? "",
          experienceYears: profile.data.experienceYears ?? "",
        });
        setAssignments(assignmentRows);
        setDocuments(documentRows);
        setRecords(serviceRows);
        // PDF-SA-1/2: role + subjects for the header. Best-effort — a failure here must not hide the
        // profile, so it is wrapped against even a synchronous throw (which would otherwise fall into
        // the outer catch and show an error state instead of the tabs).
        setSummary(null);
        try {
          void Promise.resolve(staffService.profileSummary(tenantId, id))
            .then((result) => {
              if (latestStaffIdRef.current === id) setSummary(result);
            })
            .catch(() => {
              /* leave the header without the role/subjects line */
            });
        } catch {
          /* leave the header without the role/subjects line */
        }
      } catch (error) {
        if (latestStaffIdRef.current !== id) return;
        setDetailError(getApiErrorMessage(error));
      } finally {
        if (latestStaffIdRef.current === id) {
          setDetailLoading(false);
        }
      }
    },
    [tenantId],
  );

  // QA S6: search as you type (after a short pause), and clearing the box shows everyone again.
  // Enter and the Search button still search straight away.
  const debouncedQuery = useDebounce(query.trim(), 350);
  useEffect(() => {
    if (tenantId && !staffId) void loadDirectory(debouncedQuery);
  }, [tenantId, staffId, loadDirectory, debouncedQuery]);

  useEffect(() => {
    latestStaffIdRef.current = staffId ?? null;
    if (staffId) {
      setSelected(null);
      void loadProfile(staffId);
    } else {
      setSelected(null);
      setDetailError("");
      setDetailLoading(false);
    }
  }, [staffId, loadProfile]);

  /** Cancel or close: the next "Add staff member" starts with an empty form and no old errors. */
  const closeCreate = () => {
    if (creating) return;
    setCreateOpen(false);
    setCreateAttempted(false);
    setCreateError("");
    clearCreateAll();
    setDraft({ fullName: "", officialEmail: "", employmentStatus: "ACTIVE", joinedOn: today() });
    setEmergency({ name: "", relationship: "", mobile: "" });
  };

  const createStaff = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId) return;
    setCreateAttempted(true);
    const problems: Record<string, string> = {};
    if (!draft.fullName?.trim()) problems.fullName = "Enter the staff member’s full name.";
    const typedCode = draft.staffCode?.trim() ?? "";
    if (typedCode && (typedCode.length > 30 || !STAFF_CODE_PATTERN.test(typedCode)))
      problems.staffCode = "Use letters, digits and - / _ only, up to 30 characters. Or leave it empty to have one made for you.";
    const officialEmailProblem = validateEmail(draft.officialEmail ?? "", true);
    if (officialEmailProblem) problems.officialEmail = officialEmailProblem;
    const mobileProblem = validatePhoneNumber(draft.personalMobile ?? "", false);
    if (mobileProblem) problems.personalMobile = mobileProblem;
    const personalEmailProblem = validateEmail(draft.personalEmail ?? "", false);
    if (personalEmailProblem) problems.personalEmail = personalEmailProblem;
    if (draft.joinedOn) {
      if (draft.joinedOn > today()) problems.joinedOn = "The joining date cannot be in the future.";
      else if (draft.joinedOn < JOINING_DATE_MIN)
        problems.joinedOn = "Check the joining date: it is before 1950.";
    }
    if (draft.dateOfBirth && draft.dateOfBirth > today())
      problems.dateOfBirth = "The date of birth cannot be in the future.";
    if (draft.nationalIdLast4 && draft.nationalIdLast4.length !== 4)
      problems.nationalIdLast4 = "Enter exactly four letters or digits.";
    if (emergency.name.trim() && !LETTERS_ONLY.test(emergency.name.trim()))
      problems.emergencyName = "Use letters only in the name.";
    if (emergency.relationship.trim() && !LETTERS_ONLY.test(emergency.relationship.trim()))
      problems.emergencyRelationship = "Use letters only, for example Spouse or Father.";
    // Same rule as the server: a name and a mobile together, relationship optional.
    const emergencyProblems = emergencyContactProblems(emergency);
    if (emergencyProblems.name && !problems.emergencyName) problems.emergencyName = emergencyProblems.name;
    if (emergencyProblems.mobile) problems.emergencyMobile = emergencyProblems.mobile;
    if (Object.keys(problems).length > 0) {
      setCreateFieldErrors(problems);
      setCreateError("");
      focusFirstProblem(CREATE_FIELD_IDS, Object.keys(problems));
      return;
    }
    setCreating(true);
    setCreateError("");
    clearCreateAll();
    try {
      const created = await staffService.create(tenantId, {
        ...draft,
        fullName: draft.fullName.trim(),
        officialEmail: draft.officialEmail?.trim(),
        staffCode: draft.staffCode?.trim() || undefined,
        personalEmail: draft.personalEmail?.trim() || undefined,
        personalMobile: draft.personalMobile?.trim() || undefined,
        nationalIdLast4: draft.nationalIdLast4?.trim() || undefined,
        dateOfBirth: draft.dateOfBirth || undefined,
        joinedOn: draft.joinedOn || undefined,
        employmentType: draft.employmentType || undefined,
        qualification: draft.qualification?.trim() || undefined,
        experienceYears: yearsOrUndefined(draft.experienceYears),
        institutionId: importInstitutionId || institutions[0]?.institutionId || undefined,
      });
      if (emergency.name.trim() || emergency.relationship.trim() || !isPhoneBlank(emergency.mobile)) {
        await api
          .put(`/tenants/${tenantId}/staff/${created.staff.id}/emergency-contact`, emergency)
          .catch(() =>
            setFeedback({
              tone: "danger",
              message:
                "The account was created, but the emergency contact was not saved. Add it on the staff record.",
            }),
          );
        setEmergency({ name: "", relationship: "", mobile: "" });
      }
      setCreateOpen(false);
      setCreateAttempted(false);
      setDraft({ fullName: "", officialEmail: "", employmentStatus: "ACTIVE", joinedOn: today() });
      await loadDirectory("");
      setSelected(created.staff);
      await loadProfile(created.staff.id);
      setNewStaffCreds({
        displayName: created.staff.fullName,
        email: created.login.email,
        temporaryPassword: created.login.temporaryPassword,
        message: created.login.initialRole
          ? `Initial role: ${humanize(created.login.initialRole)}.`
          : "The person is added to this institution. No role was assigned yet, so they cannot use the application until you give them a role.",
      });
    } catch (error) {
      const { known, unplaced } = toCreateFieldErrors(getApiFieldErrors(error));
      setCreateFieldErrors(known);
      // Only promise "marked in red" when something is: otherwise say what the server said.
      setCreateError(Object.keys(known).length === 0 || unplaced ? getApiErrorMessage(error) : "");
      focusFirstProblem(CREATE_FIELD_IDS, Object.keys(CREATE_FIELD_LABELS).filter((field) => known[field]));
    } finally {
      setCreating(false);
    }
  };

  const saveProfile = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !selected || !profileDraft || !etag) return;
    setSavingProfile(true);
    setFeedback(null);
    setDialogError("");
    clearEditAll();
    try {
      const result = await staffService.update(tenantId, selected.id, etag, {
        ...profileDraft,
        fullName: profileDraft.fullName?.trim(),
        staffCode: profileDraft.staffCode?.trim() || undefined,
        personalEmail: profileDraft.personalEmail?.trim() || "",
        personalMobile: profileDraft.personalMobile?.trim() || "",
        nationalIdLast4: profileDraft.nationalIdLast4?.trim() || "",
        dateOfBirth: profileDraft.dateOfBirth || undefined,
        joinedOn: profileDraft.joinedOn || undefined,
        leftOn: profileDraft.leftOn || undefined,
        employmentType: profileDraft.employmentType ?? "",
        qualification: profileDraft.qualification?.trim() ?? "",
        experienceYears: yearsOrUndefined(profileDraft.experienceYears),
      });
      setSelected(result.data);
      setEtag(result.etag || `"${result.data.version}"`);
      setDialog("");
      setFeedback({ tone: "success", message: "Staff profile updated." });
      // Re-read the saved record so every field, the edit form and the version tag match the server, not the shorter reply.
      await loadProfile(selected.id);
      await loadDirectory(query);
    } catch (error) {
      handleEditApiError(error);
      const statusCode = (error as { response?: { status?: number } })?.response?.status;
      setDialogError(
        statusCode === 409 || statusCode === 412
          ? "This staff profile changed after you opened it. Reload the record before saving."
          : getApiErrorMessage(error),
      );
    } finally {
      setSavingProfile(false);
    }
  };

  /** Saves only the status (and the leaving date), so nothing else on the profile is re-sent or cleared. */
  const { confirm: confirmStatus, dialog: statusConfirmDialog } = useConfirm();
  const { ask: askRejectReason, dialog: rejectReasonDialog } = useReasonDialog();
  const saveStatus = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !selected || !profileDraft || !etag) return;
    const nextStatus = profileDraft.employmentStatus ?? "ACTIVE";
    if (nextStatus === "LEFT" && !profileDraft.leftOn) {
      setEditFieldError("leftOn", "Enter the date the person left service.");
      return;
    }
    // UX-12: status switches sign-in on or off, so it is confirmed first (students already confirm a withdrawal).
    if (nextStatus !== (selected.employmentStatus ?? "ACTIVE")) {
      const label = nextStatus === "ACTIVE" ? "Active" : nextStatus === "LEFT" ? "Left service" : "Inactive";
      const ok = await confirmStatus({
        title: `Set ${selected.fullName} to ${label}?`,
        message: nextStatus === "ACTIVE"
          ? "Their sign-in will work again."
          : "Their sign-in will be switched off straight away. You can set them back to Active later.",
        confirmLabel: `Yes, set to ${label}`,
        confirmTone: nextStatus === "ACTIVE" ? "primary" : "danger",
      });
      if (!ok) return;
    }
    setSavingProfile(true);
    setFeedback(null);
    setDialogError("");
    clearEditAll();
    try {
      const result = await staffService.update(tenantId, selected.id, etag, {
        employmentStatus: nextStatus,
        ...(nextStatus === "LEFT" ? { leftOn: profileDraft.leftOn } : {}),
      });
      setSelected(result.data);
      setEtag(result.etag || `"${result.data.version}"`);
      setProfileDraft({
        ...profileDraft,
        employmentStatus: result.data.employmentStatus,
        leftOn: result.data.leftOn ?? "",
      });
      setDialog("");
      setFeedback({
        tone: "success",
        message:
          nextStatus === "ACTIVE"
            ? "Staff status set to Active. Their sign-in works again."
            : `Staff status set to ${nextStatus === "LEFT" ? "Left service" : "Inactive"}. Their sign-in is switched off.`,
      });
      await loadDirectory(query);
    } catch (error) {
      handleEditApiError(error);
      const statusCode = (error as { response?: { status?: number } })?.response?.status;
      setDialogError(
        statusCode === 409 || statusCode === 412
          ? "This staff profile changed after you opened it. Reload the record before saving."
          : getApiErrorMessage(error),
      );
    } finally {
      setSavingProfile(false);
    }
  };

  const addAssignment = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !selected) return;
    clearAssignAll();
    if (!assignmentDraft.designation.trim()) {
      setAssignError("designation", "Enter the designation, for example Vice Principal.");
      setDialogError("Some details need fixing. Check the fields marked in red.");
      return;
    }
    if (!assignmentDraft.effectiveFrom) {
      setAssignError("effectiveFrom", "Choose the date this assignment starts.");
      setDialogError("Some details need fixing. Check the fields marked in red.");
      return;
    }
    setSavingAssignment(true);
    setFeedback(null);
    setDialogError("");
    try {
      await staffService.addAssignment(tenantId, selected.id, {
        institutionId: assignmentDraft.institutionId.trim() || undefined,
        departmentId: assignmentDraft.departmentId.trim() || undefined,
        designation: assignmentDraft.designation.trim(),
        effectiveFrom: assignmentDraft.effectiveFrom,
      });
      setAssignmentDraft({
        institutionId: "",
        departmentId: "",
        designation: "",
        effectiveFrom: today(),
      });
      // FE-ERROR-008: the assignment is saved; a failed refresh must not read as a failed save.
      let refreshed = true;
      try {
        setAssignments(await staffService.listAssignments(tenantId, selected.id));
        await loadDirectory(query);
      } catch {
        refreshed = false;
      }
      setDialog("");
      setFeedback(
        refreshed
          ? { tone: "success", message: "Staff assignment added." }
          : {
              tone: "danger",
              message:
                "Staff assignment added. Saved, but the list could not be refreshed. Reload the page to see it.",
            },
      );
    } catch (error) {
      const fields = getApiFieldErrors(error);
      if (Object.keys(fields).length > 0) {
        setAssignErrors(fields);
        setDialogError("Some details need fixing. Check the fields marked in red.");
      } else {
        setDialogError(getApiErrorMessage(error));
      }
    } finally {
      setSavingAssignment(false);
    }
  };

  const uploadDocument = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !selected || !documentFile) {
      setDialogError("Choose a document file first.");
      return;
    }
    setUploading(true);
    setFeedback(null);
    setDialogError("");
    try {
      const institutionId =
        assignments.find((item) => item.status === "ACTIVE")?.institutionId ?? undefined;
      const file = await staffService.uploadDocument(tenantId, documentFile, institutionId);
      if (file.scanStatus !== "CLEAN" || file.status !== "ACTIVE") {
        throw new Error(
          "The file is still being scanned or was rejected. Refresh the directory after scanning finishes.",
        );
      }
      await staffService.attachDocument(tenantId, selected.id, {
        documentType,
        fileId: file.fileId,
        ...(documentType === "DEGREE" &&
        qualificationDraft.title.trim() &&
        qualificationDraft.awardingInstitution.trim()
          ? {
              qualificationTitle: qualificationDraft.title.trim(),
              awardingInstitution: qualificationDraft.awardingInstitution.trim(),
              qualificationLevel: qualificationDraft.level,
              awardedOn: qualificationDraft.awardedOn || undefined,
            }
          : {}),
      });
      setDocuments(await staffService.listDocuments(tenantId, selected.id));
      setDocumentFile(null);
      setQualificationDraft({
        title: "",
        awardingInstitution: "",
        level: "UNDERGRADUATE",
        awardedOn: "",
      });
      setDialog("");
      setFeedback({
        tone: "success",
        message:
          "Document scanned and attached. Verification must be completed by another authorized person.",
      });
    } catch (error) {
      setDialogError(getApiErrorMessage(error));
    } finally {
      setUploading(false);
    }
  };

  const verifyDocument = async (document: StaffDocument, decision: "VERIFIED" | "REJECTED") => {
    if (!tenantId) return;
    let remark = verifyRemark.trim() || undefined;
    if (decision === "REJECTED") {
      const reason = await askRejectReason({
        title: "Reject this document",
        description: "The reason is recorded with the document.",
        label: "Reason for rejecting",
        confirmLabel: "Reject document",
        confirmTone: "danger",
        initialValue: verifyRemark.trim(),
      });
      if (!reason) return;
      remark = reason;
    }
    setVerifyingId(document.id);
    setFeedback(null);
    try {
      await staffService.verifyDocument(tenantId, document.id, {
        verificationStatus: decision,
        remark,
      });
      let refreshed = true;
      try {
        setDocuments(await staffService.listDocuments(tenantId, document.staffProfileId));
      } catch {
        refreshed = false;
      }
      setVerifyRemark("");
      setFeedback(
        refreshed
          ? { tone: "success", message: `Document marked ${humanize(decision).toLowerCase()}.` }
          : {
              tone: "danger",
              message: `Document marked ${humanize(decision).toLowerCase()}. Saved, but the list could not be refreshed. Reload the page to see it.`,
            },
      );
    } catch (error) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(error) });
    } finally {
      setVerifyingId(null);
    }
  };

  const addServiceRecord = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !selected) return;
    if (!serviceDraft.details.trim()) {
      setDialogError("Enter the service record details.");
      return;
    }
    setSavingService(true);
    setFeedback(null);
    setDialogError("");
    try {
      await staffService.addServiceRecord(tenantId, selected.id, {
        ...serviceDraft,
        details: serviceDraft.details.trim(),
      });
      let refreshed = true;
      try {
        setRecords(await staffService.listServiceRecords(tenantId, selected.id));
      } catch {
        refreshed = false;
      }
      setServiceDraft({ eventType: "OTHER", effectiveOn: today(), details: "" });
      setDialog("");
      setFeedback(
        refreshed
          ? { tone: "success", message: "Service history entry added." }
          : {
              tone: "danger",
              message:
                "Service history entry added. Saved, but the list could not be refreshed. Reload the page to see it.",
            },
      );
    } catch (error) {
      setDialogError(getApiErrorMessage(error));
    } finally {
      setSavingService(false);
    }
  };

  if (!tenantId)
    return (
      <div className="app-page">
        <PageHeader
          title="Staff"
          description="View staff profiles and the institutions they are assigned to."
        />
        <ErrorState
          title="Tenant context unavailable"
          message="Sign in with an institution account to access staff records."
        />
      </div>
    );

  const institutionId = importInstitutionId || institutions[0]?.institutionId || "";
  const shown = staff.filter(
    (p) =>
      (!statusFilter || p.employmentStatus === statusFilter) &&
      (!categoryFilter || p.staffCategory === categoryFilter) &&
      (!roleFilter ||
        (roleFilter === "NONE" ? !p.roleNames?.length : Boolean(p.roleNames?.includes(roleFilter)))),
  );
  // A chosen role stays in the list even when the search leaves nobody with it.
  const roleChoices = [
    ...new Set([
      ...staff.flatMap((p) => p.roleNames ?? []),
      ...(roleFilter && roleFilter !== "NONE" ? [roleFilter] : []),
    ]),
  ].sort();
  const staffInstitution = checklistInstitutionId || institutionId;
  const institutionName = (id?: string | null) =>
    id
      ? (institutions.find((item) => item.institutionId === id)?.institutionName ??
        "Another institution")
      : "All institutions";
  const roleLine = (summary?.roles ?? []).map((r) => r.name).join(" · ");
  const header = staffId ? (
    <PageHeader
      title={selected?.fullName ?? "Staff member"}
      description={
        selected
          ? `${selected.staffCode} · ${humanize(selected.employmentStatus)}${roleLine ? ` · ${roleLine}` : ""}`
          : "Staff record"
      }
      actions={
        <>
          {canManage && selected && (
            <Button
              onClick={() => {
                setTab("profile");
                setDialog("profile");
              }}
            >
              Edit profile
            </Button>
          )}
          {canManage && selected && (
            <Button variant="secondary" onClick={() => setDialog("status")}>
              Change status
            </Button>
          )}
          <Button variant="secondary" onClick={() => navigate("/admin/staff")}>
            Back to staff
          </Button>
        </>
      }
    />
  ) : (
    <PageHeader
      title={onGovernanceTab ? "Governance" : "Staff"}
      description={
        onGovernanceTab
          ? "Management and governing body members who can sign in. They are not staff records."
          : "Find a staff member and open their record."
      }
      actions={
        <>
          {onGovernanceTab
            ? canAddGovernance && <Button onClick={() => setGovernanceOpen(true)}>Add governance member</Button>
            : canManage && <Button onClick={() => { setCreateAttempted(false); setCreateOpen(true); }}>Add staff member</Button>}
          <ActionMenu
            label="Export"
            items={[
              {
                label: "Save as PDF",
                disabled: onGovernanceTab ? !governanceRows.length : !shown.length,
                onSelect: () => {
                  const opened = onGovernanceTab
                    ? printAsPdf("Governance", GOVERNANCE_EXPORT, governanceRows)
                    : printAsPdf("Staff", STAFF_EXPORT, shown);
                  if (!opened)
                    setFeedback({
                      tone: "danger",
                      message: "Allow pop-ups for this site to save the PDF.",
                    });
                },
              },
              {
                label: "Download for Excel",
                disabled: onGovernanceTab ? !governanceRows.length : !shown.length,
                onSelect: () =>
                  onGovernanceTab
                    ? downloadCsv("governance", GOVERNANCE_EXPORT, governanceRows)
                    : downloadCsv("staff", STAFF_EXPORT, shown),
              },
            ]}
          />
          {/* The More items are all about staff records, so the Governance tab has none. */}
          {!onGovernanceTab && <ActionMenu
            label="More"
            items={[
              ...(canManage
                ? [
                    {
                      label: "Add staff from a file",
                      disabled: !institutionId,
                      onSelect: () => {
                        setImportInstitutionId(institutionId);
                        setStaffImportOpen(true);
                      },
                    },
                    { label: "Add management user", onSelect: () => setGovernanceOpen(true) },
                    {
                      label: "Staff ID style",
                      disabled: !institutionId,
                      onSelect: () => setIdStyleOpen(true),
                    },
                  ]
                : []),
              ...(institutionId
                ? [
                    {
                      label: "People readiness",
                      onSelect: () =>
                        navigate("/admin/institutions/" + institutionId + "/people-readiness"),
                    },
                  ]
                : []),
            ]}
          />}
        </>
      }
    />
  );

  return (
    <div className="app-page">
      {statusConfirmDialog}
      {rejectReasonDialog}
      {header}
      {staffId && summary && summary.subjects.length > 0 && (
        <p className="app-note" aria-label="Subjects handled">
          Subjects handled:{" "}
          {summary.subjects
            .map((s) => (s.class ? `${s.subject} (${s.class})` : s.subject))
            .join(", ")}
        </p>
      )}
      {feedback && <Notice tone={feedback.tone}>{feedback.message}</Notice>}
      {!staffId && (
        <Tabs
          ariaLabel="Staff directory sections"
          activeId={directoryTab}
          onChange={(id) => setDirectoryTab(id as "staff" | "governance")}
          items={[
            { id: "staff", label: "Staff" },
            { id: "governance", label: "Governance" },
          ]}
        />
      )}
      {!staffId && directoryTab === "governance" && (
        <section className="app-panel" aria-label="Governance users">
          <GovernanceUsersPanel
            tenantId={tenantId}
            canAdd={canAddGovernance}
            onAdd={() => setGovernanceOpen(true)}
            reloadKey={governanceReload}
            onLoaded={setGovernanceRows}
            canResetPassword={can("USER_PASSWORD_RESET_UNLOCK")}
            canEditDetails={can("USER_EDIT")}
            canDeactivate={canDeactivateGovernance}
            currentUserId={userId}
          />
        </section>
      )}
      {!staffId && directoryTab === "staff" && (
        <>
          <section className="app-panel" aria-label="Find staff">
            <form
              className="app-filter-bar"
              role="search"
              onSubmit={(event) => {
                event.preventDefault();
                void loadDirectory(query);
              }}
            >
              <SearchBox
                label="Search"
                value={query}
                onChange={setQuery}
                placeholder="Search staff name or code"
              />
              {institutions.length > 1 && (
                <SelectField
                  autoSingle
                  id="staff-active-institution"
                  label="Institution"
                  value={institutionId}
                  onChange={(e) => setImportInstitutionId(e.target.value)}
                  options={institutions.map((item) => ({
                    value: item.institutionId,
                    label: item.institutionName,
                  }))}
                />
              )}
              <SelectField
                id="staff-filter-role"
                label="Role"
                value={roleFilter}
                onChange={(e) => setRoleFilter(e.target.value)}
                options={[
                  { value: "", label: "All roles" },
                  ...roleChoices.map((role) => ({ value: role, label: role })),
                  { value: "NONE", label: "No role" },
                ]}
              />
              <SelectField
                id="staff-filter-category"
                label="Category"
                value={categoryFilter}
                onChange={(e) => setCategoryFilter(e.target.value)}
                options={[
                  { value: "", label: "All categories" },
                  { value: "TEACHING", label: "Teaching" },
                  { value: "NON_TEACHING", label: "Non-teaching" },
                  { value: "CONTRACT", label: "Contract" },
                ]}
              />
              <SelectField
                id="staff-filter-status"
                label="Status"
                value={statusFilter}
                onChange={(e) => setStatusFilter(e.target.value)}
                options={[
                  { value: "", label: "All" },
                  { value: "ACTIVE", label: "Active" },
                  { value: "INACTIVE", label: "Inactive" },
                  { value: "LEFT", label: "Left service" },
                ]}
              />
              <Button type="submit" busy={state === "loading"}>
                Search
              </Button>
            </form>
          </section>
          <Panel
            title="Staff list"
            description={
              state === "loaded"
                ? `${shown.length} ${shown.length === 1 ? "staff member" : "staff members"}. Select a row to open the record.`
                : "Select a row to open the record."
            }
          >
            {state === "loading" && (
              <SkeletonCard>
                <SkeletonText height="1rem" width="55%" />
                <SkeletonText lines={5} />
              </SkeletonCard>
            )}
            {state === "error" && (
              <ErrorState
                title="Could not load staff"
                message={listError}
                action={
                  <Button variant="secondary" onClick={() => void loadDirectory(query)}>
                    Retry
                  </Button>
                }
              />
            )}
            {state === "loaded" && staff.length === 0 && (
              <EmptyState
                title={query ? "No matching staff records" : "Your staff directory is empty"}
                description={
                  query
                    ? "Try a different name or staff code, or clear your search."
                    : "Add your first staff member to start the list."
                }
                icon="users"
                action={
                  !query && canManage ? (
                    <Button onClick={() => { setCreateAttempted(false); setCreateOpen(true); }}>Add staff member</Button>
                  ) : undefined
                }
              />
            )}
            {state === "loaded" && staff.length > 0 && (
              <DataTable
                headers={["Name", "Staff ID", "Role", "Category", "Joined on", "Status"]}
                ariaLabel="Staff directory"
                empty={!shown.length}
                emptyMessage="No staff match these filters."
              >
                {shown.map((person) => (
                  <tr
                    key={person.id}
                    style={{ cursor: "pointer" }}
                    onClick={() => handleSelectStaff(person.id)}
                  >
                    <td>
                      <Button
                        variant="tertiary"
                        size="sm"
                        aria-label={`Open ${person.fullName}`}
                        onClick={(event) => {
                          event.stopPropagation();
                          handleSelectStaff(person.id);
                        }}
                      >
                        <strong>{person.fullName}</strong>
                      </Button>
                    </td>
                    <td>{person.staffCode}</td>
                    <td>{person.roleNames?.length ? person.roleNames.join(", ") : "No role"}</td>
                    <td>{person.staffCategory ? humanize(person.staffCategory) : "Not set"}</td>
                    <td>{person.joinedOn ? formatDay(person.joinedOn) : "—"}</td>
                    <td>
                      <Badge tone={person.employmentStatus === "ACTIVE" ? "success" : "neutral"}>
                        {humanize(person.employmentStatus)}
                      </Badge>
                    </td>
                  </tr>
                ))}
              </DataTable>
            )}
          </Panel>
        </>
      )}

      {staffId && (
        <>
          {!selected && !detailLoading && !detailError && (
            <EmptyState
              title="Staff profile unavailable"
              description="This staff record could not be opened with your role."
              icon="users"
            />
          )}
          {detailLoading && (
            <SkeletonCard>
              <SkeletonText height="1.25rem" width="55%" />
              <SkeletonText lines={5} />
            </SkeletonCard>
          )}
          {detailError && (
            <ErrorState
              title="Could not load staff details"
              message={detailError}
              action={
                selected ? (
                  <Button variant="secondary" onClick={() => void loadProfile(selected.id)}>
                    Retry
                  </Button>
                ) : undefined
              }
            />
          )}
          {selected && !detailLoading && !detailError && (
            <>
              <Tabs
                ariaLabel="Staff record sections"
                activeId={tab}
                onChange={setTab}
                items={[
                  ...(canViewOverview ? [{ id: "overview", label: "Overview" }] : []),
                  { id: "profile", label: "Profile" },
                  { id: "leave", label: "Leave" },
                  ...(canViewSalary ? [{ id: "pay", label: "Salary" }] : []),
                  { id: "assignments", label: "Assignments", count: assignments.length },
                  { id: "documents", label: "Documents", count: documents.length },
                  { id: "history", label: "Service history" },
                  { id: "checklist", label: "Joining checklist" },
                  { id: "access", label: "Sign-in & roles" },
                ]}
              />
              {tab === "overview" && canViewOverview && (
                <StaffOverviewTab tenantId={tenantId!} staffId={selected.id} />
              )}
              {tab === "leave" && (
                <StaffLeaveTab
                  tenantId={tenantId!}
                  institutionId={staffInstitution}
                  staffId={selected.id}
                />
              )}
              {tab === "pay" && canViewSalary && (
                <StaffPayTab
                  tenantId={tenantId!}
                  institutionId={staffInstitution}
                  staffId={selected.id}
                />
              )}
              {tab === "profile" && (
                <Panel title="Photo">
                  <div className="app-panel__body">
                    <PersonPhoto tenantId={tenantId!} person="staff" profileId={selected.id} name={selected.fullName} canEdit={can("STAFF_RECORD_MANAGE")} />
                  </div>
                </Panel>
              )}
              {tab === "profile" && canManage && (
                <StaffPersonalDetailsPanel tenantId={tenantId!} staffId={selected.id} refreshKey={etag} />
              )}
              {tab === "profile" && (
                <EmergencyContactPanel
                  url={`/tenants/${tenantId}/staff/${selected.id}/emergency-contact`}
                  canEdit={canManage}
                />
              )}
              {tab === "checklist" &&
                (checklistInstitutionId ? (
                  <StaffOnboardingChecklistPanel
                    tenantId={tenantId!}
                    institutionId={checklistInstitutionId}
                    staffId={selected.id}
                  />
                ) : (
                  <Notice tone="info" inline>
                    This staff member has no active institution assignment, so an institution
                    checklist cannot be shown. Add an institution assignment first or contact your
                    Admin.
                  </Notice>
                ))}
              {tab === "profile" &&
                (
                  [
                    [
                      "Personal",
                      [
                        ["Full name", selected.fullName],
                        ["Staff ID", selected.staffCode],
                        // QA bug 5: these are saved at creation but were never shown, so the record
                        // looked like only name and email were kept. The API returns them only to
                        // staff managers, so other viewers do not see empty rows that mean "hidden".
                        ...(canManage
                          ? ([
                              ["Mobile number", selected.personalMobile],
                              ["Personal email", selected.personalEmail],
                              ["Date of birth", selected.dateOfBirth],
                              ["National ID (last 4)", selected.nationalIdLast4],
                            ] as [string, string | null | undefined][])
                          : []),
                      ],
                    ],
                    [
                      "Employment",
                      [
                        ["Status", humanize(selected.employmentStatus)],
                        [
                          "Category",
                          selected.staffCategory ? humanize(selected.staffCategory) : "",
                        ],
                        [
                          "Employment type",
                          selected.employmentType ? humanize(selected.employmentType) : "",
                        ],
                        ["Qualification", selected.qualification],
                        ["Experience (years)", selected.experienceYears],
                        ["Joined on", selected.joinedOn],
                        ["Left on", selected.leftOn],
                      ],
                    ],
                  ] as [string, [string, string | number | null | undefined][]][]
                ).map(([heading, fields]) => (
                  <Panel key={heading} title={heading}>
                    <dl className="app-definition-grid app-form">
                      {fields.map(([label, value]) => (
                        <div key={label}>
                          <dt>{label}</dt>
                          <dd>{value ?? "—"}</dd>
                        </div>
                      ))}
                    </dl>
                  </Panel>
                ))}

              {tab === "assignments" && (
                <Panel
                  action={
                    canManage ? (
                      <Button onClick={() => setDialog("assignment")}>Add assignment</Button>
                    ) : undefined
                  }
                  title="Assignments"
                  description="Assign the staff member to an institution or department with an effective date."
                >
                  {assignments.length === 0 ? (
                    <EmptyState
                      title="No assignments recorded"
                      description="A staff profile must have an active assignment to appear in an institution or department directory."
                    />
                  ) : (
                    <DataTable
                      headers={[
                        "Designation",
                        "Institution",
                        "Department",
                        "Effective from",
                        "Status",
                      ]}
                      ariaLabel="Staff institution assignments"
                      empty={assignments.length === 0}
                    >
                      {assignments.map((item) => (
                        <tr key={item.id}>
                          <td>{item.designation}</td>
                          <td>{institutionName(item.institutionId)}</td>
                          <td>
                            {departments.find((d) => d.departmentId === item.departmentId)
                              ?.departmentName ?? "—"}
                          </td>
                          <td>{item.effectiveFrom}</td>
                          <td>
                            <Badge tone={item.status === "ACTIVE" ? "success" : "neutral"}>
                              {humanize(item.status)}
                            </Badge>
                          </td>
                        </tr>
                      ))}
                    </DataTable>
                  )}
                </Panel>
              )}

              {tab === "documents" && (
                <Panel
                  action={
                    canManage ? (
                      <Button onClick={() => setDialog("document")}>Add document</Button>
                    ) : undefined
                  }
                  title="Documents"
                  description="Upload supporting documents for scanning and attach them to this profile. An authorized second person must verify them."
                >
                  {documents.length === 0 ? (
                    <EmptyState
                      title="No documents attached"
                      description="Add a degree certificate, identity proof or other supporting document."
                      icon="book"
                    />
                  ) : (
                    <DataTable
                      headers={["Document", "Status", "Review"]}
                      ariaLabel="Staff documents"
                    >
                      {documents.map((doc) => (
                        <tr key={doc.id}>
                          <td>{humanize(doc.documentType)}</td>
                          <td>{humanize(doc.verificationStatus)}</td>
                          <td>
                            {canVerify &&
                            doc.verificationStatus === "UPLOADED" &&
                            doc.createdBy !== userId ? (
                              <span className="app-action-group">
                                <Button
                                  size="sm"
                                  variant="secondary"
                                  disabled={verifyingId === doc.id}
                                  onClick={() => void verifyDocument(doc, "VERIFIED")}
                                >
                                  Verify
                                </Button>
                                <Button
                                  size="sm"
                                  variant="tertiary"
                                  disabled={verifyingId === doc.id}
                                  onClick={() => void verifyDocument(doc, "REJECTED")}
                                >
                                  Reject
                                </Button>
                              </span>
                            ) : doc.createdBy === userId &&
                              doc.verificationStatus === "UPLOADED" ? (
                              "Awaiting independent review"
                            ) : (
                              "—"
                            )}
                          </td>
                        </tr>
                      ))}
                    </DataTable>
                  )}

                  {canVerify &&
                    documents.some(
                      (doc) => doc.verificationStatus === "UPLOADED" && doc.createdBy !== userId,
                    ) && (
                      <TextField
                        id="staff-doc-remark"
                        label="Verification note (optional)"
                        maxLength={1000}
                        value={verifyRemark}
                        onChange={(e) => setVerifyRemark(e.target.value)}
                      />
                    )}
                </Panel>
              )}

              {tab === "history" && (
                <Panel
                  action={
                    canManage ? (
                      <Button onClick={() => setDialog("service")}>Add record</Button>
                    ) : undefined
                  }
                  title="Service history"
                  description="Record employment events and other staff service history."
                >
                  {records.length === 0 ? (
                    <EmptyState
                      title="No service history yet"
                      description="Use Add record to create the first one."
                      icon="clock"
                    />
                  ) : (
                    <DataTable
                      headers={["Event", "Effective on", "Details"]}
                      ariaLabel="Staff service history"
                    >
                      {records.map((record) => (
                        <tr key={record.id}>
                          <td>{humanize(record.eventType)}</td>
                          <td>{record.effectiveOn}</td>
                          <td>{record.details}</td>
                        </tr>
                      ))}
                    </DataTable>
                  )}
                </Panel>
              )}

              {tab === "access" && (
                <>
                  <PersonRolesCard userAccountId={selected.userAccountId} />
                  <SignInAccountCard
                    userAccountId={selected.userAccountId}
                    noAccountText="This staff member has no sign-in account yet."
                    name={selected.fullName}
                    email={selected.personalEmail ?? undefined}
                  />
                </>
              )}
            </>
          )}
        </>
      )}

      {tenantId && importInstitutionId && (
        <StaffImportModal
          tenantId={tenantId}
          institutionId={importInstitutionId}
          isOpen={staffImportOpen}
          onClose={() => setStaffImportOpen(false)}
          onComplete={() => {
            void loadDirectory("");
          }}
        />
      )}
      {tenantId && institutionId && (
        <StaffIdFormatModal
          tenantId={tenantId}
          institutionId={institutionId}
          institutionCode={
            institutions.find((item) => item.institutionId === institutionId)?.institutionCode ??
            "INST"
          }
          institutionName={
            institutions.find((item) => item.institutionId === institutionId)?.institutionName ?? ""
          }
          isOpen={idStyleOpen}
          onClose={() => setIdStyleOpen(false)}
          onSaved={(message) => {
            setIdStyleOpen(false);
            setFeedback({ tone: "success", message });
          }}
        />
      )}
      {tenantId && (
        <CreateTopUserModal
          tenantId={tenantId}
          isOpen={governanceOpen}
          onClose={() => setGovernanceOpen(false)}
          onCreated={(topUser) => {
            setGovernanceOpen(false);
            setGovernanceReload((value) => value + 1);
            setDirectoryTab("governance");
            setNewStaffCreds({
              displayName: topUser.displayName,
              email: topUser.email,
              temporaryPassword: topUser.temporaryPassword,
              message: topUser.message,
              twoStepLoginRequired: topUser.twoStepLoginRequired,
            });
          }}
        />
      )}
      <CreatedCredentialsModal
        isOpen={!!newStaffCreds}
        user={newStaffCreds ?? { displayName: "" }}
        onClose={() => setNewStaffCreds(null)}
        kicker="STAFF ACCOUNT CREATED"
        title="Staff account created"
        description="Share this temporary password securely with the staff member."
      />

      <Modal
        isOpen={dialog === "profile"}
        onClose={() => setDialog("")}
        title="Edit profile"
        description={selected?.fullName ?? ""}
        size="lg"
      >
        {profileDraft && (
          <form onSubmit={saveProfile} className="app-form">
            {dialogError && <Notice tone="danger">{dialogError}</Notice>}
            <div className="app-form-grid">
              <TextField
                id="staff-edit-code"
                label="Staff code"
                maxLength={30}
                value={profileDraft.staffCode ?? ""}
                onChange={(e) => setProfileDraft({ ...profileDraft, staffCode: e.target.value })}
                disabled={!canManage}
                fieldName="staffCode"
                error={editFieldErrors.staffCode}
                clearFieldError={clearEditFieldError}
              />
              <TextField
                id="staff-edit-name"
                label="Full name"
                required
                maxLength={150}
                value={profileDraft.fullName ?? ""}
                onChange={(e) => setProfileDraft({ ...profileDraft, fullName: e.target.value })}
                disabled={!canManage}
                fieldName="fullName"
                error={editFieldErrors.fullName}
                setFieldError={setEditFieldError}
                clearFieldError={clearEditFieldError}
              />
              <TextField
                id="staff-edit-email"
                label="Personal email"
                type="email"
                maxLength={254}
                value={profileDraft.personalEmail ?? ""}
                onChange={(e) =>
                  setProfileDraft({ ...profileDraft, personalEmail: e.target.value })
                }
                disabled={!canManage}
                fieldName="personalEmail"
                error={editFieldErrors.personalEmail}
                setFieldError={setEditFieldError}
                clearFieldError={clearEditFieldError}
              />
              <PhoneField
                id="staff-edit-mobile"
                label="Mobile number"
                value={profileDraft.personalMobile ?? ""}
                onChange={(e) => {
                  setProfileDraft({ ...profileDraft, personalMobile: e.target.value });
                  clearEditFieldError("personalMobile");
                }}
                disabled={!canManage}
                fieldName="personalMobile"
                error={editFieldErrors.personalMobile}
                setFieldError={setEditFieldError}
                clearFieldError={clearEditFieldError}
              />
              <DateField
                id="staff-edit-dob"
                label="Date of birth"
                value={profileDraft.dateOfBirth ?? ""}
                onChange={(e) => setProfileDraft({ ...profileDraft, dateOfBirth: e.target.value })}
                disabled={!canManage}
              />
              <TextField
                id="staff-edit-national"
                label="National ID (last four only)"
                maxLength={4}
                value={profileDraft.nationalIdLast4 ?? ""}
                onChange={(e) =>
                  setProfileDraft({
                    ...profileDraft,
                    nationalIdLast4: e.target.value.replace(/\D/g, ""),
                  })
                }
                disabled={!canManage}
              />
              <SelectField
                id="staff-edit-status"
                label="Employment status"
                value={profileDraft.employmentStatus ?? "ACTIVE"}
                onChange={(e) =>
                  setProfileDraft({ ...profileDraft, employmentStatus: e.target.value })
                }
                disabled={!canManage}
                options={[
                  { value: "ACTIVE", label: "Active" },
                  { value: "INACTIVE", label: "Inactive" },
                  { value: "LEFT", label: "Left service" },
                ]}
              />
              <SelectField
                id="staff-edit-category"
                label="Staff category"
                value={profileDraft.staffCategory ?? ""}
                onChange={(e) =>
                  setProfileDraft({
                    ...profileDraft,
                    staffCategory: e.target.value as StaffProfilePayload["staffCategory"],
                  })
                }
                disabled={!canManage}
                hint="Teaching, non-teaching or contract. It decides which leave rules apply. Leave cannot be requested until it is set."
                options={[
                  { value: "", label: "Set the staff category first" },
                  { value: "TEACHING", label: "Teaching" },
                  { value: "NON_TEACHING", label: "Non-teaching" },
                  { value: "CONTRACT", label: "Contract" },
                ]}
              />
              <SelectField
                id="staff-edit-employment-type"
                label="Employment type"
                value={profileDraft.employmentType ?? ""}
                onChange={(e) =>
                  setProfileDraft({
                    ...profileDraft,
                    employmentType: e.target.value as StaffProfilePayload["employmentType"],
                  })
                }
                disabled={!canManage}
                options={EMPLOYMENT_TYPE_OPTIONS}
              />
              <TextField
                id="staff-edit-qualification"
                label="Highest qualification"
                maxLength={200}
                value={profileDraft.qualification ?? ""}
                onChange={(e) =>
                  setProfileDraft({ ...profileDraft, qualification: e.target.value })
                }
                disabled={!canManage}
                placeholder="For example MSc Mathematics"
              />
              <TextField
                id="staff-edit-experience"
                label="Experience (years)"
                type="number"
                min="0"
                max="60"
                step="0.5"
                value={profileDraft.experienceYears ?? ""}
                onChange={(e) =>
                  setProfileDraft({ ...profileDraft, experienceYears: e.target.value })
                }
                disabled={!canManage}
              />
              <DateField
                id="staff-edit-joined"
                label="Joined on"
                min={JOINING_DATE_MIN}
                max={today()}
                hint="Any date up to today."
                value={profileDraft.joinedOn ?? ""}
                onChange={(e) => setProfileDraft({ ...profileDraft, joinedOn: e.target.value })}
                disabled={!canManage}
                fieldName="joinedOn"
                error={editFieldErrors.joinedOn}
                clearFieldError={clearEditFieldError}
              />
              <DateField
                id="staff-edit-left"
                label="Left on"
                required={profileDraft.employmentStatus === "LEFT"}
                min={profileDraft.joinedOn || undefined}
                value={profileDraft.leftOn ?? ""}
                onChange={(e) => setProfileDraft({ ...profileDraft, leftOn: e.target.value })}
                disabled={!canManage}
                fieldName="leftOn"
                error={editFieldErrors.leftOn}
                clearFieldError={clearEditFieldError}
              />
            </div>
            <footer className="app-modal__footer">
              <Button type="button" variant="secondary" onClick={() => setDialog("")}>
                Cancel
              </Button>
              <Button type="submit" busy={savingProfile}>
                Save profile
              </Button>
            </footer>
          </form>
        )}
      </Modal>
      <Modal
        isOpen={dialog === "status"}
        onClose={() => setDialog("")}
        title="Change staff status"
        description={selected?.fullName ?? ""}
      >
        {profileDraft && (
          <form onSubmit={saveStatus} className="app-form">
            {dialogError && <Notice tone="danger">{dialogError}</Notice>}
            <SelectField
              id="staff-new-status"
              label="New status"
              value={profileDraft.employmentStatus ?? "ACTIVE"}
              onChange={(e) =>
                setProfileDraft({ ...profileDraft, employmentStatus: e.target.value })
              }
              options={[
                { value: "ACTIVE", label: "Active" },
                { value: "INACTIVE", label: "Inactive" },
                { value: "LEFT", label: "Left service" },
              ]}
            />
            {profileDraft.employmentStatus === "LEFT" && (
              <DateField
                id="staff-new-left-on"
                label="Left on"
                required
                max={today()}
                value={profileDraft.leftOn ?? ""}
                onChange={(e) => {
                  setProfileDraft({ ...profileDraft, leftOn: e.target.value });
                  clearEditFieldError("leftOn");
                }}
                error={editFieldErrors.leftOn}
              />
            )}
            <footer className="app-modal__footer">
              <Button type="button" variant="secondary" onClick={() => setDialog("")}>
                Cancel
              </Button>
              <Button type="submit" busy={savingProfile}>
                Save status
              </Button>
            </footer>
          </form>
        )}
      </Modal>
      <Modal
        isOpen={dialog === "assignment"}
        onClose={() => setDialog("")}
        title="Add assignment"
        description={selected?.fullName ?? ""}
        size="lg"
      >
        {dialogError && <Notice tone="danger">{dialogError}</Notice>}
        <form onSubmit={addAssignment} className="app-form" noValidate>
          <div className="app-form-grid">
            <SelectField
              id="staff-inst-id"
              label="Institution (optional)"
              value={assignmentDraft.institutionId}
              onChange={(e) =>
                setAssignmentDraft({
                  ...assignmentDraft,
                  institutionId: e.target.value,
                  departmentId: "",
                })
              }
            >
              <option value="">All institutions</option>
              {institutions.map((inst) => (
                <option key={inst.institutionId} value={inst.institutionId}>
                  {inst.institutionName}
                </option>
              ))}
            </SelectField>
            <SelectField
              id="staff-dept-id"
              label="Department (optional)"
              value={assignmentDraft.departmentId}
              onChange={(e) =>
                setAssignmentDraft({ ...assignmentDraft, departmentId: e.target.value })
              }
              disabled={!assignmentDraft.institutionId}
            >
              <option value="">No department</option>
              {departments.map((dept) => (
                <option key={dept.departmentId} value={dept.departmentId}>
                  {dept.departmentName} ({dept.departmentCode})
                </option>
              ))}
            </SelectField>
            <TextField
              id="staff-designation"
              label="Designation"
              required
              maxLength={100}
              value={assignmentDraft.designation}
              onChange={(e) =>
                setAssignmentDraft({ ...assignmentDraft, designation: e.target.value })
              }
              fieldName="designation"
              error={assignErrors.designation}
              clearFieldError={clearAssignError}
            />
            <DateField
              id="staff-assignment-start"
              label="Effective from"
              required
              value={assignmentDraft.effectiveFrom}
              onChange={(e) =>
                setAssignmentDraft({ ...assignmentDraft, effectiveFrom: e.target.value })
              }
              fieldName="effectiveFrom"
              error={assignErrors.effectiveFrom}
              clearFieldError={clearAssignError}
            />
          </div>
          <footer className="app-modal__footer">
            <Button type="button" variant="secondary" onClick={() => setDialog("")} disabled={savingAssignment}>
              Cancel
            </Button>
            <Button type="submit" busy={savingAssignment}>
              Add assignment
            </Button>
          </footer>
        </form>
      </Modal>
      <Modal
        isOpen={dialog === "document"}
        onClose={() => setDialog("")}
        title="Add document"
        description={selected?.fullName ?? ""}
        size="lg"
      >
        {dialogError && <Notice tone="danger">{dialogError}</Notice>}
        <form onSubmit={uploadDocument} className="app-form">
          <div className="app-form-grid">
            <SelectField
              id="staff-doc-type"
              label="Document type"
              value={documentType}
              onChange={(e) => setDocumentType(e.target.value)}
              options={[
                { value: "DEGREE", label: "Degree certificate" },
                { value: "ID_PROOF", label: "Identity proof" },
                { value: "OTHER", label: "Other" },
              ]}
            />
            <FileDrop
              label="Choose file"
              onFile={setDocumentFile}
              accept=".pdf,.png,.jpg,.jpeg"
              maxBytes={10_485_760}
            />
            {documentType === "DEGREE" && (
              <>
                <TextField
                  id="staff-qualification-title"
                  label="Qualification (optional)"
                  maxLength={150}
                  value={qualificationDraft.title}
                  onChange={(e) =>
                    setQualificationDraft({ ...qualificationDraft, title: e.target.value })
                  }
                />
                <TextField
                  id="staff-qualification-awarder"
                  label="Awarding institution (optional)"
                  maxLength={150}
                  value={qualificationDraft.awardingInstitution}
                  onChange={(e) =>
                    setQualificationDraft({
                      ...qualificationDraft,
                      awardingInstitution: e.target.value,
                    })
                  }
                />
                <SelectField
                  id="staff-qualification-level"
                  label="Qualification level"
                  value={qualificationDraft.level}
                  onChange={(e) =>
                    setQualificationDraft({ ...qualificationDraft, level: e.target.value })
                  }
                  options={[
                    { value: "CERTIFICATE", label: "Certificate" },
                    { value: "DIPLOMA", label: "Diploma" },
                    { value: "UNDERGRADUATE", label: "Undergraduate" },
                    { value: "POSTGRADUATE", label: "Postgraduate" },
                    { value: "DOCTORATE", label: "Doctorate" },
                    { value: "OTHER", label: "Other" },
                  ]}
                />
                <DateField
                  id="staff-qualification-awarded"
                  label="Awarded on"
                  value={qualificationDraft.awardedOn}
                  onChange={(e) =>
                    setQualificationDraft({ ...qualificationDraft, awardedOn: e.target.value })
                  }
                />
              </>
            )}
          </div>
          <footer className="app-modal__footer">
            <Button type="button" variant="secondary" onClick={() => setDialog("")} disabled={uploading}>
              Cancel
            </Button>
            <Button type="submit" busy={uploading} disabled={!documentFile}>
              Upload and attach
            </Button>
          </footer>
        </form>
      </Modal>
      <Modal
        isOpen={dialog === "service"}
        onClose={() => setDialog("")}
        title="Add service record"
        description={selected?.fullName ?? ""}
        size="lg"
      >
        {dialogError && <Notice tone="danger">{dialogError}</Notice>}
        <form onSubmit={addServiceRecord} className="app-form">
          <div className="app-form-grid">
            <SelectField
              id="staff-service-event"
              label="Event type"
              value={serviceDraft.eventType}
              onChange={(e) =>
                setServiceDraft({
                  ...serviceDraft,
                  eventType: e.target.value as typeof serviceDraft.eventType,
                })
              }
              options={EVENT_OPTIONS}
            />
            <DateField
              id="staff-service-date"
              label="Effective date"
              required
              value={serviceDraft.effectiveOn}
              onChange={(e) => setServiceDraft({ ...serviceDraft, effectiveOn: e.target.value })}
            />
          </div>
          <TextAreaField
            id="staff-service-details"
            label="Details"
            required
            maxLength={2000}
            rows={3}
            value={serviceDraft.details}
            onChange={(e) => setServiceDraft({ ...serviceDraft, details: e.target.value })}
          />
          <footer className="app-modal__footer">
            <Button type="button" variant="secondary" onClick={() => setDialog("")} disabled={savingService}>
              Cancel
            </Button>
            <Button type="submit" busy={savingService}>
              Add service record
            </Button>
          </footer>
        </form>
      </Modal>

      <Modal
        isOpen={createOpen}
        onClose={closeCreate}
        title="Add staff member"
        kicker="STAFF RECORDS"
        description="Creates the person’s sign-in account and staff record."
        size="lg"
      >
        <form onSubmit={createStaff} className="app-form" noValidate>
          {createError && <Notice tone="danger" inline>{createError}</Notice>}
          <ErrorSummary
            items={!createAttempted ? [] : Object.keys(CREATE_FIELD_LABELS)
              .filter((field) => createFieldErrors[field])
              .map((field) => ({
                fieldId: CREATE_FIELD_IDS[field],
                label: CREATE_FIELD_LABELS[field],
                message: createFieldErrors[field],
              }))}
          />
          <div className="app-form-grid">
            <TextField
              id="new-staff-full-name"
              label="Full name"
              required
              maxLength={150}
              value={draft.fullName}
              onChange={(e) => setDraft({ ...draft, fullName: e.target.value })}
              fieldName="fullName"
              error={createFieldErrors.fullName}
              setFieldError={setCreateFieldError}
              clearFieldError={clearCreateFieldError}
            />
            <TextField
              id="new-staff-code"
              label="Staff ID (optional)"
              value={draft.staffCode ?? ""}
              onChange={(e) => setDraft({ ...draft, staffCode: e.target.value })}
              hint={
                staffCodePreview
                  ? `Leave empty and one is made when you save, like ${staffCodePreview}.`
                  : "Leave empty and the system makes one for you when you save."
              }
              fieldName="staffCode"
              error={createFieldErrors.staffCode}
              clearFieldError={clearCreateFieldError}
            />
            <TextField
              id="new-staff-official-email"
              label="Official email (login)"
              type="email"
              required
              maxLength={254}
              value={draft.officialEmail ?? ""}
              onChange={(e) => setDraft({ ...draft, officialEmail: e.target.value })}
              fieldName="officialEmail"
              error={createFieldErrors.officialEmail}
              setFieldError={setCreateFieldError}
              clearFieldError={clearCreateFieldError}
            />
            <RoleSelect
              id="new-staff-role"
              label="Role (optional)"
              tenantId={tenantId ?? ""}
              value={draft.initialRoleCode ?? ""}
              onChange={(roleCode) => {
                setDraft({ ...draft, initialRoleCode: roleCode });
                clearCreateFieldError("initialRoleCode");
              }}
              hint="What this person can do. You can change it later."
              error={createFieldErrors.initialRoleCode}
            />
            <PhoneField
              id="new-staff-mobile"
              label="Mobile number (optional)"
              value={draft.personalMobile ?? ""}
              onChange={(e) => {
                setDraft({ ...draft, personalMobile: e.target.value });
                clearCreateFieldError("personalMobile");
              }}
              fieldName="personalMobile"
              error={createFieldErrors.personalMobile}
              setFieldError={setCreateFieldError}
              clearFieldError={clearCreateFieldError}
            />
            <DateField
              id="new-staff-joined-on"
              label="Joined on (optional)"
              min={JOINING_DATE_MIN}
              max={today()}
              hint="Any date up to today."
              value={draft.joinedOn ?? ""}
              onChange={(e) => setDraft({ ...draft, joinedOn: e.target.value })}
              fieldName="joinedOn"
              error={createFieldErrors.joinedOn}
              clearFieldError={clearCreateFieldError}
            />
            <SelectField
              id="new-staff-category"
              label="Staff category (optional)"
              error={createFieldErrors.staffCategory}
              value={draft.staffCategory ?? ""}
              onChange={(e) => {
                setDraft({
                  ...draft,
                  staffCategory: e.target.value as StaffProfilePayload["staffCategory"],
                });
                clearCreateFieldError("staffCategory");
              }}
              options={[
                { value: "", label: "Not set yet" },
                { value: "TEACHING", label: "Teaching" },
                { value: "NON_TEACHING", label: "Non-teaching" },
                { value: "CONTRACT", label: "Contract" },
              ]}
              hint="You can set it later, but this person cannot apply for leave until it is set."
            />
          </div>
          <details
            className="app-more-fields"
            open={
              Boolean(
                createFieldErrors.personalEmail ||
                createFieldErrors.dateOfBirth ||
                createFieldErrors.nationalIdLast4 ||
                createFieldErrors.employmentType ||
                createFieldErrors.qualification ||
                createFieldErrors.experienceYears ||
                createFieldErrors.emergencyName ||
                createFieldErrors.emergencyRelationship ||
                createFieldErrors.emergencyMobile,
              ) || undefined
            }
          >
            <summary>More details (optional)</summary>
            <div className="app-form-grid">
              <SelectField
                id="new-staff-employment-type"
                label="Employment type"
                value={draft.employmentType ?? ""}
                error={createFieldErrors.employmentType}
                onChange={(e) => {
                  setDraft({
                    ...draft,
                    employmentType: e.target.value as StaffProfilePayload["employmentType"],
                  });
                  clearCreateFieldError("employmentType");
                }}
                options={EMPLOYMENT_TYPE_OPTIONS}
              />
              <TextField
                id="new-staff-qualification"
                label="Highest qualification"
                maxLength={200}
                value={draft.qualification ?? ""}
                onChange={(e) => setDraft({ ...draft, qualification: e.target.value })}
                placeholder="For example MSc Mathematics"
                fieldName="qualification"
                error={createFieldErrors.qualification}
                clearFieldError={clearCreateFieldError}
              />
              <TextField
                id="new-staff-experience"
                label="Experience (years)"
                type="number"
                min="0"
                max="60"
                step="0.5"
                value={draft.experienceYears ?? ""}
                onChange={(e) => setDraft({ ...draft, experienceYears: e.target.value })}
                fieldName="experienceYears"
                error={createFieldErrors.experienceYears}
                clearFieldError={clearCreateFieldError}
              />
              <TextField
                id="new-staff-personal-email"
                label="Personal email (optional)"
                hint="Can be used as a second login once it is verified."
                type="email"
                maxLength={254}
                value={draft.personalEmail ?? ""}
                onChange={(e) => setDraft({ ...draft, personalEmail: e.target.value })}
                fieldName="personalEmail"
                error={createFieldErrors.personalEmail}
                setFieldError={setCreateFieldError}
                clearFieldError={clearCreateFieldError}
              />
              <DateField
                id="new-staff-dob"
                label="Date of birth"
                max={today()}
                value={draft.dateOfBirth ?? ""}
                onChange={(e) => setDraft({ ...draft, dateOfBirth: e.target.value })}
                fieldName="dateOfBirth"
                error={createFieldErrors.dateOfBirth}
                clearFieldError={clearCreateFieldError}
              />
              <TextField
                id="new-staff-national-id"
                label="National ID (last four only)"
                maxLength={4}
                value={draft.nationalIdLast4 ?? ""}
                onChange={(e) =>
                  setDraft({ ...draft, nationalIdLast4: e.target.value.replace(/\D/g, "") })
                }
                fieldName="nationalIdLast4"
                error={createFieldErrors.nationalIdLast4}
                clearFieldError={clearCreateFieldError}
              />
              <TextField
                id="new-staff-emergency-name"
                label="Emergency contact name"
                maxLength={150}
                value={emergency.name}
                onChange={(e) => {
                  setEmergency({ ...emergency, name: e.target.value });
                  clearCreateFieldError("emergencyName");
                }}
                error={createFieldErrors.emergencyName}
                hint="A name and a mobile number go together. Leave all three empty if there is none yet."
              />
              <TextField
                id="new-staff-emergency-relationship"
                label="Emergency contact relationship"
                maxLength={60}
                placeholder="For example, Spouse"
                hint="Letters only."
                value={emergency.relationship}
                onChange={(e) => {
                  setEmergency({ ...emergency, relationship: e.target.value });
                  clearCreateFieldError("emergencyRelationship");
                }}
                error={createFieldErrors.emergencyRelationship}
              />
              <PhoneField
                id="new-staff-emergency-mobile"
                label="Emergency contact mobile"
                value={emergency.mobile}
                onChange={(e) => {
                  setEmergency({ ...emergency, mobile: e.target.value });
                  clearCreateFieldError("emergencyMobile");
                }}
                error={createFieldErrors.emergencyMobile}
              />
            </div>
          </details>
          <footer className="app-modal__footer">
            <Button
              type="button"
              variant="secondary"
              onClick={closeCreate}
              disabled={creating}
            >
              Cancel
            </Button>
            <Button type="submit" busy={creating}>
              Create staff account and profile
            </Button>
          </footer>
        </form>
      </Modal>
    </div>
  );
}
