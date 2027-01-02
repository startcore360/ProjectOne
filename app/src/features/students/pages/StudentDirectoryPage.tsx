import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { Link, Navigate, useNavigate, useParams } from "react-router-dom";
import { useConfirm, useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import {
  ActionMenu,
  Button,
  DataTable,
  DateField,
  EmptyState,
  ErrorState,
  Modal,
  Notice,
  PageHeader,
  Panel,
  SearchBox,
  SelectField,
  SkeletonPage,
  StatusBadge,
  Tabs,
  TextAreaField,
  TextField,
} from "../../../design-system/components";
import {
  institutionService,
  type DepartmentItem,
  type ProgramItem,
  type SchoolClassItem,
  type SectionItem,
} from "../../institution-admin/api/institutionService";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { sectionDisplayLabel } from "../../institution-admin/lib/sectionLabel";
import {
  studentApi,
  type StudentNote,
  type StudentRow,
  type GuardianLink,
  type LegalHold,
  type SignInEligibility,
} from "../api/studentApi";
import { TENANT_ROUTE_ACTIONS } from "../../../routes/tenantRouteActions";
import { CreatedCredentialsModal } from "../../user-management/components/users/CreatedCredentialsModal";
import { GuardianManagerModal } from "../components/GuardianManagerModal";
import { StudentImportModal } from "../components/StudentImportModal";
import { AddStudentModal } from "../components/AddStudentModal";
import { StudentAttendanceTab, StudentResultsTab } from "../components/StudentAcademicTabs";
import { PersonRolesCard } from "../../../components/common/PersonRolesCard";
import { SignInAccountCard } from "../../../components/common/SignInAccountCard";
import { PersonPhoto } from "../../../components/common/PersonPhoto";
import { EmergencyContactPanel } from "../../../components/common/EmergencyContactPanel";
import { StudentFeesTab } from "../components/StudentFeesTab";
import { StudentOverviewTab } from "../components/StudentOverviewTab";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";

const STATUSES = ["ACTIVE", "SUSPENDED", "WITHDRAWN", "ALUMNI"];

/** FATHER -> Father, PENDING_ACTIVATION -> Pending activation. */
const readable = (code: unknown) =>
  String(code ?? "")
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/^./, (c) => c.toUpperCase());
const pad = (n: number) => String(n).padStart(2, "0");
/** yyyy-mm-dd in the viewer's own time zone, so a stored midnight does not show as the day before. */
function toDateInput(value: unknown) {
  const text = String(value ?? "");
  if (!text.includes("T")) return text;
  const date = new Date(text);
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}
const showDate = (value: unknown) =>
  value
    ? new Date(`${toDateInput(value)}T00:00:00`).toLocaleDateString("en-GB", {
        day: "numeric",
        month: "short",
        year: "numeric",
      })
    : "—";
const failure = (error: unknown) => getApiErrorMessage(error);

