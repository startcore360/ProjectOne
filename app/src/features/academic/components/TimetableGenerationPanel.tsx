import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import {
  Form,
  Badge,
  Button,
  DataTable,
  Drawer,
  EmptyState,
  Modal,
  Notice,
  Panel,
  SelectField,
  SkeletonCard,
  TextField,
  useConfirm,
} from "../../../design-system/components";
import type { SectionItem } from "../../institution-admin/api/institutionService";
import { WeeklyPeriodsGrid } from "./WeeklyPeriodsGrid";
import type { GridAllocation } from "./weeklyPeriods";
import "./TimetableGenerationPanel.css";
import { startInside } from "./timetableDates";
import { AssignSubstituteForm, type SubstituteStart } from "./SubstitutesPanel";

type AllocationOption = {
  subjectAllocationId: string;
  sectionId: string | null;
  subjectGroupId: string | null;
  sectionName?: string | null;
  groupName?: string | null;
  status: string;
  label: string;
};
type TeacherOption = {
  staff_profile_id: string;
  full_name: string;
  staff_assignment_id: string;
  designation: string;
};
type Availability = {
  teacher_availability_id: string;
  staff_profile_id: string;
  full_name: string;
  working_days: number[] | string;
  unavailable_slots: Array<{ dayOfWeek: number; periodNo: number }> | string;
  max_periods_per_day: number;
  max_periods_per_week: number;
};
type Pin = {
  timetable_pin_id: string;
  section_id: string | null;
  subject_group_id: string | null;
  subject_allocation_id: string | null;
  day_of_week: number;
  period_no: number;
  pin_label: string;
  target_name: string;
};
type RunSlot = {
  timetable_slot_id: string;
  section_id: string | null;
  subject_group_id: string | null;
  teacher_id: string | null;
  room_id: string | null;
  subject_name: string | null;
  target_name: string;
  teacher_name: string | null;
  room_name: string;
  day_of_week: number;
  period_no: number;
  start_time: string;
  end_time: string;
  status: string;
};
type Run = {
  generation_run_id: string;
  status: string;
  seed: number;
  placed_period_count: number;
  unplaced_period_count: number;
  report_json: Report | string;
  slots?: RunSlot[];
};
type Substitute = {
  staffProfileId: string;
  staffAssignmentId: string;
  fullName: string;
  designation: string;
  availability: string;
};
type ReportIssue = {
  message: string;
  kind?:
    | "TEACHER_OVERLOADED"
    | "MISSING_WEEKLY_PERIODS"
    | "SECTION_OVER_CAPACITY"
    | "SAME_SUBJECT_SEVERAL_TEACHERS";
  teacherName?: string;
  assigned?: number;
  capacity?: number;
  subjectName?: string;
  targetName?: string;
  needed?: number;
  available?: number;
  teachers?: string[];
  periods?: number;
};
type Report = {
  kind?: "EDIT_COPY";
  feasible?: boolean;
  summary?: string;
  warnings?: ReportIssue[];
  feasibilityIssues?: ReportIssue[];
  configurationIssues?: ReportIssue[];
  unplaced?: Array<{ subjectName: string; periodOrdinal: number; reason: string }>;
};
type Unavailable = { dayOfWeek: number; periodNo: number };
/** One teacher with availability worked out by the server: saved values win; otherwise weekly-off days, approved leave and periods already taught. */
type OverviewRow = {
  staff_profile_id: string;
  full_name: string;
  designation: string;
  source: "SAVED" | "AUTOMATIC";
  working_days: number[];
  unavailable_slots: Unavailable[];
  max_periods_per_day: number;
  max_periods_per_week: number;
  leave: Array<{ from: string; to: string }>;
  periods_by_day: Record<string, number>;
};
const shortDate = (iso: string) =>
  new Date(iso + "T00:00:00").toLocaleDateString("en-GB", { day: "numeric", month: "short" });
const DAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];
const PERIODS = Array.from({ length: 20 }, (_, i) => i + 1);
const localDate = () => {
  const date = new Date();
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
};
/** A fresh generation seed for each run (any whole number the server accepts). */
const nextSeed = () => Math.floor(Math.random() * 2_000_000_000);
const apiPath = (tenantId: string) => "/api/tenants/" + tenantId + "/academic/timetable/generation";
const err = (e: unknown, fallback: string) => {
  const x = e as { response?: { status?: number; data?: { message?: string } } };
  if (x.response?.status === 401)
    return "Your session has expired. Sign in again, then return to the timetable.";
  if (x.response?.status === 403)
    return "You do not have permission to manage automatic timetable drafts. Contact your institution Admin to review your access.";
  return x.response?.data?.message ?? (e instanceof Error ? e.message : fallback);
};
function arrayValue<T>(value: T[] | string | null | undefined): T[] {
  if (Array.isArray(value)) return value;
  if (!value) return [];
  if (typeof value === "string" && value.startsWith("{") && value.endsWith("}"))
    return value
      .slice(1, -1)
      .split(",")
      .filter(Boolean)
      .map((x) => Number(x)) as T[];
  try {
    const parsed = JSON.parse(value);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}
function reportValue(value: Report | string): Report {
  if (typeof value !== "string") return value ?? {};
  try {
    return JSON.parse(value) as Report;
  } catch {
    return {};
  }
}

type FixAction = { label: string; run: () => void };
type Fix = { key: string; title: string; detail?: string; action?: FixAction; check?: boolean };
const plural = (n: number, word: string, many = word + "s") => n + " " + (n === 1 ? word : many);
const slotLabel = (s: RunSlot) =>
  (s.subject_name ?? "Subject") +
  " · " +
  s.target_name +
  " · " +
  DAYS[s.day_of_week - 1] +
  " period " +
  s.period_no;
type FixRoutes = {
  weekly: FixAction;
  allocations: FixAction;
  teacherLimits: FixAction;
  /** Opens the periods-a-week table right here (no page change). */
  setPeriods: FixAction;
  /** Opens "give some of this teacher's classes to another teacher" right here. */
  giveAway: (teacherName: string) => FixAction;
};
/**
 * Turns the server report into a short list: one line per kind of problem, never one line per class or period,
 * each with a button to the place where it is fixed. Lines marked check are warnings that do not block.
 */
function buildFixes(report: Report, go: FixRoutes): Fix[] {
  const fixes: Fix[] = [];
  for (const x of (report.feasibilityIssues ?? []).filter((y) => y.kind === "TEACHER_OVERLOADED")) {
    const over = (x.assigned ?? 0) - (x.capacity ?? 0);
    fixes.push({
      key: "overloaded-" + (x.teacherName ?? ""),
      title:
        (x.teacherName ?? "A teacher") +
        " has " +
        x.assigned +
        " periods a week, but only " +
        x.capacity +
        " fit",
      detail:
        over +
        " too many. Give some of this teacher's classes to another teacher, or raise the limit if " +
        "they really can teach more.",
      action: go.giveAway(x.teacherName ?? ""),
    });
  }
  const full = (report.configurationIssues ?? []).filter((x) => x.kind === "SECTION_OVER_CAPACITY");
  if (full.length > 0) {
    fixes.push({
      key: "full",
      title: plural(full.length, "class needs", "classes need") + " more periods than the week has",
      detail: full
        .map(
          (x) =>
            (x.targetName ?? "Class") +
            ": " +
            x.needed +
            " needed, " +
            x.available +
            " in the week",
        )
        .join(" · "),
      action: go.setPeriods,
    });
  }
  const missing = (report.configurationIssues ?? []).filter(
    (x) => x.kind === "MISSING_WEEKLY_PERIODS",
  );
  if (missing.length > 0) {
    const byClass = new Map<string, number>();
    for (const x of missing)
      byClass.set(x.targetName ?? "A class", (byClass.get(x.targetName ?? "A class") ?? 0) + 1);
    fixes.push({
      key: "missing",
      title:
        "Periods a week not set for " +
        plural(byClass.size, "class", "classes") +
        " (" +
        plural(missing.length, "subject") +
        ")",
      detail:
        Array.from(byClass.entries())
          .map(([name, n]) => name + " (" + n + ")")
          .join(", ") + ". These classes are left out of the timetable until it is set.",
      action: { label: "Set periods a week", run: go.setPeriods.run },
    });
  }
  const other = new Set<string>();
  for (const x of [...(report.feasibilityIssues ?? []), ...(report.configurationIssues ?? [])]) {
    if (!x.kind) other.add(x.message);
  }
  for (const message of other) fixes.push({ key: "o-" + message, title: message });
  const unplaced = report.unplaced ?? [];
  if (unplaced.length > 0) {
    const bySubject = new Map<string, number>();
    for (const x of unplaced) bySubject.set(x.subjectName, (bySubject.get(x.subjectName) ?? 0) + 1);
    const reasons = Array.from(new Set(unplaced.map((x) => x.reason)));
    fixes.push({
      key: "unplaced",
      title: plural(unplaced.length, "period") + " could not be placed",
      detail:
        Array.from(bySubject.entries())
          .map(([subject, n]) => subject + " " + n)
          .join(", ") + (reasons.length === 1 ? ". " + reasons[0] : ""),
      // Usually explained by a line above; only offer a button when it is the only problem.
      action: fixes.length === 0 ? go.setPeriods : undefined,
    });
  }
  for (const x of report.warnings ?? []) {
    if (x.kind !== "SAME_SUBJECT_SEVERAL_TEACHERS") continue;
    fixes.push({
      key: "w-" + x.targetName + x.subjectName,
      check: true,
      title:
        "Check: " +
        x.targetName +
        " " +
        x.subjectName +
        " has " +
        plural(x.teachers?.length ?? 0, "teacher"),
      detail:
        (x.teachers ?? []).join(", ") +
        ", " +
        x.periods +
        " periods a week in total. Fine for team teaching; " +
        "otherwise remove the extra teachers.",
      action: go.allocations,
    });
  }
  return fixes;
}
/** What to press when an action fails, by the server's reason code. */
function fixForCode(
  code: string,
  go: FixRoutes & { retry: FixAction; makeAgain: FixAction },
): FixAction | null {
  if (code === "TIMETABLE_NO_ACTIVE_ALLOCATIONS" || code === "TIMETABLE_ALLOCATION_CHANGED")
    return go.allocations;
  if (code.startsWith("TIMETABLE_REQUIREMENT") || code === "TIMETABLE_SUBJECT_DAILY_LIMIT")
    return go.weekly;
  if (code === "TIMETABLE_TEACHER_LOAD_CHANGED") return go.teacherLimits;
  if (
    code === "TIMETABLE_NOTHING_PUBLISHED" ||
    code.includes("CONFLICT") ||
    code.startsWith("TIMETABLE_DRAFT")
  )
    return go.makeAgain;
  if (code === "NETWORK" || code === "SERVER") return go.retry;
  return null;
}
const codeOf = (e: unknown) => {
  const x = e as { response?: { status?: number; data?: { code?: string } } };
  if (!x.response) return "NETWORK";
  if ((x.response.status ?? 0) >= 500) return "SERVER";
  return x.response.data?.code ?? "";
};
const dmy = (iso: string) =>
  iso ? iso.slice(8, 10) + "-" + iso.slice(5, 7) + "-" + iso.slice(0, 4) : "";

export function TimetableGenerationPanel(props: {
  tenantId: string;
  institutionId: string;
  academicSessionId: string;
  /** First and last day of the chosen school year (YYYY-MM-DD), so the dates can only be picked inside it. */
  sessionStart?: string;
  sessionEnd?: string;
  sessionLabel?: string;
  /** Opens another screen (a fix button); defaults to a normal page change. */
  onNavigate?: (path: string) => void;
  allocations: AllocationOption[];
  sections: SectionItem[];
  onRefresh: () => void;
  /**
   * Which part to show. "steps" (default) is the whole two-step panel. The 3-step timetable builder shows the
   * parts on their own: "make" (make + result), "rules" (teacher days off and fixed periods) and "substitute".
   */
  view?: "steps" | "make" | "rules" | "substitute";
  /** Builder only: open step 1 (periods a week) or step 3 (check and publish). */
  onGoToStep?: (step: 1 | 3) => void;
  /** May set the substitute (SUBSTITUTE_ASSIGN): shows Assign next to each found teacher. */
  canAssignSubstitute?: boolean;
  /** Called after a substitute is saved. */
  onSubstituteAssigned?: () => void;
  /** Builder only: open the Rules drawer. */
  onOpenRules?: () => void;
  /** Builder only: change it to read the draft again (for example after publishing from the grid). */
  refreshKey?: number;
}) {
  const { tenantId, institutionId, academicSessionId, allocations, sections, onRefresh } = props;
  const sessionStart = props.sessionStart ?? "";
  const sessionEnd = props.sessionEnd ?? "";
  const [loading, setLoading] = useState(false),
    [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    // The text of an error that came from "Make timetable": that one is shown next to the Make button,
    // because the notice at the top of the panel can be off screen while the user looks at the button.
    [makeError, setMakeError] = useState(""),
    [feedback, setFeedback] = useState("");
  const [overview, setOverview] = useState<OverviewRow[]>([]),
    [availability, setAvailability] = useState<Availability[]>([]),
    [pins, setPins] = useState<Pin[]>([]),
    [teachers, setTeachers] = useState<TeacherOption[]>([]),
    [generationAllocations, setGenerationAllocations] = useState<AllocationOption[]>([]);
  const [teacherId, setTeacherId] = useState(""),
    [workingDays, setWorkingDays] = useState<number[]>([1, 2, 3, 4, 5]),
    [maxDaily, setMaxDaily] = useState("6"),
    [maxWeekly, setMaxWeekly] = useState("30"),
    [unavailable, setUnavailable] = useState<Unavailable[]>([]),
    [unavailableDay, setUnavailableDay] = useState("1"),
    [unavailablePeriod, setUnavailablePeriod] = useState("1");
  const [pinTargetType, setPinTargetType] = useState("SECTION"),
    [pinTargetId, setPinTargetId] = useState(""),
    [pinAllocation, setPinAllocation] = useState(""),
    [pinDay, setPinDay] = useState("1"),
    [pinPeriod, setPinPeriod] = useState("1"),
    [pinLabel, setPinLabel] = useState("Assembly");
  const [errorFix, setErrorFix] = useState<FixAction | null>(null),
    [changesFrom, setChangesFrom] = useState("");
  const [teacherDrawerOpen, setTeacherDrawerOpen] = useState(false),
    [pinOpen, setPinOpen] = useState(false),
    [drawerError, setDrawerError] = useState("");
  const [weeklyOpen, setWeeklyOpen] = useState(false),
    [giveFor, setGiveFor] = useState(""),
    [gridRows, setGridRows] = useState<GridAllocation[]>([]),
    [givePick, setGivePick] = useState<Record<string, string>>({}),
    [giveBusy, setGiveBusy] = useState(""),
    [giveMessage, setGiveMessage] = useState<{ tone: "success" | "danger"; text: string } | null>(
      null,
    );
  const [extrasOpen, setExtrasOpen] = useState(false),
    [substituteOpen, setSubstituteOpen] = useState(false);
  const [validFrom, setValidFrom] = useState(() =>
      startInside(localDate(), sessionStart, sessionEnd),
    ),
    [validTo, setValidTo] = useState(""),
    [scopeType, setScopeType] = useState("ALL"),
    [scopeId, setScopeId] = useState("");
  const [run, setRun] = useState<Run | null>(null),
    [confirmPublish, setConfirmPublish] = useState(false);
  const [currentStep, setCurrentStep] = useState(1);
  const { confirm, dialog: confirmDialog } = useConfirm();
  const [swapFirst, setSwapFirst] = useState(""),
    [swapSecond, setSwapSecond] = useState("");
  const [substituteAllocation, setSubstituteAllocation] = useState(""),
    [substituteDate, setSubstituteDate] = useState(localDate());
  const [substitutePeriod, setSubstitutePeriod] = useState("1"),
    [substituteResults, setSubstituteResults] = useState<Substitute[]>([]),
    [substituteLoading, setSubstituteLoading] = useState(false),
    [substituteSearched, setSubstituteSearched] = useState(false),
    [assignStart, setAssignStart] = useState<SubstituteStart | null>(null);
  const allocationOptions = generationAllocations.length > 0 ? generationAllocations : allocations;
  const activeAllocations = useMemo(
    () => allocationOptions.filter((a) => a.status === "ACTIVE"),
    [allocationOptions],
  );
  const sectionOptions = useMemo(
    () =>
      sections.length > 0
        ? sections
        : Array.from(
            new Map(
              activeAllocations
                .filter((a) => a.sectionId)
                .map(
                  (a) =>
                    [
                      a.sectionId!,
                      { sectionId: a.sectionId!, sectionName: a.sectionName ?? a.label },
                    ] as const,
                ),
            ).values(),
          ),
    [sections, activeAllocations],
  );
  const groupOptions = useMemo(
    () =>
      Array.from(
        new Map(
          activeAllocations
            .filter((a) => a.subjectGroupId)
            .map(
              (a) =>
                [
                  a.subjectGroupId!,
                  { subjectGroupId: a.subjectGroupId!, groupName: a.groupName ?? a.label },
                ] as const,
            ),
        ).values(),
      ),
    [activeAllocations],
  );
  const pinTargets = useMemo(
    () =>
      pinTargetType === "SECTION"
        ? sectionOptions.map((s) => ({ id: s.sectionId, label: s.sectionName }))
        : groupOptions.map((g) => ({ id: g.subjectGroupId, label: g.groupName })),
    [pinTargetType, sectionOptions, groupOptions],
  );
  const teacherOptions = useMemo(() => teachers, [teachers]);
  const selectedTeacherName =
    overview.find((row) => row.staff_profile_id === teacherId)?.full_name ??
    teachers.find((row) => row.staff_profile_id === teacherId)?.full_name ??
    "";
  const sessionHint =
    sessionStart && sessionEnd
      ? "Pick a day in " +
        (props.sessionLabel ? "school year " + props.sessionLabel : "the school year") +
        ": " +
        dmy(sessionStart) +
        " to " +
        dmy(sessionEnd) +
        "."
      : undefined;
  useEffect(() => {
    // A different school year was chosen: move the dates inside it.
    setValidFrom((current) => startInside(current || localDate(), sessionStart, sessionEnd));
    setValidTo((current) => (current && sessionEnd && current > sessionEnd ? "" : current));
  }, [sessionStart, sessionEnd]);
  function openTeacher(id: string) {
    setDrawerError("");
    setUnavailableDay("1");
    setUnavailablePeriod("1");
    setTeacherId(id);
    setTeacherDrawerOpen(true);
  }
  function closeTeacher() {
    if (busy) return;
    setTeacherDrawerOpen(false);
    setTeacherId("");
    setDrawerError("");
  }
  function closePin() {
    if (busy) return;
    setPinOpen(false);
    setDrawerError("");
  }
  const report = run ? reportValue(run.report_json) : null;
  const canPublish =
    !!run &&
    !!report &&
    run.status === "DRAFT" &&
    !!report.feasible &&
    run.unplaced_period_count === 0;
  const draftSlots = useMemo(
    () => (run?.slots ?? []).filter((slot) => slot.status === "DRAFT"),
    [run],
  );
  const navigate = props.onNavigate;
  const routes = useMemo<FixRoutes>(
    () => ({
      setPeriods: { label: "Set periods a week", run: () => setWeeklyOpen(true) },
      giveAway: (teacherName: string) => ({
        label: "Give classes to another teacher",
        run: () => setGiveFor(teacherName),
      }),
      weekly: {
        label: "Change periods a week",
        run: () => (props.onGoToStep ? props.onGoToStep(1) : setCurrentStep(1)),
      },
      allocations: {
        label: "Open Subject allocations",
        run: () => {
          const path = "/admin/setup/academic-governance?tab=allocation";
          if (navigate) navigate(path);
          else window.location.assign(path);
        },
      },
      teacherLimits: {
        label: "Open teacher limits",
        run: () => {
          if (props.onOpenRules) return props.onOpenRules();
          setCurrentStep(2);
          setExtrasOpen(true);
        },
      },
    }),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [navigate, props.onGoToStep, props.onOpenRules],
  );
  const fixes = useMemo(() => (report ? buildFixes(report, routes) : []), [report, routes]);
  const blocking = fixes.filter((fix) => !fix.check);
  const isEditCopy = report?.kind === "EDIT_COPY";
  // The day the changes start: what the person picked, else tomorrow (inside the school year). Always sent as shown.
  const tomorrow = (() => {
    const d = new Date();
    d.setDate(d.getDate() + 1);
    return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
  })();
  const changeDay = changesFrom || startInside(tomorrow, sessionStart, sessionEnd);
  /** Shows a failure with a button that leads to the fix, or a retry. */
  function fail(ex: unknown, fallback: string, retry: () => void) {
    setError(err(ex, fallback));
    setErrorFix(
      fixForCode(codeOf(ex), {
        ...routes,
        retry: { label: "Try again", run: retry },
        makeAgain: {
          label: "Go to Make timetable",
          run: () => {
            setCurrentStep(2);
            document
              .getElementById("c7-valid-from")
              ?.scrollIntoView({ behavior: "smooth", block: "center" });
          },
        },
      }),
    );
  }
  // "Give classes to another teacher": the classes this teacher teaches, with the periods and the other teachers' load.
  const loadGrid = useCallback(async () => {
    const res = await api.get<GridAllocation[]>(apiPath(tenantId) + "/requirements/grid", {
      params: { institutionId, academicSessionId },
    });
    setGridRows(Array.isArray(res.data) ? res.data : []);
  }, [tenantId, institutionId, academicSessionId]);
  useEffect(() => {
    if (!giveFor) return;
    setGiveMessage(null);
    setGivePick({});
    loadGrid().catch((e) =>
      setGiveMessage({ tone: "danger", text: err(e, "Could not load this teacher's classes.") }),
    );
  }, [giveFor, loadGrid]);
  const loadByName = useMemo(() => {
    const out = new Map<string, number>();
    for (const row of gridRows)
      out.set(row.teacher_name, (out.get(row.teacher_name) ?? 0) + (row.periods_per_week ?? 0));
    return out;
  }, [gridRows]);
  const capOf = (staffProfileId: string) =>
    overview.find((row) => row.staff_profile_id === staffProfileId)?.max_periods_per_week ?? 30;
  const giveTeacherRow = overview.find((row) => row.full_name === giveFor);
  const giveLoad = loadByName.get(giveFor) ?? 0;
  const giveCap = giveTeacherRow ? capOf(giveTeacherRow.staff_profile_id) : 30;
  const giveRows = gridRows.filter(
    (row) => row.teacher_name === giveFor && (row.periods_per_week ?? 0) > 0,
  );
  async function giveClass(row: GridAllocation) {
    const staffAssignmentId = givePick[row.subject_allocation_id];
    if (!staffAssignmentId) return;
    if (!teachers.some((t) => t.staff_assignment_id === staffAssignmentId)) {
      setGiveMessage({
        tone: "danger",
        text: "We could not tell which teacher you picked. Reload the page and try again.",
      });
      return;
    }
    setGiveBusy(row.subject_allocation_id);
    setGiveMessage(null);
    try {
      await api.post(apiPath(tenantId) + "/allocations/give-to-teacher", {
        institutionId,
        academicSessionId,
        subjectAllocationId: row.subject_allocation_id,
        staffAssignmentId,
      });
      const to =
        teachers.find((t) => t.staff_assignment_id === staffAssignmentId)?.full_name ??
        "the other teacher";
      setGiveMessage({
        tone: "success",
        text:
          (row.class_name ? row.class_name + " " : "") +
          row.section_name +
          " " +
          row.subject_name +
          " now goes to " +
          to +
          ". Close this and press Make it again when you are done.",
      });
      await Promise.all([loadGrid(), reload()]);
      onRefresh();
    } catch (ex) {
      setGiveMessage({ tone: "danger", text: err(ex, "Nothing was changed. Try again.") });
    } finally {
      setGiveBusy("");
    }
  }
  const reload = useCallback(async () => {
    const [a, p, t, g, o] = await Promise.all([
      api.get<Availability[]>(apiPath(tenantId) + "/teacher-availability", {
        params: { institutionId, academicSessionId },
      }),
      api.get<Pin[]>(apiPath(tenantId) + "/pins", { params: { institutionId, academicSessionId } }),
      api.get<TeacherOption[]>(apiPath(tenantId) + "/teachers", {
        params: { institutionId, academicSessionId },
      }),
      api.get<AllocationOption[]>(apiPath(tenantId) + "/allocations", {
        params: { institutionId, academicSessionId },
      }),
      api
        .get<OverviewRow[]>(apiPath(tenantId) + "/teacher-availability/overview", {
          params: { institutionId, academicSessionId },
        })
        .catch(() => ({ data: [] as OverviewRow[] })),
    ]);
    // The open draft comes back after a page reload (204 = none).
    const current = await api
      .get<Run | "">(apiPath(tenantId) + "/runs/current", {
        params: { institutionId, academicSessionId },
      })
      .catch(() => ({ data: "" as const }));
    if (current.data && typeof current.data === "object" && "generation_run_id" in current.data) {
      setRun(current.data);
    } else if (props.refreshKey) {
      // Builder: the draft was published or replaced elsewhere (for example from the grid).
      setRun(null);
    }
    setOverview(Array.isArray(o.data) ? o.data : []);
    setAvailability(a.data);
    setPins(p.data);
    setTeachers(t.data);
    setGenerationAllocations(g.data);
  }, [tenantId, institutionId, academicSessionId, props.refreshKey]);
  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    reload()
      .catch((e) => {
        if (active) setError(err(e, "Unable to load timetable generation setup."));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [reload, props.refreshKey]);
  useEffect(() => {
    // Saved values first; otherwise what the server worked out automatically for this teacher.
    const row =
      availability.find((item) => item.staff_profile_id === teacherId) ??
      overview.find((item) => item.staff_profile_id === teacherId);
    if (!row) {
      setWorkingDays([1, 2, 3, 4, 5]);
      setUnavailable([]);
      setMaxDaily("6");
      setMaxWeekly("30");
      return;
    }
    setWorkingDays(arrayValue<number>(row.working_days));
    setUnavailable(arrayValue<Unavailable>(row.unavailable_slots));
    setMaxDaily(String(row.max_periods_per_day));
    setMaxWeekly(String(row.max_periods_per_week));
  }, [teacherId, availability, overview]);

  async function saveAvailability(e: FormEvent) {
    e.preventDefault();
    if (!teacherId || workingDays.length === 0) return;
    setBusy(true);
    setDrawerError("");
    setError("");
    setFeedback("");
    try {
      await api.put(apiPath(tenantId) + "/teacher-availability", {
        institutionId,
        academicSessionId,
        staffProfileId: teacherId,
        workingDays,
        unavailableSlots: unavailable,
        maxPeriodsPerDay: Number(maxDaily),
        maxPeriodsPerWeek: Number(maxWeekly),
      });
      await reload();
      setFeedback((selectedTeacherName || "Teacher") + "'s availability saved.");
      setTeacherDrawerOpen(false);
      setTeacherId("");
    } catch (ex) {
      setDrawerError(err(ex, "Unable to save teacher availability."));
    } finally {
      setBusy(false);
    }
  }
  function addUnavailable() {
    const next = { dayOfWeek: Number(unavailableDay), periodNo: Number(unavailablePeriod) };
    setUnavailable((rows) =>
      rows.some((p) => p.dayOfWeek === next.dayOfWeek && p.periodNo === next.periodNo)
        ? rows
        : [...rows, next],
    );
  }
  async function addPin(e: FormEvent) {
    e.preventDefault();
    if (!pinTargetId || !pinLabel.trim()) return;
    setBusy(true);
    setDrawerError("");
    setError("");
    try {
      await api.post(apiPath(tenantId) + "/pins", {
        institutionId,
        academicSessionId,
        sectionId: pinTargetType === "SECTION" ? pinTargetId : null,
        subjectGroupId: pinTargetType === "GROUP" ? pinTargetId : null,
        subjectAllocationId: pinAllocation || null,
        roomId: null,
        dayOfWeek: Number(pinDay),
        periodNo: Number(pinPeriod),
        label: pinLabel.trim(),
      });
      await reload();
      setFeedback("Fixed period saved. The next timetable you make keeps it.");
      setPinOpen(false);
      setPinTargetId("");
      setPinAllocation("");
    } catch (ex) {
      setDrawerError(err(ex, "Unable to save the fixed period."));
    } finally {
      setBusy(false);
    }
  }
  async function removePin(id: string) {
    const ok = await confirm({
      title: "Remove this fixed period?",
      message: "The next timetable you make will not keep it.",
      confirmLabel: "Remove",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    try {
      await api.delete(apiPath(tenantId) + "/pins/" + id, { params: { institutionId } });
      await reload();
    } catch (ex) {
      setError(err(ex, "Unable to remove the fixed period."));
    } finally {
      setBusy(false);
    }
  }
  async function findSubstitutes(e: FormEvent) {
    e.preventDefault();
    setSubstituteLoading(true);
    setError("");
    setFeedback("");
    setSubstituteResults([]);
    setSubstituteSearched(false);
    try {
      const res = await api.post<Substitute[]>(apiPath(tenantId) + "/substitute-suggestions", {
        institutionId,
        subjectAllocationId: substituteAllocation,
        date: substituteDate,
        periodNo: Number(substitutePeriod),
      });
      setSubstituteResults(res.data);
      setSubstituteSearched(true);
      if (res.data.length === 0)
        setFeedback(
          "No available same-subject substitute was found for that period. Check staff attendance, approved leave and teacher availability.",
        );
    } catch (ex) {
      setError(err(ex, "Unable to find available substitutes."));
    } finally {
      setSubstituteLoading(false);
    }
  }
  async function generate(e?: FormEvent) {
    e?.preventDefault();
    setBusy(true);
    setErrorFix(null);
    setError("");
    setFeedback("");
    setRun(null);
    try {
      const res = await api.post<Run>(apiPath(tenantId) + "/runs", {
        institutionId,
        academicSessionId,
        validFrom,
        validTo: validTo || null,
        // A new seed each time, so "Make it again" can give a different arrangement. The run keeps it.
        seed: nextSeed(),
        scopeType,
        scopeId: scopeType === "ALL" ? null : scopeId,
      });
      setRun(res.data);
      setFeedback("Draft generated. Existing published timetable periods have not been changed.");
      onRefresh();
    } catch (ex) {
      const message = err(ex, "Unable to generate the timetable draft.");
      fail(ex, "Unable to generate the timetable draft.", () => void generate());
      setMakeError(message);
    } finally {
      setBusy(false);
    }
  }
  async function swapPeriods(e: FormEvent) {
    e.preventDefault();
    if (!run || !swapFirst || !swapSecond || swapFirst === swapSecond) return;
    setBusy(true);
    setError("");
    setFeedback("");
    try {
      const res = await api.put<Run>(
        apiPath(tenantId) + "/runs/" + run.generation_run_id + "/swap",
        { firstSlotId: swapFirst, secondSlotId: swapSecond },
        { params: { institutionId } },
      );
      setRun(res.data);
      setSwapFirst("");
      setSwapSecond("");
      setFeedback(
        "The two draft periods were swapped after checking teacher, class, room, availability and fixed-period clashes.",
      );
      onRefresh();
    } catch (ex) {
      setError(err(ex, "Those periods could not be swapped. The draft has not been changed."));
    } finally {
      setBusy(false);
    }
  }
  async function publish() {
    if (!run) return;
    setBusy(true);
    setError("");
    setErrorFix(null);
    setFeedback("");
    try {
      const res = await api.post<Run>(
        apiPath(tenantId) + "/runs/" + run.generation_run_id + "/publish",
        {},
        { params: isEditCopy ? { institutionId, effectiveFrom: changeDay } : { institutionId } },
      );
      setRun(res.data);
      setConfirmPublish(false);
      setFeedback(
        isEditCopy
          ? "Changes published. They start on " +
              dmy(changeDay) +
              "; before that day the old timetable stays (kept as history)."
          : "The timetable is published. The previous one is kept as history.",
      );
      onRefresh();
    } catch (ex) {
      setConfirmPublish(false);
      fail(ex, "Unable to publish. The published timetable has not been changed.", () =>
        setConfirmPublish(true),
      );
    } finally {
      setBusy(false);
    }
  }
  /** Makes (or reopens) the one editable copy of the published timetable. */
  async function startEdit() {
    setBusy(true);
    setError("");
    setErrorFix(null);
    setFeedback("");
    try {
      const res = await api.post<Run>(apiPath(tenantId) + "/runs/edit-copy", null, {
        params: { institutionId, academicSessionId },
      });
      setRun(res.data);
      setChangesFrom("");
      setFeedback(
        "Editing a copy. Move or swap lessons in the weekly grid above, then publish the changes.",
      );
      onRefresh();
    } catch (ex) {
      fail(ex, "Unable to start editing the published timetable.", () => void startEdit());
    } finally {
      setBusy(false);
    }
  }
  if (!institutionId || !academicSessionId) return null;
  const view = props.view ?? "steps";
  const showStepBar = view === "steps";
  const showWeekly = view === "steps" && currentStep === 1;
  const showExtrasToggle = view === "steps" && currentStep === 2;
  const showExtras = view === "rules" || (view === "steps" && currentStep === 2 && extrasOpen);
  const showMake = view === "make" || (view === "steps" && currentStep === 2);
  const showSubstitute = view === "steps" || view === "substitute";
  // Shown next to the Make button when the error came from making the timetable and that button is on screen.
  const makeErrorShown = showMake && error !== "" && error === makeError;
  const errorNotice = error ? (
    <Notice
      tone="danger"
      onDismiss={() => {
        setError("");
        setErrorFix(null);
      }}
    >
      {error}
      {errorFix && (
        <span className="tg-fix-actions">
          <Button
            size="sm"
            variant="secondary"
            onClick={() => {
              const next = errorFix;
              setError("");
              setErrorFix(null);
              next.run();
            }}
          >
            {errorFix.label}
          </Button>
        </span>
      )}
    </Notice>
  ) : null;
  const body = (
    <div className="tg-body">
      {loading && (
        <div role="status" aria-busy="true">
          <span className="sr-only">Loading timetable generation setup…</span>
          <SkeletonCard />
        </div>
      )}
      {error && !makeErrorShown && errorNotice}
      {feedback && <Notice tone="success">{feedback}</Notice>}
      {showStepBar && (
        <div className="tg-steps" aria-label="Timetable setup progress">
          <strong className="tg-steps__label">Step {currentStep} of 2</strong>
          <Button
            type="button"
            variant="secondary"
            size="sm"
            disabled={currentStep === 1}
            onClick={() => setCurrentStep((step) => Math.max(1, step - 1))}
          >
            Back
          </Button>
          {currentStep < 2 && (
            <Button type="button" size="sm" onClick={() => setCurrentStep(2)}>
              Next: make the timetable
            </Button>
          )}
        </div>
      )}
      {showWeekly && (
        <WeeklyPeriodsGrid
          tenantId={tenantId}
          institutionId={institutionId}
          academicSessionId={academicSessionId}
          onSaved={() => void reload()}
        />
      )}
      {showExtrasToggle && (
        <div className="tg-extras">
          <Button
            type="button"
            variant="secondary"
            size="sm"
            aria-expanded={extrasOpen}
            onClick={() => setExtrasOpen((open) => !open)}
          >
            {extrasOpen ? "▾" : "▸"} Extra rules (optional): teacher days off, fixed periods like
            Assembly
          </Button>
          {!extrasOpen && (
            <p className="app-hint">
              Not needed for most schools: teacher availability is already worked out from weekly
              offs and leave.
            </p>
          )}
        </div>
      )}
      {showExtras && (
        <Panel
          title="Teacher days off and free periods"
          description="Filled in for you from the weekly off days, approved leave and the periods teachers already teach. Press Change only if a teacher's row is wrong."
        >
          {overview.length === 0 ? (
            <EmptyState
              title="No teachers to show yet"
              description="Allocate subjects to teachers first. Their availability then appears here automatically."
            />
          ) : (
            (() => {
              const showSunday = overview.some(
                (row) => row.working_days.includes(7) || (row.periods_by_day["7"] ?? 0) > 0,
              );
              const days = DAYS.slice(0, showSunday ? 7 : 6);
              return (
                <>
                  <ul className="timetable-legend" aria-label="What the availability marks mean">
                    <li>
                      <span className="timetable-legend__swatch timetable-legend__swatch--off" />
                      Off: not a working day for this teacher
                    </li>
                    <li>
                      <span className="timetable-legend__swatch timetable-legend__swatch--published" />
                      Free to be scheduled
                    </li>
                    <li>
                      <span className="timetable-legend__swatch timetable-legend__swatch--draft" />
                      Some periods blocked by you
                    </li>
                  </ul>
                  <DataTable
                    pagination={false}
                    ariaLabel="Teacher availability for the week"
                    headers={["Teacher", ...days.map((d) => d.slice(0, 3)), "Limits", ""]}
                  >
                    {overview.map((row) => (
                      <tr key={row.staff_profile_id}>
                        <td>
                          <strong>{row.full_name}</strong>
                          <br />
                          <small>{row.designation}</small>
                          {row.leave.length > 0 && (
                            <span className="app-avail__leave">
                              On leave:{" "}
                              {row.leave
                                .map((range) =>
                                  range.from === range.to
                                    ? shortDate(range.from)
                                    : shortDate(range.from) + " – " + shortDate(range.to),
                                )
                                .join(", ")}
                            </span>
                          )}
                        </td>
                        {days.map((name, index) => {
                          const day = index + 1;
                          const works = row.working_days.includes(day);
                          const blocked = row.unavailable_slots.filter(
                            (slot) => slot.dayOfWeek === day,
                          ).length;
                          const teaching = row.periods_by_day[String(day)] ?? 0;
                          return (
                            <td key={name}>
                              {works ? (
                                <span
                                  className={
                                    "app-avail " +
                                    (blocked > 0 ? "app-avail--partial" : "app-avail--free")
                                  }
                                  title={
                                    name +
                                    ": free" +
                                    (blocked > 0
                                      ? ", " +
                                        blocked +
                                        " period" +
                                        (blocked === 1 ? "" : "s") +
                                        " blocked"
                                      : "") +
                                    (teaching > 0 ? ", " + teaching + " already teaching" : "")
                                  }
                                >
                                  Free{blocked > 0 && <small>{blocked} blocked</small>}
                                  {teaching > 0 && <small>{teaching} teaching</small>}
                                </span>
                              ) : (
                                <span
                                  className="app-avail app-avail--off"
                                  title={name + " is not a working day for this teacher"}
                                >
                                  Off
                                </span>
                              )}
                            </td>
                          );
                        })}
                        <td>
                          <small>
                            {row.max_periods_per_day} a day
                            <br />
                            {row.max_periods_per_week} a week
                          </small>
                        </td>
                        <td className="tg-row-action">
                          <Badge tone={row.source === "SAVED" ? "info" : "neutral"}>
                            {row.source === "SAVED" ? "Saved by you" : "Automatic"}
                          </Badge>
                          <Button
                            type="button"
                            size="sm"
                            variant="secondary"
                            aria-label={"Change " + row.full_name}
                            onClick={() => openTeacher(row.staff_profile_id)}
                          >
                            Change
                          </Button>
                        </td>
                      </tr>
                    ))}
                  </DataTable>
                </>
              );
            })()
          )}
        </Panel>
      )}
      {showExtras && (
        <Panel
          title="Fixed periods and blocked time"
          description="Keep a period free for assembly, sports or another event, or fix a lesson to one period."
          action={
            <Button type="button" size="sm" onClick={() => setPinOpen(true)} disabled={busy}>
              Add fixed period
            </Button>
          }
        >
          <DataTable
            headers={["Class", "Day", "Period", "Fixed item", ""]}
            empty={pins.length === 0}
            emptyMessage="No fixed periods yet. Press Add fixed period to keep a period for assembly or sports."
          >
            {pins.map((p) => (
              <tr key={p.timetable_pin_id}>
                <td>{p.target_name}</td>
                <td>{DAYS[p.day_of_week - 1]}</td>
                <td>{p.period_no}</td>
                <td>{p.pin_label}</td>
                <td>
                  <Button
                    size="sm"
                    variant="tertiary"
                    disabled={busy}
                    aria-label={"Remove " + p.pin_label + " for " + p.target_name}
                    onClick={() => void removePin(p.timetable_pin_id)}
                  >
                    Remove
                  </Button>
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
      <Drawer
        isOpen={teacherDrawerOpen}
        onClose={closeTeacher}
        title={"Change " + (selectedTeacherName || "teacher") + "'s availability"}
        description="Only change what is wrong. Everything else stays automatic."
        footer={
          <div className="tg-drawer__footer">
            <Button type="button" variant="secondary" onClick={closeTeacher} disabled={busy}>
              Cancel
            </Button>
            <Button
              type="submit"
              form="tg-teacher-form"
              busy={busy}
              disabled={busy || workingDays.length === 0}
            >
              Save
            </Button>
          </div>
        }
      >
        <Form id="tg-teacher-form" onSubmit={saveAvailability} className="tg-drawer">
          {drawerError && <Notice tone="danger">{drawerError}</Notice>}
          <fieldset className="tg-drawer__group">
            <legend>Working days</legend>
            <div className="tg-days" role="group" aria-label="Working days">
              {DAYS.map((name, i) => {
                const on = workingDays.includes(i + 1);
                return (
                  <button
                    key={name}
                    type="button"
                    className="tg-day"
                    aria-pressed={on}
                    title={name + (on ? ": working" : ": off")}
                    onClick={() =>
                      setWorkingDays((rows) =>
                        on ? rows.filter((day) => day !== i + 1) : [...rows, i + 1].sort(),
                      )
                    }
                  >
                    {name.slice(0, 3)}
                  </button>
                );
              })}
            </div>
            {workingDays.length === 0 && (
              <p className="app-hint">Choose at least one working day.</p>
            )}
          </fieldset>
          <div className="tg-drawer__pair">
            <TextField
              id="c7-max-daily"
              label="Most periods a day"
              type="number"
              min="1"
              max="20"
              value={maxDaily}
              onChange={(e) => setMaxDaily(e.target.value)}
            />
            <TextField
              id="c7-max-weekly"
              label="Most periods a week"
              type="number"
              min="1"
              max="140"
              value={maxWeekly}
              onChange={(e) => setMaxWeekly(e.target.value)}
            />
          </div>
          <fieldset className="tg-drawer__group">
            <legend>Periods this teacher cannot take</legend>
            <div className="tg-drawer__add">
              <SelectField
                id="c7-unavailable-day"
                label="Day"
                value={unavailableDay}
                onChange={(e) => setUnavailableDay(e.target.value)}
              >
                {DAYS.map((d, i) => (
                  <option key={d} value={i + 1}>
                    {d}
                  </option>
                ))}
              </SelectField>
              <SelectField
                id="c7-unavailable-period"
                label="Period"
                value={unavailablePeriod}
                onChange={(e) => setUnavailablePeriod(e.target.value)}
              >
                {PERIODS.map((p) => (
                  <option key={p} value={p}>
                    Period {p}
                  </option>
                ))}
              </SelectField>
              <Button type="button" variant="secondary" onClick={addUnavailable}>
                Add
              </Button>
            </div>
            {unavailable.length === 0 ? (
              <p className="app-hint">None. The teacher can take any period on a working day.</p>
            ) : (
              <ul className="tg-chips" aria-label="Blocked periods">
                {unavailable.map((p) => {
                  const label = DAYS[p.dayOfWeek - 1] + ", period " + p.periodNo;
                  return (
                    <li key={p.dayOfWeek + "-" + p.periodNo} className="tg-chip">
                      {label}
                      <button
                        type="button"
                        className="tg-chip__remove"
                        aria-label={"Remove " + label}
                        onClick={() =>
                          setUnavailable((rows) =>
                            rows.filter(
                              (x) => !(x.dayOfWeek === p.dayOfWeek && x.periodNo === p.periodNo),
                            ),
                          )
                        }
                      >
                        ×
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
          </fieldset>
        </Form>
      </Drawer>
      <Drawer
        isOpen={pinOpen}
        onClose={closePin}
        title="Add fixed period"
        description="The timetable keeps this period for the event, or puts the chosen lesson there."
        footer={
          <div className="tg-drawer__footer">
            <Button type="button" variant="secondary" onClick={closePin} disabled={busy}>
              Cancel
            </Button>
            <Button
              type="submit"
              form="tg-pin-form"
              busy={busy}
              disabled={busy || !pinTargetId || !pinLabel.trim()}
            >
              Save
            </Button>
          </div>
        }
      >
        <Form id="tg-pin-form" onSubmit={addPin} className="tg-drawer">
          {drawerError && <Notice tone="danger">{drawerError}</Notice>}
          <div className="tg-drawer__pair">
            <SelectField
              id="c7-pin-target-type"
              label="For"
              value={pinTargetType}
              onChange={(e) => {
                setPinTargetType(e.target.value);
                setPinTargetId("");
                setPinAllocation("");
              }}
            >
              <option value="SECTION">A class</option>
              <option value="GROUP">An elective group</option>
            </SelectField>
            <SelectField
              id="c7-pin-section"
              label={pinTargetType === "SECTION" ? "Class" : "Elective group"}
              required
              value={pinTargetId}
              onChange={(e) => setPinTargetId(e.target.value)}
            >
              <option value="">Choose</option>
              {pinTargets.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.label}
                </option>
              ))}
            </SelectField>
          </div>
          <div className="tg-drawer__pair">
            <SelectField
              id="c7-pin-day"
              label="Day"
              value={pinDay}
              onChange={(e) => setPinDay(e.target.value)}
            >
              {DAYS.map((d, i) => (
                <option key={d} value={i + 1}>
                  {d}
                </option>
              ))}
            </SelectField>
            <SelectField
              id="c7-pin-period"
              label="Period"
              value={pinPeriod}
              onChange={(e) => setPinPeriod(e.target.value)}
            >
              {PERIODS.map((p) => (
                <option key={p} value={p}>
                  Period {p}
                </option>
              ))}
            </SelectField>
          </div>
          <TextField
            id="c7-pin-label"
            label="Event or reason"
            required
            value={pinLabel}
            onChange={(e) => setPinLabel(e.target.value)}
          />
          <SelectField
            id="c7-pin-allocation"
            label="Fix a lesson here instead (optional)"
            value={pinAllocation}
            onChange={(e) => setPinAllocation(e.target.value)}
            disabled={!pinTargetId}
          >
            <option value="">No lesson: keep the period for the event</option>
            {activeAllocations
              .filter((a) =>
                pinTargetType === "SECTION"
                  ? a.sectionId === pinTargetId
                  : a.subjectGroupId === pinTargetId,
              )
              .map((a) => (
                <option key={a.subjectAllocationId} value={a.subjectAllocationId}>
                  {a.label}
                </option>
              ))}
          </SelectField>
        </Form>
      </Drawer>
      {showMake && (
        <Panel
          title="Make the timetable"
          description="Press Make timetable. Nobody is booked twice and teacher days off are kept. Nothing changes for students until you publish."
        >
          <Form onSubmit={generate} className="app-form">
            <div className="app-form-grid">
              <TextField
                id="c7-valid-from"
                label="Timetable starts"
                type="date"
                required
                min={sessionStart || undefined}
                max={sessionEnd || undefined}
                hint={sessionHint}
                value={validFrom}
                onChange={(e) => setValidFrom(e.target.value)}
              />
            </div>
            <details className="tg-more">
              <summary>More options</summary>
              <div className="app-form-grid">
                <TextField
                  id="c7-valid-to"
                  label="Timetable ends (optional)"
                  type="date"
                  min={validFrom}
                  max={sessionEnd || undefined}
                  value={validTo}
                  onChange={(e) => setValidTo(e.target.value)}
                />
                <SelectField
                  id="c7-scope"
                  label="Regenerate"
                  value={scopeType}
                  onChange={(e) => {
                    setScopeType(e.target.value);
                    setScopeId("");
                  }}
                >
                  <option value="ALL">Every class</option>
                  <option value="SECTION">Only one class / section</option>
                  <option value="TEACHER">Only one teacher</option>
                </SelectField>
                {scopeType === "SECTION" && (
                  <SelectField
                    id="c7-scope-section"
                    label="Class / section"
                    required
                    value={scopeId}
                    onChange={(e) => setScopeId(e.target.value)}
                  >
                    <option value="">Choose a class</option>
                    {sectionOptions.map((s) => (
                      <option key={s.sectionId} value={s.sectionId}>
                        {s.sectionName}
                      </option>
                    ))}
                  </SelectField>
                )}
                {scopeType === "TEACHER" && (
                  <SelectField
                    id="c7-scope-teacher"
                    label="Teacher"
                    required
                    value={scopeId}
                    onChange={(e) => setScopeId(e.target.value)}
                  >
                    <option value="">Choose a teacher</option>
                    {teacherOptions.map((t) => (
                      <option key={t.staff_profile_id} value={t.staff_profile_id}>
                        {t.full_name}
                      </option>
                    ))}
                  </SelectField>
                )}
              </div>
            </details>
            <div className="app-inline-actions">
              <Button
                type="submit"
                busy={busy}
                disabled={busy || !validFrom || (scopeType !== "ALL" && !scopeId)}
              >
                {busy ? "Making the timetable…" : run ? "Make it again" : "Make timetable"}
              </Button>
            </div>
            {makeErrorShown && errorNotice}
          </Form>
          {run && report && (
            <section className="tg-result" aria-label="Result">
              <div className="tg-result__head">
                <strong className="tg-result__count">
                  {isEditCopy
                    ? "Editing a copy of the published timetable"
                    : run.placed_period_count +
                      " of " +
                      (run.placed_period_count + run.unplaced_period_count) +
                      " periods placed"}
                </strong>
                <Badge
                  tone={
                    run.status === "PUBLISHED"
                      ? "info"
                      : blocking.length === 0
                        ? "success"
                        : "warning"
                  }
                >
                  {run.status === "PUBLISHED"
                    ? "Published"
                    : blocking.length === 0
                      ? "Ready to publish"
                      : "Draft, not published"}
                </Badge>
              </div>
              {isEditCopy && run.status === "DRAFT" ? (
                <p className="tg-result__text">
                  Move or swap lessons in the weekly grid above. Students and teachers keep seeing
                  the published timetable until you publish the changes.
                </p>
              ) : blocking.length === 0 ? (
                <p className="tg-result__text">
                  {run.status === "PUBLISHED"
                    ? "This timetable is live."
                    : "Every period is placed. Check the weekly grid above, then publish."}
                </p>
              ) : (
                <p className="tg-result__text">
                  Fix {blocking.length === 1 ? "this" : "these " + blocking.length + " things"},
                  then press Make it again:
                </p>
              )}
              {fixes.length > 0 && run.status === "DRAFT" && (
                <ul className="tg-fixes">
                  {fixes.map((fix) => (
                    <li key={fix.key} className={"tg-fix" + (fix.check ? " tg-fix--check" : "")}>
                      <div className="tg-fix__text">
                        <strong>{fix.title}</strong>
                        {fix.detail && <span>{fix.detail}</span>}
                      </div>
                      {fix.action && (
                        <Button
                          type="button"
                          size="sm"
                          variant="secondary"
                          onClick={fix.action.run}
                        >
                          {fix.action.label}
                        </Button>
                      )}
                    </li>
                  ))}
                </ul>
              )}
              {run.status === "DRAFT" && (run.slots ?? []).length > 1 && (
                <details className="tg-more">
                  <summary>Swap two periods</summary>
                  <Form onSubmit={swapPeriods} className="tg-swap">
                    <SelectField
                      id="c7-swap-first"
                      label="First period"
                      required
                      value={swapFirst}
                      onChange={(e) => setSwapFirst(e.target.value)}
                    >
                      <option value="">Choose a period</option>
                      {draftSlots.map((slot) => (
                        <option key={slot.timetable_slot_id} value={slot.timetable_slot_id}>
                          {slotLabel(slot)}
                        </option>
                      ))}
                    </SelectField>
                    <SelectField
                      id="c7-swap-second"
                      label="Second period"
                      required
                      value={swapSecond}
                      onChange={(e) => setSwapSecond(e.target.value)}
                    >
                      <option value="">Choose another period</option>
                      {draftSlots
                        .filter((slot) => slot.timetable_slot_id !== swapFirst)
                        .map((slot) => (
                          <option key={slot.timetable_slot_id} value={slot.timetable_slot_id}>
                            {slotLabel(slot)}
                          </option>
                        ))}
                    </SelectField>
                    <Button
                      type="submit"
                      variant="secondary"
                      busy={busy}
                      disabled={busy || !swapFirst || !swapSecond || swapFirst === swapSecond}
                    >
                      Swap
                    </Button>
                  </Form>
                </details>
              )}
              {run.status === "DRAFT" && (
                <div className="tg-result__publish">
                  {isEditCopy && (
                    <TextField
                      id="c7-changes-from"
                      label="Changes start from"
                      type="date"
                      required
                      min={startInside(localDate(), sessionStart, sessionEnd)}
                      max={sessionEnd || undefined}
                      hint="Before this day the current timetable stays, so attendance already taken still matches."
                      value={changeDay}
                      onChange={(e) => setChangesFrom(e.target.value)}
                    />
                  )}
                  <Button onClick={() => setConfirmPublish(true)} disabled={busy || !canPublish}>
                    {isEditCopy ? "Publish changes" : "Publish timetable"}
                  </Button>
                  {!canPublish && (
                    <span className="app-hint">{run && run.unplaced_period_count === 0 ? "Publish opens once the problems listed above are fixed and you press Make it again." : "Publish opens once every period is placed."}</span>
                  )}
                </div>
              )}
            </section>
          )}
          {(!run || run.status === "PUBLISHED") && (
            <div className="tg-edit">
              <div>
                <strong>Change the published timetable</strong>
                <span className="app-hint">
                  Makes an editable copy. Nothing changes for students until you publish the
                  changes.
                </span>
              </div>
              <Button
                type="button"
                variant="secondary"
                size="sm"
                busy={busy}
                disabled={busy}
                onClick={() => void startEdit()}
              >
                Edit timetable
              </Button>
            </div>
          )}
        </Panel>
      )}
      <Drawer
        isOpen={weeklyOpen}
        onClose={() => {
          setWeeklyOpen(false);
          void reload();
        }}
        title="Set periods a week"
        description="Type how many periods a week each subject gets. Use Copy to fill the other sections at once, then Save."
        size="lg"
      >
        {weeklyOpen && (
          <WeeklyPeriodsGrid
            tenantId={tenantId}
            institutionId={institutionId}
            academicSessionId={academicSessionId}
            onSaved={() => {
              void reload();
              onRefresh();
            }}
          />
        )}
        <p className="app-hint">When you are done, close this and press Make it again.</p>
      </Drawer>
      <Drawer
        isOpen={Boolean(giveFor)}
        onClose={() => setGiveFor("")}
        title="Give classes to another teacher"
        description={
          giveFor +
          " has " +
          giveLoad +
          " periods a week and the limit is " +
          giveCap +
          (giveLoad > giveCap
            ? ". Give away at least " + (giveLoad - giveCap) + " periods."
            : ". That fits now.")
        }
        size="lg"
        footer={
          <div className="tg-fix-actions">
            {giveTeacherRow && (
              <Button
                type="button"
                variant="secondary"
                onClick={() => {
                  const id = giveTeacherRow.staff_profile_id;
                  setGiveFor("");
                  openTeacher(id);
                }}
              >
                Raise the limit instead
              </Button>
            )}
            <Button type="button" onClick={() => setGiveFor("")}>
              Done
            </Button>
          </div>
        }
      >
        {giveMessage && (
          <Notice className="tg-give__notice" tone={giveMessage.tone} inline>
            {giveMessage.text}
          </Notice>
        )}
        {giveRows.length === 0 ? (
          <EmptyState
            title="No classes left to give"
            description={
              giveFor + " has no classes with periods set. Close this and press Make it again."
            }
          />
        ) : (
          <ul className="tg-give">
            {giveRows.map((row) => (
              <li key={row.subject_allocation_id} className="tg-give__row">
                <div className="tg-give__text">
                  <strong>
                    {(row.class_name ? row.class_name + " " : "") +
                      row.section_name +
                      " · " +
                      row.subject_name}
                  </strong>
                  <span>{row.periods_per_week} periods a week</span>
                </div>
                <SelectField
                  id={"give-" + row.subject_allocation_id}
                  label="Give to"
                  value={givePick[row.subject_allocation_id] ?? ""}
                  onChange={(e) =>
                    setGivePick((cur) => ({ ...cur, [row.subject_allocation_id]: e.target.value }))
                  }
                >
                  <option value="">Choose a teacher</option>
                  {teachers
                    .filter((t) => t.full_name !== giveFor)
                    // Best choice first: who fits with the most spare periods, then who goes over by the least.
                    .map((t) => ({
                      t,
                      spare: capOf(t.staff_profile_id) - (loadByName.get(t.full_name) ?? 0) - (row.periods_per_week ?? 0),
                    }))
                    .sort((a, b) => b.spare - a.spare || a.t.full_name.localeCompare(b.t.full_name))
                    .map(({ t }) => {
                      const load = loadByName.get(t.full_name) ?? 0;
                      const cap = capOf(t.staff_profile_id);
                      const fits = load + (row.periods_per_week ?? 0) <= cap;
                      return (
                        <option key={t.staff_assignment_id} value={t.staff_assignment_id}>
                          {t.full_name +
                            " · " +
                            load +
                            " of " +
                            cap +
                            (fits ? " · fits" : " · would be over")}
                        </option>
                      );
                    })}
                </SelectField>
                <Button
                  type="button"
                  size="sm"
                  busy={giveBusy === row.subject_allocation_id}
                  disabled={!givePick[row.subject_allocation_id] || Boolean(giveBusy)}
                  onClick={() => void giveClass(row)}
                >
                  Give class
                </Button>
              </li>
            ))}
          </ul>
        )}
      </Drawer>
      <Modal
        isOpen={confirmPublish}
        onClose={() => setConfirmPublish(false)}
        kicker="ADMIN CONFIRMATION"
        title={isEditCopy ? "Publish these changes?" : "Publish this timetable?"}
        titleId="c7-confirm-publish"
        size="md"
        description={
          isEditCopy
            ? "The changed timetable starts on " +
              dmy(changeDay) +
              ". The current one stays until the day before and is kept as history."
            : "The new timetable replaces the current one for every class. The current one is kept as history."
        }
        footer={
          <>
            <Button variant="secondary" onClick={() => setConfirmPublish(false)} disabled={busy}>
              Cancel
            </Button>
            <Button onClick={() => void publish()} busy={busy} disabled={busy}>
              Confirm publication
            </Button>
          </>
        }
      >
        <p>
          Confirm that the placed periods and timetable validity dates have been reviewed. The
          published timetable remains unchanged until you confirm.
        </p>
      </Modal>
      {showSubstitute && (
        <div className="tg-extras">
          <Button
            type="button"
            variant="secondary"
            size="sm"
            aria-expanded={substituteOpen}
            onClick={() => setSubstituteOpen((open) => !open)}
          >
            {substituteOpen ? "▾" : "▸"} Plan a substitute for an absent teacher
          </Button>
        </div>
      )}
      {showSubstitute && substituteOpen && (
        <Panel
          title="Plan a substitute for an absent teacher"
          description="Finds teachers of the same subject who are free in one period and not on leave."
        >
          <Form onSubmit={findSubstitutes} className="app-form">
            <div className="app-form-grid">
              <SelectField
                id="c7-subject-allocation"
                label="Absent teacher's subject allocation"
                required
                value={substituteAllocation}
                onChange={(e) => setSubstituteAllocation(e.target.value)}
              >
                <option value="">Choose an active allocation</option>
                {activeAllocations.map((a) => (
                  <option key={a.subjectAllocationId} value={a.subjectAllocationId}>
                    {a.label}
                  </option>
                ))}
              </SelectField>
              <TextField
                id="c7-substitute-date"
                label="Date"
                type="date"
                required
                value={substituteDate}
                onChange={(e) => setSubstituteDate(e.target.value)}
              />
              <SelectField
                id="c7-substitute-period"
                label="Period"
                value={substitutePeriod}
                onChange={(e) => setSubstitutePeriod(e.target.value)}
              >
                {PERIODS.map((p) => (
                  <option key={p} value={p}>
                    Period {p}
                  </option>
                ))}
              </SelectField>
            </div>
            <div className="app-inline-actions">
              <Button
                type="submit"
                busy={substituteLoading}
                disabled={substituteLoading || !substituteAllocation || !substituteDate}
              >
                Find available substitutes
              </Button>
            </div>
          </Form>
          {substituteResults.length > 0 && (
            <DataTable
              headers={[
                "Teacher",
                "Role",
                "Availability",
                ...(props.canAssignSubstitute ? ["Actions"] : []),
              ]}
            >
              {substituteResults.map((t) => (
                <tr key={t.staffProfileId}>
                  <td>{t.fullName}</td>
                  <td>{t.designation}</td>
                  <td>{t.availability}</td>
                  {props.canAssignSubstitute && (
                    <td>
                      <Button
                        type="button"
                        size="sm"
                        aria-label={"Assign " + t.fullName}
                        onClick={() =>
                          setAssignStart({
                            subjectAllocationId: substituteAllocation,
                            staffAssignmentId: t.staffAssignmentId,
                            date: substituteDate,
                          })
                        }
                      >
                        Assign
                      </Button>
                    </td>
                  )}
                </tr>
              ))}
            </DataTable>
          )}
          {assignStart && (
            <AssignSubstituteForm
              tenantId={tenantId}
              institutionId={institutionId}
              start={assignStart}
              onClose={() => setAssignStart(null)}
              onSaved={() => {
                setAssignStart(null);
                setSubstituteResults([]);
                setSubstituteSearched(false);
                props.onSubstituteAssigned?.();
              }}
            />
          )}
          {!substituteLoading && substituteResults.length === 0 && (
            <EmptyState
              title={
                substituteSearched ? "No available substitutes found" : "No substitute search yet"
              }
              icon="users"
              description={
                substituteSearched
                  ? "No same-subject teacher is free for this period after checking attendance, approved leave and workload."
                  : "Choose an allocated subject and period to check available teachers."
              }
            />
          )}
        </Panel>
      )}
      {confirmDialog}
    </div>
  );
  if (view !== "steps") return body;
  return (
    <Panel
      title="Automatic timetable draft"
      description="Two steps: say how many periods a week each subject gets, then make the timetable and publish it."
    >
      {body}
    </Panel>
  );
}