/** Columns a person can read; internal ids are never exported. */
const EXPORT_COLUMNS: [keyof StudentRow, string][] = [
  ["studentCode", "Student code"],
  ["admissionId", "Admission number"],
  ["fullName", "Name"],
  ["rollNumber", "Roll number"],
  ["status", "Status"],
];
const escapeHtml = (value: unknown) =>
  String(value ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;");

/** FE-SEC-008: stop spreadsheet apps from running a cell that starts like a formula. */
const csvSafe = (value: unknown) => {
  const text = String(value ?? "");
  // eslint-disable-next-line no-control-regex
  return /^[\s\u0000-\u001f]*[=+\-@]/.test(text) ? `'${text}` : text;
};

function exportCsv(rows: StudentRow[]) {
  const csv = [
    EXPORT_COLUMNS.map(([, title]) => title).join(","),
    ...rows.map((row) =>
      EXPORT_COLUMNS.map(([key]) => `"${csvSafe(row[key]).replaceAll('"', '""')}"`).join(","),
    ),
  ].join("\r\n");
  const url = URL.createObjectURL(new Blob(["﻿" + csv], { type: "text/csv;charset=utf-8" }));
  const a = document.createElement("a");
  a.href = url;
  a.download = "students.csv";
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/** Opens a clean printable list; the browser's print window saves it as a PDF. */
function exportPdf(rows: StudentRow[]) {
  const view = window.open("", "_blank");
  if (!view) return false;
  const head = EXPORT_COLUMNS.map(([, title]) => `<th>${title}</th>`).join("");
  const body = rows
    .map(
      (row) =>
        `<tr>${EXPORT_COLUMNS.map(([key]) => `<td>${escapeHtml(row[key])}</td>`).join("")}</tr>`,
    )
    .join("");
  view.document.write(
    `<!doctype html><title>Students</title><style>body{font:11pt sans-serif;margin:12mm}table{width:100%;border-collapse:collapse}th,td{border:1px solid #444;padding:5px;text-align:left}</style><h1>Students</h1><table><thead><tr>${head}</tr></thead><tbody>${body}</tbody></table>`,
  );
  view.document.close();
  view.focus();
  view.print();
  return true;
}

export function StudentDirectoryPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const navigate = useNavigate();
  const { can } = useTenantAccess();
  const [rows, setRows] = useState<StudentRow[]>([]);
  const [filters, setFilters] = useState({
    q: "",
    institutionId: "",
    departmentId: "",
    programId: "",
    batchId: "",
    sectionId: "",
    status: "",
  });
  const [cursor, setCursor] = useState<string | undefined>();
  const [next, setNext] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  // PDF-AG-1: set or change a student's roll number from the list.
  const [rollEdit, setRollEdit] = useState<StudentRow | null>(null);
  const [rollValue, setRollValue] = useState("");
  const [rollBusy, setRollBusy] = useState(false);
  const [rollError, setRollError] = useState("");
  const [showImport, setShowImport] = useState(
    () => new URLSearchParams(window.location.search).get("import") === "1",
  );
  const [showAdd, setShowAdd] = useState(
    () => new URLSearchParams(window.location.search).get("add") === "1",
  );
  const { institutions, loading: institutionsLoading, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenantId);
  // A school with one institution hides the picker, so the search must still be made for that institution:
  // people limited to one institution are refused a whole-tenant search.
  const onlyInstitutionId = institutions.length === 1 ? institutions[0].institutionId : "";
  const [departments, setDepartments] = useState<DepartmentItem[]>([]);
  const [programs, setPrograms] = useState<ProgramItem[]>([]);
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);

  const load = async (reset = true) => {
    if (!tenantId) return;
    setBusy(true);
    setError("");
    try {
      const params: Record<string, string> = {};
      for (const [key, value] of Object.entries({ ...filters, institutionId: filters.institutionId || onlyInstitutionId, cursor: reset ? "" : cursor }))
        if (value) params[key] = value;
      const { data } = await studentApi.list(tenantId, params);
      setRows((old) => (reset ? data.items : [...old, ...data.items]));
      setNext(data.nextCursor);
      setCursor(data.nextCursor);
    } catch (e) {
      setError(failure(e));
    } finally {
      setBusy(false);
    }
  };
  useEffect(() => {
    if (institutionsLoading) return;
    void load(true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tenantId, institutionsLoading, onlyInstitutionId]);

  // Filters are chosen by NAME from lists, never typed as IDs.
  useEffect(() => {
    if (!tenantId || !filters.institutionId) {
      setDepartments([]);
      setPrograms([]);
      setSections([]);
      setClasses([]);
      return;
    }
    let active = true;
    void Promise.allSettled([
      institutionService.listDepartments(tenantId, filters.institutionId),
      institutionService.listPrograms(tenantId, filters.institutionId),
      institutionService.listSections(tenantId, filters.institutionId),
      institutionService.listSchoolClasses(tenantId, filters.institutionId),
    ]).then(([departmentRows, programRows, sectionRows, classRows]) => {
      if (!active) return;
      setDepartments(departmentRows.status === "fulfilled" ? departmentRows.value : []);
      setPrograms(programRows.status === "fulfilled" ? programRows.value : []);
      setSections(sectionRows.status === "fulfilled" ? sectionRows.value : []);
      setClasses(classRows.status === "fulfilled" ? classRows.value : []);
    });
    return () => {
      active = false;
    };
  }, [tenantId, filters.institutionId]);

  const classLabelBySection = useMemo(
    () => new Map(sections.map((item) => [item.sectionId, sectionDisplayLabel(item, classes)])),
    [sections, classes],
  );
  // BUG-04: the row carries its class, so a role that may not read the class list still sees it.
  const classOf = (row: StudentRow) =>
    row.classLabel || classLabelBySection.get(row.sectionId ?? "") || "—";
  const open = (id: string) => navigate(`/admin/students/${id}`);

  const startRollEdit = (row: StudentRow) => {
    setRollEdit(row);
    setRollValue(row.rollNumber ?? "");
    setRollError("");
  };
  const saveRoll = async () => {
    if (!tenantId || !rollEdit) return;
    setRollBusy(true);
    setRollError("");
    try {
      const { data } = await studentApi.updateRollNumber(
        tenantId,
        rollEdit.studentProfileId,
        rollValue.trim(),
      );
      setRows((old) =>
        old.map((r) =>
          r.studentProfileId === rollEdit.studentProfileId
            ? { ...r, rollNumber: data.rollNumber || undefined }
            : r,
        ),
      );
      setRollEdit(null);
    } catch (e) {
      setRollError(getApiErrorMessage(e));
    } finally {
      setRollBusy(false);
    }
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Students"
        description="Find a student and open their record."
        actions={
          <>
            {can("USER_CREATE") && <Button onClick={() => setShowAdd(true)}>Add a student</Button>}
            {can("USER_BULK_UPLOAD") && (
              <Button
                variant={can("USER_CREATE") ? "secondary" : "primary"}
                onClick={() => setShowImport(true)}
              >
                Add students from a file
              </Button>
            )}
            <ActionMenu
              label="Export"
              items={[
                {
                  label: "Save as PDF",
                  disabled: !rows.length,
                  onSelect: () => {
                    if (!exportPdf(rows)) setError("Allow pop-ups for this site to save the PDF.");
                  },
                },
                {
                  label: "Download for Excel",
                  disabled: !rows.length,
                  onSelect: () => exportCsv(rows),
                },
              ]}
            />
          </>
        }
      />

      {Boolean(institutionsError) && (
        <ErrorState
          title="Institutions did not load"
          message="We could not reach the server to load your institutions. Check your connection and try again."
          action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Retry</Button>}
        />
      )}
      {error && !rows.length ? (
        <ErrorState
          title="Students did not load"
          message={error}
          action={<Button variant="secondary" size="sm" onClick={() => void load(true)} busy={busy}>Retry</Button>}
        />
      ) : error ? (
        <Notice tone="danger">{error}</Notice>
      ) : null}

      <section className="app-panel" aria-label="Find students">
        <form
          className="app-filter-bar"
          onSubmit={(event) => {
            event.preventDefault();
            setCursor(undefined);
            void load(true);
          }}
        >
          <SearchBox
            label="Search"
            placeholder="Name, student ID or mobile number"
            value={filters.q}
            onChange={(q) => setFilters((v) => ({ ...v, q }))}
          />
          <div hidden={institutions.length <= 1}>
            <InstitutionPicker
              id="student-institution"
              label="Institution"
              required={false}
              emptyLabel="All institutions"
              institutions={institutions}
              value={filters.institutionId}
              onChange={(id) =>
                setFilters((v) =>
                  v.institutionId === id
                    ? v
                    : { ...v, institutionId: id, departmentId: "", programId: "", sectionId: "" },
                )
              }
            />
          </div>
          {departments.length > 0 && (
            <SelectField
              id="student-department"
              label="Department"
              value={filters.departmentId}
              onChange={(e) =>
                setFilters((v) => ({ ...v, departmentId: e.target.value, programId: "" }))
              }
            >
              <option value="">All departments</option>
              {departments.map((item) => (
                <option key={item.departmentId} value={item.departmentId}>
                  {item.departmentName}
                </option>
              ))}
            </SelectField>
          )}
          {programs.length > 0 && (
            <SelectField
              id="student-program"
              label="Programme"
              value={filters.programId}
              onChange={(e) => setFilters((v) => ({ ...v, programId: e.target.value }))}
            >
              <option value="">All programmes</option>
              {programs
                .filter(
                  (item) => !filters.departmentId || item.departmentId === filters.departmentId,
                )
                .map((item) => (
                  <option key={item.programId} value={item.programId}>
                    {item.programName}
                  </option>
                ))}
            </SelectField>
          )}
          {sections.length > 0 && (
            <SelectField
              id="student-section"
              label="Class / section"
              value={filters.sectionId}
              onChange={(e) => setFilters((v) => ({ ...v, sectionId: e.target.value }))}
            >
              <option value="">All classes</option>
              {/* CI-005 / TC-13: archived classes are not offered (unless already chosen). */}
              {sections.filter((item) => !item.status || item.status === "ACTIVE" || item.sectionId === filters.sectionId).map((item) => (
                <option key={item.sectionId} value={item.sectionId}>
                  {sectionDisplayLabel(item, classes)}
                </option>
              ))}
            </SelectField>
          )}
          <SelectField
            id="student-status"
            label="Status"
            value={filters.status}
            onChange={(e) => setFilters((v) => ({ ...v, status: e.target.value }))}
          >
            <option value="">All</option>
            {STATUSES.map((s) => (
              <option key={s} value={s}>
                {readable(s)}
              </option>
            ))}
          </SelectField>
          <Button type="submit" busy={busy}>
            Search
          </Button>
        </form>
      </section>

      <Panel
        title="Student list"
        description={`${rows.length} ${rows.length === 1 ? "student" : "students"}. Select a row to open the record.`}
      >
        <DataTable
          headers={["Name", "Student ID", "Class", "Roll number", "Status"]}
          loading={busy && !rows.length}
          empty={!rows.length && !busy && !error}
          emptyMessage="No students match these filters."
        >
          {rows.map((row) => (
            <tr
              key={row.studentProfileId}
              onClick={(e) => {
                if (!(e.target as HTMLElement).closest("a,button")) open(row.studentProfileId);
              }}
            >
              <td>
                <Link
                  to={`/admin/students/${row.studentProfileId}`}
                  aria-label={`Open ${row.fullName}`}
                >
                  <strong>{row.fullName}</strong>
                </Link>
              </td>
              <td>{row.studentCode}</td>
              <td>{classOf(row)}</td>
              <td>
                <span className="app-inline-actions">
                  {row.rollNumber ?? "—"}
                  {can("USER_CREATE") && (
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() => startRollEdit(row)}
                      aria-label={`Edit roll number for ${row.fullName}`}
                    >
                      Edit
                    </Button>
                  )}
                </span>
              </td>
              <td>
                <StatusBadge status={row.status} />
              </td>
            </tr>
          ))}
        </DataTable>
        {next && (
          <div className="app-toolbar">
            <Button variant="secondary" onClick={() => void load(false)} busy={busy}>
              Load more students
            </Button>
          </div>
        )}
      </Panel>

      {tenantId && (
        <AddStudentModal
          tenantId={tenantId}
          isOpen={showAdd}
          onClose={() => setShowAdd(false)}
          onCreated={() => {
            void load(true);
          }}
        />
      )}
      <Modal
        isOpen={rollEdit !== null}
        onClose={() => setRollEdit(null)}
        title="Set roll number"
        description={rollEdit ? `Roll number for ${rollEdit.fullName} in their current class.` : undefined}
        footer={
          <div className="app-inline-actions">
            <Button variant="secondary" onClick={() => setRollEdit(null)} disabled={rollBusy}>
              Cancel
            </Button>
            <Button onClick={() => void saveRoll()} busy={rollBusy} disabled={rollBusy}>
              Save roll number
            </Button>
          </div>
        }
      >
        {rollError && (
          <Notice tone="danger" inline>
            {rollError}
          </Notice>
        )}
        <TextField
          id="roll-number-edit"
          label="Roll number"
          value={rollValue}
          maxLength={20}
          onChange={(e) => setRollValue(e.target.value)}
          hint="Up to 20 characters, unique within the class. Leave empty to remove it."
        />
      </Modal>
      {tenantId && (
        <StudentImportModal
          tenantId={tenantId}
          isOpen={showImport}
          onClose={() => setShowImport(false)}
          onImportComplete={() => {
            void load(true);
          }}
        />
      )}
    </div>
  );
}

// Only fields a person understands are shown; internal ids and system columns stay hidden.
const PROFILE_SECTIONS: { title: string; fields: [string, string][] }[] = [
  {
    title: "Student",
    fields: [
      ["full_name", "Full name"],
      ["preferred_name", "Preferred name"],
      ["date_of_birth", "Date of birth"],
      ["gender", "Gender"],
    ],
  },
  {
    title: "Admission",
    fields: [
      ["student_code", "Student code"],
      ["admission_id", "Admission number"],
      ["admission_date", "Admission date"],
      ["status_reason", "Reason for status"],
    ],
  },
  {
    title: "Contact",
    fields: [
      ["email", "Email"],
      ["mobile", "Mobile number"],
      ["address_line1", "Address line 1"],
      ["address_line2", "Address line 2"],
      ["city", "City"],
      ["state_region", "State"],
      ["postal_code", "PIN code"],
      ["country_code", "Country"],
    ],
  },
];
const DATE_FIELDS = ["date_of_birth", "admission_date"];
const EDITABLE_FIELDS: [string, string][] = PROFILE_SECTIONS.flatMap(
  (section) => section.fields,
).filter(([key]) => !["student_code", "status_reason"].includes(key));
// Kept in the save body even though they are not shown, so saving never clears them.
const HIDDEN_FIELDS = ["department_id", "program_id", "batch_id"];
const GENDER_CHOICES = ["Female", "Male", "Non binary", "Undisclosed"];

/** Text boxes the server can save as empty. It ignores or refuses an empty value for every other box. */
const CLEARABLE_FIELDS = [
  "preferred_name", "email", "mobile", "address_line1", "address_line2", "city", "state_region", "postal_code",
];

/** Boxes that had a value, are now empty, and cannot be saved as empty. */
function cannotClear(draft: Record<string, string>, saved: Record<string, unknown>) {
  return EDITABLE_FIELDS.filter(
    ([key]) => !CLEARABLE_FIELDS.includes(key) && saved[key] && !(draft[key] ?? "").trim(),
  ).map(([, label]) => label);
}

/**
 * snake_case form keys to the camelCase names the API reads. An empty box is left out (unchanged), unless the
 * person cleared a saved value that the server can store as empty.
 */
function toProfileBody(draft: Record<string, string>, saved: Record<string, unknown>): Record<string, string> {
  const body: Record<string, string> = {};
  for (const [key, value] of Object.entries(draft)) {
    if (!value.trim() && !(CLEARABLE_FIELDS.includes(key) && saved[key])) continue;
    body[key.replace(/_([a-z0-9])/g, (_, c: string) => c.toUpperCase())] = value.trim();
  }
  return body;
}

export function StudentDetailPage() {
  const { studentId } = useParams();
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const navigate = useNavigate();
  // The server enforces these; the screen only hides what the role may not use.
  const { can, canAny } = useTenantAccess();
  const canViewNotes = canAny(["NOTE_VIEW_DISCIPLINE", "NOTE_VIEW_HEALTH", "NOTE_CORRECT"]);
  const canAddNote = can("NOTE_ADD");
  const canLinkGuardian = can("GUARDIAN_LINK");
  const canViewAttendance = can("ATTENDANCE_VIEW");
  const canViewResults = can("RESULT_VIEW");
  const canViewFees = can("LEDGER_VIEW");
  // Overview is first for anyone who can see attendance or results; everyone else starts on Profile.
  const canViewOverview = canViewAttendance || canViewResults;
  const [chosenTab, setTab] = useState("");
  const tab = chosenTab || (canViewOverview ? "overview" : "profile");
  const [profile, setProfile] = useState<Record<string, unknown> | null>(null);
  const { confirm: confirmStatus, dialog: statusConfirmDialog } = useConfirm();
  const [draft, setDraft] = useState<Record<string, string>>({});
  const [dialog, setDialog] = useState<"" | "edit" | "status" | "guardian">("");
  const [saving, setSaving] = useState(false);
  const [guardians, setGuardians] = useState<GuardianLink[]>([]);
  const [guardiansError, setGuardiansError] = useState("");
  const [guardiansRefused, setGuardiansRefused] = useState(false);
  const [openGuardianId, setOpenGuardianId] = useState("");
  const [openNoteId, setOpenNoteId] = useState("");
  const [status, setStatus] = useState("ACTIVE");
  const [statusReason, setStatusReason] = useState("");
  const [formError, setFormError] = useState("");
  const [notes, setNotes] = useState<StudentNote[]>([]);
  const [holds, setHolds] = useState<LegalHold[]>([]);
  const [error, setError] = useState("");

  const applyProfile = useCallback((data: Record<string, unknown>) => {
    setProfile(data);
    setDraft(
      Object.fromEntries(
        [...EDITABLE_FIELDS.map(([key]) => key), ...HIDDEN_FIELDS].map((key) => [
          key,
          data[key] == null
            ? ""
            : DATE_FIELDS.includes(key)
              ? toDateInput(data[key])
              : String(data[key]),
        ]),
      ),
    );
    setStatus(String(data.status ?? "ACTIVE"));
  }, []);
  const reloadProfile = useCallback(async () => {
    if (!tenantId || !studentId) return;
    applyProfile((await studentApi.get(tenantId, studentId)).data);
  }, [tenantId, studentId, applyProfile]);
  const loadGuardians = useCallback(async () => {
    if (!tenantId || !studentId) return;
    const [links, preferences] = await Promise.all([
      studentApi.guardians(tenantId, studentId),
      studentApi.guardianPreferencesList(tenantId, studentId),
    ]);
    setGuardians(
      links.data.map((link) => ({
        ...link,
        ...preferences.data.find((x) => x.studentGuardianLinkId === link.studentGuardianLinkId),
      })),
    );
    setGuardiansError("");
  }, [tenantId, studentId]);

  useEffect(() => {
    if (!tenantId || !studentId) return;
    studentApi
      .get(tenantId, studentId)
      .then((p) => applyProfile(p.data))
      .catch((e) => setError(failure(e)));
    // A refusal or a failed load must never look like "no guardian": someone would add the parent twice (CT-04).
    loadGuardians().catch((e) => {
      setGuardians([]);
      setGuardiansError(failure(e));
      setGuardiansRefused((e as { response?: { status?: number } })?.response?.status === 403);
    });
    studentApi
      .holds(tenantId, studentId)
      .then((h) => setHolds(h.data))
      .catch(() => setHolds([]));
  }, [tenantId, studentId, applyProfile, loadGuardians]);
  useEffect(() => {
    if (!tenantId || !studentId || !canViewNotes) {
      setNotes([]);
      return;
    }
    studentApi
      .notes(tenantId, studentId)
      .then((n) => setNotes(n.data))
      .catch(() => setNotes([]));
  }, [tenantId, studentId, canViewNotes]);

  const back = (
    <Button variant="secondary" onClick={() => navigate("/admin/students")}>
      Back to students
    </Button>
  );
  if (!profile) {
    return (
      <div className="app-page">
        <PageHeader
          title="Student record"
          description="Please wait while the record loads."
          actions={back}
        />
        {error ? <Notice tone="danger">{error}</Notice> : <SkeletonPage />}
      </div>
    );
  }

  const name = String(profile.full_name ?? profile.fullName ?? "Student");
  const openDialog = (value: "edit" | "status" | "guardian") => {
    setFormError("");
    setDialog(value);
  };
  const run = async (event: FormEvent, task: () => Promise<unknown>) => {
    event.preventDefault();
    if (!tenantId || !studentId) return;
    setSaving(true);
    setFormError("");
    try {
      await task();
      applyProfile((await studentApi.get(tenantId, studentId)).data);
      setDialog("");
      setStatusReason("");
    } catch (e) {
      setFormError(failure(e));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="app-page">
      {statusConfirmDialog}
      <PageHeader
        title={name}
        description={`Student code ${String(profile.student_code ?? "—")} · ${readable(profile.status)}`}
        actions={
          <>
            {/* UX-23: only show actions the role can actually use. The server enforces these too
                (STUDENT_RECORD_EDIT / STUDENT_STATUS_CHANGE); a class teacher, for example, has
                neither, so used to see buttons that always failed. */}
            {can("STUDENT_RECORD_EDIT") && <Button onClick={() => openDialog("edit")}>Edit profile</Button>}
            {can("PAYMENT_OFFLINE_RECORD") && (
              <Link className="eds-button eds-button--secondary" to={`/finance/collect?student=${encodeURIComponent(String(profile.student_code ?? ""))}`}>
                Collect fee
              </Link>
            )}
            {canAny([...TENANT_ROUTE_ACTIONS.certificates]) && (
              <Link className="eds-button eds-button--tertiary" to="/documents/certificates">Certificates</Link>
            )}
            {canAny([...TENANT_ROUTE_ACTIONS.identityCards]) && (
              <Link className="eds-button eds-button--tertiary" to="/documents/id-cards">ID cards</Link>
            )}
            {can("STUDENT_STATUS_CHANGE") && (
              <Button variant="secondary" onClick={() => openDialog("status")}>
                Change status
              </Button>
            )}
            {back}
          </>
        }
      />
      {holds.some((h) => h.active) && (
        <Notice tone="info">Legal hold active. This record cannot be deleted.</Notice>
      )}
      <Tabs
        ariaLabel="Student record sections"
        activeId={tab}
        onChange={setTab}
        items={[
          ...(canViewOverview ? [{ id: "overview", label: "Overview" }] : []),
          { id: "profile", label: "Profile" },
          ...(canViewAttendance ? [{ id: "attendance", label: "Attendance" }] : []),
          ...(canViewResults ? [{ id: "results", label: "Results" }] : []),
          ...(canViewFees ? [{ id: "fees", label: "Fees" }] : []),
          // Refused by the server for this role: do not offer the tab. Any other failure keeps it, with "Try again".
          ...(guardiansRefused && !canLinkGuardian ? [] : [{ id: "guardians", label: "Guardians", count: guardiansError ? undefined : guardians.length }]),
          ...(canViewNotes || canAddNote ? [{ id: "notes", label: "Notes" }] : []),
          { id: "holds", label: "Legal holds" },
          { id: "access", label: "Sign-in & roles" },
        ]}
      />

      {tab === "profile" && (
        <Panel title="Photo">
          <div className="app-panel__body">
            <PersonPhoto tenantId={tenantId!} person="students" profileId={studentId!} name={name} canEdit={can("STUDENT_RECORD_EDIT")} />
          </div>
        </Panel>
      )}
      {tab === "profile" &&
        PROFILE_SECTIONS.map((section) => (
          <Panel key={section.title} title={section.title}>
            <dl className="app-definition-grid app-form">
              {section.fields.map(([key, label]) => (
                <div key={key}>
                  <dt>{label}</dt>
                  <dd>
                    {DATE_FIELDS.includes(key)
                      ? showDate(profile[key])
                      : String(profile[key] || "—")}
                  </dd>
                </div>
              ))}
            </dl>
          </Panel>
        ))}

      {tab === "overview" && canViewOverview && (
        <StudentOverviewTab
          tenantId={tenantId!}
          studentId={studentId!}
          canViewAttendance={canViewAttendance}
          canViewResults={canViewResults}
        />
      )}
      {tab === "profile" && (
        <EmergencyContactPanel
          url={`/tenants/${tenantId}/students/${studentId}/emergency-contact`}
          canEdit={can("STUDENT_RECORD_EDIT")}
        />
      )}
      {tab === "attendance" && canViewAttendance && (
        <StudentAttendanceTab tenantId={tenantId!} studentId={studentId!} />
      )}
      {tab === "results" && canViewResults && (
        <StudentResultsTab tenantId={tenantId!} studentId={studentId!} />
      )}

      {tab === "fees" && canViewFees && (
        <StudentFeesTab
          tenantId={tenantId!}
          institutionId={String(profile.institution_id ?? "")}
          studentCode={String(profile.student_code ?? "")}
        />
      )}

      {tab === "guardians" && (
        <Panel
          title="Guardians"
          description="Up to three guardians. Select a row to see everything about them."
          action={
            canLinkGuardian && !guardiansError ? (
              <Button onClick={() => openDialog("guardian")} disabled={guardians.length >= 3}>
                Add guardian
              </Button>
            ) : undefined
          }
        >
          {guardiansError ? (
            <ErrorState
              title="Guardians could not be shown"
              message={guardiansError}
              action={
                <Button
                  variant="secondary"
                  onClick={() => void loadGuardians().catch((e) => setGuardiansError(failure(e)))}
                >
                  Try again
                </Button>
              }
            />
          ) : guardians.length === 0 ? (
            <EmptyState
              title="No guardian yet"
              description={
                canLinkGuardian
                  ? "Add a parent or guardian so the school can contact the family."
                  : "The School or College Admin can add a parent or guardian."
              }
            />
          ) : (
            <DataTable headers={["Guardian", "Relationship", "Mobile", "Primary", "Status"]}>
              {guardians.map((g) => (
                <tr
                  key={g.studentGuardianLinkId}
                  onClick={(e) => {
                    if (!(e.target as HTMLElement).closest("button"))
                      setOpenGuardianId(g.studentGuardianLinkId);
                  }}
                >
                  <td>
                    <Button
                      variant="tertiary"
                      size="sm"
                      onClick={() => setOpenGuardianId(g.studentGuardianLinkId)}
                    >
                      {g.guardianName}
                    </Button>
                  </td>
                  <td>{readable(g.relationship)}</td>
                  <td>{g.guardianMobile}</td>
                  <td>{g.isPrimary ? "Yes" : "No"}</td>
                  <td>{readable(g.status)}</td>
                </tr>
              ))}
            </DataTable>
          )}
          {guardians
            .filter((g) => g.studentGuardianLinkId === openGuardianId)
            .map((g) => (
              <Modal
                key={g.studentGuardianLinkId}
                isOpen
                onClose={() => setOpenGuardianId("")}
                title={g.guardianName}
                description={`${readable(g.relationship)} of ${name}`}
              >
                {(
                  [
                    [
                      "Contact",
                      [
                        ["Mobile number", g.guardianMobile],
                        ["Email", g.guardianEmail],
                      ],
                    ],
                    [
                      "Role in the family",
                      [
                        ["Relationship", readable(g.relationship)],
                        ["Primary guardian", g.isPrimary ? "Yes" : "No"],
                        ["Emergency contact", g.emergencyContact ? "Yes" : "No"],
                        ["Allowed to be contacted", g.contactAuthorized === false ? "No" : "Yes"],
                      ],
                    ],
                    ["Account", [["Sign-in status", readable(g.status)]]],
                  ] as [string, [string, string | undefined][]][]
                ).map(([heading, fields]) => (
                  <section key={heading} className="app-more-fields">
                    <h3 className="app-form-section__title">{heading}</h3>
                    <dl className="app-definition-grid">
                      {fields.map(([label, value]) => (
                        <div key={label}>
                          <dt>{label}</dt>
                          <dd>{value || "Not given"}</dd>
                        </div>
                      ))}
                    </dl>
                  </section>
                ))}
                <footer className="app-modal__footer">
                  <a className="eds-button eds-button--secondary" href={`tel:${g.guardianMobile}`}>
                    Call
                  </a>
                  {g.guardianEmail && (
                    <a
                      className="eds-button eds-button--secondary"
                      href={`mailto:${g.guardianEmail}`}
                    >
                      Email
                    </a>
                  )}
                  <Button onClick={() => setOpenGuardianId("")}>Close</Button>
                </footer>
              </Modal>
            ))}
        </Panel>
      )}

      {tab === "notes" && (canViewNotes || canAddNote) && (
        <>
          {canViewNotes && (
            <Panel
              title="Private notes"
              description="Notes cannot be edited or deleted. Select a row to read it."
            >
              {notes.length === 0 ? (
                <EmptyState
                  title="No notes yet"
                  description="Notes about discipline or health appear here."
                />
              ) : (
                <DataTable headers={["Category", "Written on", "Keep until"]}>
                  {notes.map((n) => (
                    <tr
                      key={n.student_note_id}
                      onClick={(e) => {
                        if (!(e.target as HTMLElement).closest("button"))
                          setOpenNoteId((id) =>
                            id === n.student_note_id ? "" : n.student_note_id,
                          );
                      }}
                    >
                      <td>
                        <Button
                          variant="tertiary"
                          size="sm"
                          aria-expanded={openNoteId === n.student_note_id}
                          onClick={() =>
                            setOpenNoteId((id) =>
                              id === n.student_note_id ? "" : n.student_note_id,
                            )
                          }
                        >
                          {readable(n.note_type)}
                        </Button>
                      </td>
                      <td>{showDate(n.created_at)}</td>
                      <td>{n.delete_after ? showDate(n.delete_after) : "Not set"}</td>
                    </tr>
                  ))}
                </DataTable>
              )}
              {notes
                .filter((n) => n.student_note_id === openNoteId)
                .map((n) => (
                  <p key={n.student_note_id} className="app-form" style={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>
                    {n.body}
                  </p>
                ))}
            </Panel>
          )}
          {canAddNote && (
            <Panel
              title="Add a note"
              description="Write only what is needed. It cannot be changed later."
            >
              <AddNoteForm
                tenantId={tenantId!}
                studentId={studentId!}
                onSaved={() => {
                  if (canViewNotes)
                    void studentApi.notes(tenantId!, studentId!).then((r) => setNotes(r.data));
                }}
              />
            </Panel>
          )}
        </>
      )}

      {tab === "holds" && (
        <Panel
          title="Legal holds"
          description="A hold stops a record from being deleted. Placing or releasing one is not available yet."
        >
          {holds.length === 0 ? (
            <EmptyState title="No legal holds" description="Nothing is blocking this record." />
          ) : (
            <DataTable headers={["Reason", "Placed on", "Status"]}>
              {holds.map((h) => (
                <tr key={h.legalHoldId}>
                  <td>{h.reason}</td>
                  <td>{showDate(h.placedAt)}</td>
                  <td>{h.active ? "Active" : "Released"}</td>
                </tr>
              ))}
            </DataTable>
          )}
        </Panel>
      )}

      {tab === "access" && (
        <>
          <section className="app-signin-sheet" aria-labelledby="signin-student">
            <h2 id="signin-student" className="app-signin-sheet__heading">
              Student
            </h2>
            <PersonRolesCard
              userAccountId={profile?.user_account_id ? String(profile.user_account_id) : null}
            />
            {profile?.user_account_id ? (
              <SignInAccountCard
                userAccountId={String(profile.user_account_id)}
                noAccountText="This student has no sign-in account yet."
                name={name}
              />
            ) : (
              <CreateStudentSignIn
                tenantId={tenantId!}
                studentId={studentId!}
                studentName={name}
                onCreated={() => void reloadProfile()}
              />
            )}
          </section>
          {/* Sign-in tools for guardians are only for the people who manage guardians, not for those who may only look. */}
          {canLinkGuardian && guardians
            .filter((g) => g.status !== "BLOCKED" && g.hasLogin && g.guardianUserAccountId)
            .map((g) => (
              <section
                key={g.studentGuardianLinkId}
                className="app-signin-sheet"
                aria-label={`Sign-in of ${g.guardianName}`}
              >
                <h2 className="app-signin-sheet__heading">
                  {g.guardianName}{" "}
                  <span>
                    {readable(g.relationship)}
                    {g.isPrimary ? " · main guardian" : ""}
                  </span>
                </h2>
                <SignInAccountCard
                  userAccountId={g.guardianUserAccountId}
                  noAccountText="This guardian has no sign-in yet."
                  name={g.guardianName}
                  email={g.guardianEmail}
                />
              </section>
            ))}
          {canLinkGuardian && guardians.some((g) => g.status !== "BLOCKED" && !g.hasLogin) && (
            <Panel
              title="Other guardians (contacts)"
              description="Only the main guardian signs in. These people are listed as contacts and do not have a sign-in."
            >
              <DataTable
                headers={["Name", "Relationship", "Mobile number"]}
                pagination={false}
                ariaLabel="Guardians without a sign-in"
              >
                {guardians
                  .filter((g) => g.status !== "BLOCKED" && !g.hasLogin)
                  .map((g) => (
                    <tr key={g.studentGuardianLinkId}>
                      <td>
                        <strong>{g.guardianName}</strong>
                      </td>
                      <td>{readable(g.relationship)}</td>
                      <td>{g.guardianMobile}</td>
                    </tr>
                  ))}
              </DataTable>
            </Panel>
          )}
        </>
      )}

      <Modal
        isOpen={dialog === "edit"}
        onClose={() => setDialog("")}
        title="Edit profile"
        description={name}
        size="lg"
      >
        <form
          className="app-form"
          onSubmit={(e) => {
            const stuck = cannotClear(draft, profile);
            if (stuck.length) {
              e.preventDefault();
              setFormError(`${stuck.join(", ")} cannot be left empty once saved. Type the correct value.`);
              return;
            }
            void run(e, () => studentApi.update(tenantId!, studentId!, toProfileBody(draft, profile)));
          }}
        >
          {formError && <Notice tone="danger">{formError}</Notice>}
          {PROFILE_SECTIONS.map((section) => (
          <section key={section.title} aria-label={section.title}>
            <h3 className="app-form-section__title">{section.title}</h3>
            <div className="app-form-grid">
            {section.fields.filter(([key]) => EDITABLE_FIELDS.some(([editable]) => editable === key)).map(([key, label]) =>
              key === "gender" ? (
                <SelectField
                  key={key}
                  id={`student-edit-${key}`}
                  label={label}
                  value={GENDER_CHOICES.find((g) => g.toUpperCase().replace(" ", "_") === (draft[key] ?? "").toUpperCase()) ?? ""}
                  onChange={(e) => setDraft((v) => ({ ...v, [key]: e.target.value }))}
                >
                  <option value="">Not set</option>
                  {GENDER_CHOICES.map((g) => (
                    <option key={g} value={g}>{g}</option>
                  ))}
                </SelectField>
              ) : DATE_FIELDS.includes(key) ? (
                <DateField
                  key={key}
                  id={`student-edit-${key}`}
                  label={label}
                  value={draft[key] ?? ""}
                  onChange={(e) => setDraft((v) => ({ ...v, [key]: e.target.value }))}
                />
              ) : (
                <TextField
                  key={key}
                  id={`student-edit-${key}`}
                  label={label}
                  value={draft[key] ?? ""}
                  onChange={(e) => setDraft((v) => ({ ...v, [key]: e.target.value }))}
                />
              ),
            )}
            </div>
          </section>
          ))}
          <footer className="app-modal__footer">
            <Button
              type="button"
              variant="secondary"
              onClick={() => setDialog("")}
              disabled={saving}
            >
              Cancel
            </Button>
            <Button type="submit" busy={saving}>
              Save profile
            </Button>
          </footer>
        </form>
      </Modal>

      <Modal
        isOpen={dialog === "status"}
        onClose={() => setDialog("")}
        title="Change student status"
        description={name}
      >
        <form
          className="app-form"
          onSubmit={async (e) => {
            e.preventDefault();
            // UX-08: leaving the school (withdrawn, transferred, graduated...) is confirmed first, like archiving a class.
            if (status !== "ACTIVE" && status !== String(profile.status ?? "")) {
              const ok = await confirmStatus({
                title: `Set ${name} to ${readable(status)}?`,
                message: "They leave class lists, attendance registers and marks entry. The record is kept and is not deleted.",
                confirmLabel: `Yes, set to ${readable(status)}`,
              });
              if (!ok) return;
            }
            await run(e, () =>
              studentApi.changeStatus(tenantId!, studentId!, { status, reason: statusReason }),
            );
          }}
        >
          {formError && <Notice tone="danger">{formError}</Notice>}
          <SelectField
            id="student-new-status"
            label="New status"
            value={status}
            onChange={(e) => setStatus(e.target.value)}
          >
            {STATUSES.map((s) => (
              <option key={s} value={s}>
                {readable(s)}
              </option>
            ))}
          </SelectField>
          <TextAreaField
            id="student-status-reason"
            label="Reason for the change"
            required
            rows={3}
            value={statusReason}
            onChange={(e) => setStatusReason(e.target.value)}
          />
          <footer className="app-modal__footer">
            <Button
              type="button"
              variant="secondary"
              onClick={() => setDialog("")}
              disabled={saving}
            >
              Cancel
            </Button>
            <Button type="submit" busy={saving} disabled={!statusReason.trim()}>
              Save status
            </Button>
          </footer>
        </form>
      </Modal>

      {dialog === "guardian" && tenantId && studentId && (
        <GuardianManagerModal
          tenantId={tenantId}
          studentId={studentId}
          guardians={guardians}
          onClose={() => setDialog("")}
          onSaved={() => {
            void loadGuardians();
          }}
        />
      )}
    </div>
  );
}

/**
 * BLK-01: lets an admin give an existing student a sign-in account from the Sign-in & roles tab.
 * The button is enabled only when the server says a login is allowed yet (for a school student,
 * the class's view-only student login must be on); otherwise it is disabled with the reason.
 * The one-time password is shown once in the shared credentials dialog, like staff and guardians.
 */
function CreateStudentSignIn({
  tenantId,
  studentId,
  studentName,
  onCreated,
}: {
  tenantId: string;
  studentId: string;
  studentName: string;
  onCreated: () => void;
}) {
  const [eligibility, setEligibility] = useState<SignInEligibility | null>(null);
  const [loadError, setLoadError] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [created, setCreated] = useState<{ signInName: string; temporaryPassword: string } | null>(null);

  useEffect(() => {
    let active = true;
    setLoadError("");
    studentApi
      .signInEligibility(tenantId, studentId)
      .then((r) => {
        if (active) setEligibility(r.data);
      })
      .catch((e) => {
        if (active) setLoadError(failure(e));
      });
    return () => {
      active = false;
    };
  }, [tenantId, studentId]);

  const create = async () => {
    setBusy(true);
    setError("");
    try {
      const { data } = await studentApi.createSignInAccount(tenantId, studentId);
      setCreated({ signInName: data.signInName, temporaryPassword: data.temporaryPassword });
    } catch (e) {
      setError(failure(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Panel
      title="Sign-in account"
      description="Give this student their own sign-in. They can only view their information."
    >
      {loadError && (
        <Notice tone="danger" inline>
          {loadError}
        </Notice>
      )}
      {error && (
        <Notice tone="danger" inline>
          {error}
        </Notice>
      )}
      <p className="app-note">This student has no sign-in account yet.</p>
      {eligibility && !eligibility.eligible && eligibility.reason && (
        <Notice tone="warning" inline>
          {eligibility.reason}
        </Notice>
      )}
      <div className="app-inline-actions">
        <Button
          onClick={() => void create()}
          busy={busy}
          disabled={!eligibility || !eligibility.eligible || busy}
        >
          Create sign-in account
        </Button>
      </div>
      {created && (
        <CreatedCredentialsModal
          isOpen
          user={{
            displayName: studentName,
            identifier: { label: "Sign-in name", value: created.signInName },
            temporaryPassword: created.temporaryPassword,
          }}
          kicker="STUDENT SIGN-IN CREATED"
          title="Student can now sign in"
          description="Give this temporary password to the student. It is shown once here, and you can see it again on this tab until they set their own."
          summary={
            <>
              Student <strong>{studentName}</strong> can now sign in with sign-in name{" "}
              <strong>{created.signInName}</strong>.
            </>
          }
          onClose={() => {
            setCreated(null);
            onCreated();
          }}
        />
      )}
    </Panel>
  );
}

function AddNoteForm({
  tenantId,
  studentId,
  onSaved,
}: {
  tenantId: string;
  studentId: string;
  onSaved: () => void;
}) {
  const [category, setCategory] = useState("DISCIPLINE");
  const [body, setBody] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const { confirm, dialog } = useConfirm();
  return (
    <form
      className="app-form"
      onSubmit={async (e) => {
        e.preventDefault();
        if (!(await confirm({
          title: `Add this ${readable(category).toLowerCase()} note?`,
          message: "A note cannot be edited or deleted after it is saved.",
          confirmLabel: "Yes, add note",
          confirmTone: "primary",
        }))) return;
        setBusy(true);
        setError("");
        try {
          await studentApi.addNote(tenantId, studentId, { category, body });
          setBody("");
          onSaved();
        } catch (x) {
          setError(failure(x));
        } finally {
          setBusy(false);
        }
      }}
    >
      {dialog}
      {error && <Notice tone="danger">{error}</Notice>}
      <SelectField
        id="student-note-category"
        label="Category"
        value={category}
        onChange={(e) => setCategory(e.target.value)}
      >
        {["DISCIPLINE", "HEALTH"].map((c) => (
          <option key={c} value={c}>
            {readable(c)}
          </option>
        ))}
      </SelectField>
      <TextAreaField
        id="student-note-body"
        label="Note"
        required
        maxLength={5000}
        rows={4}
        value={body}
        onChange={(e) => setBody(e.target.value)}
      />
      <Button type="submit" busy={busy} disabled={!body.trim()}>
        Add note
      </Button>
    </form>
  );
}

/** Old guardian, note and hold links: everything is now shown on the student's own page. */
export function StudentSubrecordDetailPage() {
  const { studentId } = useParams();
  return <Navigate to={`/admin/students/${studentId}`} replace />;
}
