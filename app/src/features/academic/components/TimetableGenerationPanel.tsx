import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import {
  Badge,
  Button,
  CheckboxField,
  DataTable,
  EmptyState,
  Modal,
  Notice,
  Panel,
  SelectField,
  SkeletonCard,
  TextField,
} from "../../../design-system/components";
import type { SectionItem } from "../../institution-admin/api/institutionService";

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
type Requirement = {
  requirement_id: string;
  subject_allocation_id: string;
  periods_per_week: number;
  max_per_day: number | null;
  needs_double_period: boolean;
  preferred_part_of_day: string;
  required_room_kind: string | null;
  subject_name: string;
  teacher_name: string;
  section_name: string | null;
  group_name: string | null;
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
  fullName: string;
  designation: string;
  availability: string;
};
type Report = {
  feasible?: boolean;
  summary?: string;
  feasibilityIssues?: Array<{ message: string }>;
  configurationIssues?: Array<{ message: string }>;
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

export function TimetableGenerationPanel(props: {
  tenantId: string;
  institutionId: string;
  academicSessionId: string;
  allocations: AllocationOption[];
  sections: SectionItem[];
  onRefresh: () => void;
}) {
  const { tenantId, institutionId, academicSessionId, allocations, sections, onRefresh } = props;
  const [loading, setLoading] = useState(false),
    [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [feedback, setFeedback] = useState("");
  const [overview, setOverview] = useState<OverviewRow[]>([]),
    [requirements, setRequirements] = useState<Requirement[]>([]),
    [availability, setAvailability] = useState<Availability[]>([]),
    [pins, setPins] = useState<Pin[]>([]),
    [teachers, setTeachers] = useState<TeacherOption[]>([]),
    [generationAllocations, setGenerationAllocations] = useState<AllocationOption[]>([]);
  const [allocationId, setAllocationId] = useState(""),
    [periods, setPeriods] = useState("4"),
    [maxPerDay, setMaxPerDay] = useState("2"),
    [doublePeriod, setDoublePeriod] = useState(false),
    [preferred, setPreferred] = useState("ANY"),
    [roomKind, setRoomKind] = useState("");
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
  const [validFrom, setValidFrom] = useState(localDate()),
    [validTo, setValidTo] = useState(""),
    [seed, setSeed] = useState("41027"),
    [scopeType, setScopeType] = useState("ALL"),
    [scopeId, setScopeId] = useState("");
  const [run, setRun] = useState<Run | null>(null),
    [confirmPublish, setConfirmPublish] = useState(false);
  const [currentStep, setCurrentStep] = useState(1);
  const [swapFirst, setSwapFirst] = useState(""),
    [swapSecond, setSwapSecond] = useState("");
  const [reviewMode, setReviewMode] = useState("SECTION"),
    [reviewFilter, setReviewFilter] = useState("");
  const [substituteAllocation, setSubstituteAllocation] = useState(""),
    [substituteDate, setSubstituteDate] = useState(localDate());
  const [substitutePeriod, setSubstitutePeriod] = useState("1"),
    [substituteResults, setSubstituteResults] = useState<Substitute[]>([]),
    [substituteLoading, setSubstituteLoading] = useState(false),
    [substituteSearched, setSubstituteSearched] = useState(false);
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
  const report = run ? reportValue(run.report_json) : null;
  const reviewOptions = useMemo(() => {
    const values = new Map<string, string>();
    for (const slot of run?.slots ?? []) {
      const id =
        reviewMode === "SECTION"
          ? (slot.section_id ?? slot.subject_group_id)
          : reviewMode === "TEACHER"
            ? slot.teacher_id
            : slot.room_id;
      const label =
        reviewMode === "SECTION"
          ? slot.target_name
          : reviewMode === "TEACHER"
            ? (slot.teacher_name ?? "Teacher")
            : (slot.room_name ?? "Room");
      if (id) values.set(id, label);
    }
    return Array.from(values.entries()).map(([value, label]) => ({ value, label }));
  }, [run, reviewMode]);
  const reviewSlots = useMemo(
    () =>
      (run?.slots ?? []).filter((slot) => {
        if (!reviewFilter) return true;
        const id =
          reviewMode === "SECTION"
            ? (slot.section_id ?? slot.subject_group_id)
            : reviewMode === "TEACHER"
              ? slot.teacher_id
              : slot.room_id;
        return id === reviewFilter;
      }),
    [run, reviewMode, reviewFilter],
  );

  const reload = useCallback(async () => {
    const [r, a, p, t, g, o] = await Promise.all([
      api.get<Requirement[]>(apiPath(tenantId) + "/requirements", {
        params: { institutionId, academicSessionId },
      }),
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
    setOverview(Array.isArray(o.data) ? o.data : []);
    setRequirements(r.data);
    setAvailability(a.data);
    setPins(p.data);
    setTeachers(t.data);
    setGenerationAllocations(g.data);
  }, [tenantId, institutionId, academicSessionId]);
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
  }, [reload]);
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

  async function saveRequirement(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError("");
    setFeedback("");
    try {
      await api.put(apiPath(tenantId) + "/requirements", {
        institutionId,
        academicSessionId,
        subjectAllocationId: allocationId,
        periodsPerWeek: Number(periods),
        maxPerDay: maxPerDay ? Number(maxPerDay) : null,
        needsDoublePeriod: doublePeriod,
        preferredPartOfDay: preferred,
        requiredRoomKind: roomKind || null,
      });
      await reload();
      setFeedback("Weekly subject requirement saved using the existing teacher allocation.");
    } catch (ex) {
      setError(err(ex, "Unable to save the weekly requirement."));
    } finally {
      setBusy(false);
    }
  }
  async function saveAvailability(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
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
      setFeedback(
        "Teacher availability saved. Approved leave and daily attendance are checked for substitute suggestions.",
      );
    } catch (ex) {
      setError(err(ex, "Unable to save teacher availability."));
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
    setBusy(true);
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
        label: pinLabel,
      });
      await reload();
      setFeedback("Fixed period saved for future drafts.");
    } catch (ex) {
      setError(err(ex, "Unable to save the fixed period."));
    } finally {
      setBusy(false);
    }
  }
  async function removePin(id: string) {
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
  async function generate(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError("");
    setFeedback("");
    setRun(null);
    try {
      const res = await api.post<Run>(apiPath(tenantId) + "/runs", {
        institutionId,
        academicSessionId,
        validFrom,
        validTo: validTo || null,
        seed: Number(seed),
        scopeType,
        scopeId: scopeType === "ALL" ? null : scopeId,
      });
      setRun(res.data);
      setFeedback("Draft generated. Existing published timetable periods have not been changed.");
      onRefresh();
      setCurrentStep(6);
    } catch (ex) {
      setError(err(ex, "Unable to generate the timetable draft."));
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
    setFeedback("");
    try {
      const res = await api.post<Run>(
        apiPath(tenantId) + "/runs/" + run.generation_run_id + "/publish",
        {},
        { params: { institutionId } },
      );
      setRun(res.data);
      setConfirmPublish(false);
      setFeedback(
        "The Admin-confirmed timetable is published. Previous published periods remain in history.",
      );
      onRefresh();
    } catch (ex) {
      setError(
        err(ex, "Unable to publish this draft. The published timetable has not been changed."),
      );
    } finally {
      setBusy(false);
    }
  }
  if (!institutionId || !academicSessionId) return null;
  return (
    <Panel
      title="Automatic timetable draft"
      description="Set weekly teaching demand, teacher availability and fixed periods. Generate a reproducible draft, review every unplaced period, then confirm publication."
    >
      {loading && (
        <div role="status" aria-busy="true">
          <span className="sr-only">Loading timetable generation setup…</span>
          <SkeletonCard />
        </div>
      )}
      {error && <Notice tone="danger">{error}</Notice>}
      {feedback && <Notice tone="info">{feedback}</Notice>}
      <div className="app-inline-actions" aria-label="Timetable setup progress">
        <strong>Step {currentStep} of 6</strong>
        <Button
          type="button"
          variant="secondary"
          disabled={currentStep === 1}
          onClick={() => setCurrentStep((step) => Math.max(1, step - 1))}
        >
          Back
        </Button>
        {currentStep < 6 && (
          <Button type="button" onClick={() => setCurrentStep((step) => Math.min(6, step + 1))}>
            Continue
          </Button>
        )}
      </div>
      {currentStep === 1 && (
        <Panel
          title="1. Weekly subject requirements"
          description="Use only active subject and teacher allocations already assigned to this institution."
        >
          <form onSubmit={saveRequirement} className="app-form">
            <div className="app-form-grid">
              <SelectField
                id="c7-allocation"
                label="Subject, class and assigned teacher"
                required
                value={allocationId}
                onChange={(e) => setAllocationId(e.target.value)}
              >
                <option value="">Choose an active allocation</option>
                {activeAllocations.map((a) => (
                  <option key={a.subjectAllocationId} value={a.subjectAllocationId}>
                    {a.label}
                  </option>
                ))}
              </SelectField>
              <TextField
                id="c7-periods-week"
                label="Periods per week"
                type="number"
                min="1"
                max="40"
                required
                value={periods}
                onChange={(e) => setPeriods(e.target.value)}
              />
              <TextField
                id="c7-max-day"
                label="Maximum periods per day"
                type="number"
                min="1"
                max="20"
                value={maxPerDay}
                onChange={(e) => setMaxPerDay(e.target.value)}
              />
              <SelectField
                id="c7-preferred"
                label="Preferred time"
                value={preferred}
                onChange={(e) => setPreferred(e.target.value)}
              >
                <option value="ANY">Any time</option>
                <option value="MORNING">Morning</option>
                <option value="AFTERNOON">Afternoon</option>
              </SelectField>
              <SelectField
                id="c7-room-kind"
                label="Required room (optional)"
                value={roomKind}
                onChange={(e) => setRoomKind(e.target.value)}
              >
                <option value="">No special room</option>
                <option value="CLASSROOM">Classroom</option>
                <option value="LAB">Laboratory</option>
                <option value="GROUND">Sports ground</option>
                <option value="HALL">Hall</option>
                <option value="OTHER">Other</option>
              </SelectField>
            </div>
            <CheckboxField
              id="c7-double"
              label="Keep periods together in double blocks where possible"
              checked={doublePeriod}
              onChange={(e) => setDoublePeriod(e.target.checked)}
            />
            <div className="app-inline-actions">
              <Button type="submit" busy={busy} disabled={busy || !allocationId}>
                Save weekly requirement
              </Button>
            </div>
          </form>
          <DataTable
            headers={[
              "Subject / teaching group",
              "Teacher",
              "Periods / week",
              "Daily maximum",
              "Pattern",
              "Room",
            ]}
            empty={requirements.length === 0}
            emptyMessage="No weekly requirements saved yet."
          >
            {requirements.map((r) => (
              <tr key={r.requirement_id}>
                <td>
                  <strong>{r.subject_name}</strong>
                  <br />
                  {r.section_name ?? r.group_name ?? "Class or elective group"}
                </td>
                <td>{r.teacher_name}</td>
                <td>{r.periods_per_week}</td>
                <td>{r.max_per_day ?? "No limit"}</td>
                <td>
                  {r.needs_double_period ? "Double blocks" : "Single periods"} ·{" "}
                  {r.preferred_part_of_day.toLowerCase()}
                </td>
                <td>{r.required_room_kind ?? "No special room"}</td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
      {currentStep === 2 && (
        <Panel
          title="2. Teacher availability"
          description="Filled in for you from the weekly off days, approved leave and the periods teachers already teach. Change a teacher only if the automatic result is wrong."
        >
          {overview.length > 0 &&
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
                    headers={["Teacher", ...days, "Limits", "Source"]}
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
                        <td>
                          <Badge tone={row.source === "SAVED" ? "info" : "neutral"}>
                            {row.source === "SAVED" ? "Saved by you" : "Automatic"}
                          </Badge>{" "}
                          <Button
                            type="button"
                            size="sm"
                            variant="tertiary"
                            onClick={() => setTeacherId(row.staff_profile_id)}
                          >
                            Change
                          </Button>
                        </td>
                      </tr>
                    ))}
                  </DataTable>
                </>
              );
            })()}
          <form onSubmit={saveAvailability} className="app-form">
            <SelectField
              id="c7-teacher"
              label="Assigned teacher"
              required
              value={teacherId}
              onChange={(e) => setTeacherId(e.target.value)}
            >
              <option value="">Choose an assigned teacher</option>
              {teacherOptions.map((t) => (
                <option key={t.staff_profile_id} value={t.staff_profile_id}>
                  {t.full_name} · {t.designation}
                </option>
              ))}
            </SelectField>
            {teacherId && (
              <>
                <div className="app-form-grid">
                  <TextField
                    id="c7-max-daily"
                    label="Maximum periods per day"
                    type="number"
                    min="1"
                    max="20"
                    value={maxDaily}
                    onChange={(e) => setMaxDaily(e.target.value)}
                  />
                  <TextField
                    id="c7-max-weekly"
                    label="Maximum periods per week"
                    type="number"
                    min="1"
                    max="140"
                    value={maxWeekly}
                    onChange={(e) => setMaxWeekly(e.target.value)}
                  />
                </div>
                <div className="app-form-grid">
                  {DAYS.map((name, i) => (
                    <CheckboxField
                      key={name}
                      id={"c7-working-" + (i + 1)}
                      label={name}
                      checked={workingDays.includes(i + 1)}
                      onChange={(e) =>
                        setWorkingDays((rows) =>
                          e.target.checked ? [...rows, i + 1] : rows.filter((day) => day !== i + 1),
                        )
                      }
                    />
                  ))}
                </div>
                <div className="app-form-grid">
                  <SelectField
                    id="c7-unavailable-day"
                    label="Unavailable day"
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
                    label="Unavailable period"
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
                    Add unavailable period
                  </Button>
                </div>
                {unavailable.length > 0 && (
                  <p>
                    Unavailable:{" "}
                    {unavailable
                      .map((p) => DAYS[p.dayOfWeek - 1] + " period " + p.periodNo)
                      .join(", ")}
                  </p>
                )}
                <div className="app-inline-actions">
                  <Button type="submit" busy={busy} disabled={busy || workingDays.length === 0}>
                    Save teacher availability
                  </Button>
                </div>
              </>
            )}
          </form>
        </Panel>
      )}
      {currentStep === 3 && (
        <Panel
          title="3. Fixed periods and blocked time"
          description="Pin an allocated lesson or block a class period for assembly, sports or another fixed event."
        >
          <form onSubmit={addPin} className="app-form">
            <div className="app-form-grid">
              <SelectField
                id="c7-pin-target-type"
                label="Teaching group type"
                value={pinTargetType}
                onChange={(e) => {
                  setPinTargetType(e.target.value);
                  setPinTargetId("");
                  setPinAllocation("");
                }}
              >
                <option value="SECTION">Class or section</option>
                <option value="GROUP">Elective group</option>
              </SelectField>
              <SelectField
                id="c7-pin-section"
                label={pinTargetType === "SECTION" ? "Class / section" : "Elective group"}
                required
                value={pinTargetId}
                onChange={(e) => setPinTargetId(e.target.value)}
              >
                <option value="">Choose a teaching group</option>
                {pinTargets.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.label}
                  </option>
                ))}
              </SelectField>
              <SelectField
                id="c7-pin-allocation"
                label="Pin a lesson (optional)"
                value={pinAllocation}
                onChange={(e) => setPinAllocation(e.target.value)}
              >
                <option value="">Block this period for a fixed event</option>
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
              <TextField
                id="c7-pin-label"
                label="Reason / event"
                required
                value={pinLabel}
                onChange={(e) => setPinLabel(e.target.value)}
              />
            </div>
            <div className="app-inline-actions">
              <Button type="submit" busy={busy} disabled={busy || !pinTargetId}>
                Save fixed period
              </Button>
            </div>
          </form>
          <DataTable
            headers={["Class", "Day", "Period", "Fixed item", "Action"]}
            empty={pins.length === 0}
            emptyMessage="No fixed periods saved."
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
      {currentStep === 4 && (
        <Panel
          title="4. Substitute planning"
          description="Suggestions use existing same-subject allocations, C5 approved leave, C13 daily attendance, teacher availability and current timetable load."
        >
          <form onSubmit={findSubstitutes} className="app-form">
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
          </form>
          {substituteResults.length > 0 && (
            <DataTable headers={["Teacher", "Role", "Availability"]}>
              {substituteResults.map((t) => (
                <tr key={t.staffProfileId}>
                  <td>{t.fullName}</td>
                  <td>{t.designation}</td>
                  <td>{t.availability}</td>
                </tr>
              ))}
            </DataTable>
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

      {currentStep === 5 && (
        <Panel
          title="5. Generate a draft"
          description="Choose the timetable dates, a fixed seed and the section or teacher scope. Generation never changes the published timetable."
        >
          <form onSubmit={generate} className="app-form">
            <div className="app-form-grid">
              <TextField
                id="c7-valid-from"
                label="Timetable starts"
                type="date"
                required
                value={validFrom}
                onChange={(e) => setValidFrom(e.target.value)}
              />
              <TextField
                id="c7-valid-to"
                label="Timetable ends (optional)"
                type="date"
                min={validFrom}
                value={validTo}
                onChange={(e) => setValidTo(e.target.value)}
              />
              <TextField
                id="c7-seed"
                label="Generation seed"
                type="number"
                min="-9007199254740991"
                max="9007199254740991"
                step="1"
                required
                value={seed}
                onChange={(e) => setSeed(e.target.value)}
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
                <option value="ALL">All timetables in my authorised scope</option>
                <option value="SECTION">One class / section</option>
                <option value="TEACHER">One teacher</option>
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
            <div className="app-inline-actions">
              <Button
                type="submit"
                busy={busy}
                disabled={busy || !validFrom || !seed || (scopeType !== "ALL" && !scopeId)}
              >
                Generate draft timetable
              </Button>
            </div>
          </form>
        </Panel>
      )}
      {currentStep === 6 && (
        <Panel
          title="6. Review, adjust and publish"
          description="Review the generated periods by class, teacher or room in the timetable grid above. Resolve every unplaced period, then publish only after explicit Admin confirmation."
        >
          {run && report ? (
            <>
              <Notice tone="info">
                {report.summary ?? "Draft generated. Review its placement report."}
              </Notice>
              <div className="app-inline-actions">
                <strong>{run.placed_period_count} periods placed</strong>
                <strong>{run.unplaced_period_count} unplaced</strong>
                <span>Seed: {run.seed}</span>
              </div>
              {report.feasibilityIssues?.map((x, i) => (
                <Notice key={"f" + i} tone="warning">
                  {x.message}
                </Notice>
              ))}
              {report.configurationIssues?.map((x, i) => (
                <Notice key={"c" + i} tone="warning">
                  {x.message}
                </Notice>
              ))}
              <Panel
                title="Draft timetable views"
                description="Inspect the same draft by class or elective group, assigned teacher, or room. You can also use the weekly grid above."
              >
                <div className="app-form-grid">
                  <SelectField
                    id="c7-review-mode"
                    label="View by"
                    value={reviewMode}
                    onChange={(e) => {
                      setReviewMode(e.target.value);
                      setReviewFilter("");
                    }}
                  >
                    <option value="SECTION">Class / section</option>
                    <option value="TEACHER">Teacher</option>
                    <option value="ROOM">Room</option>
                  </SelectField>
                  <SelectField
                    id="c7-review-filter"
                    label={
                      reviewMode === "SECTION"
                        ? "Class / section"
                        : reviewMode === "TEACHER"
                          ? "Teacher"
                          : "Room"
                    }
                    value={reviewFilter}
                    onChange={(e) => setReviewFilter(e.target.value)}
                  >
                    <option value="">
                      All{" "}
                      {reviewMode === "SECTION"
                        ? "classes"
                        : reviewMode === "TEACHER"
                          ? "teachers"
                          : "rooms"}
                    </option>
                    {reviewOptions.map((option) => (
                      <option key={option.value} value={option.value}>
                        {option.label}
                      </option>
                    ))}
                  </SelectField>
                </div>
                <DataTable
                  headers={[
                    "Subject",
                    "Class / group",
                    "Teacher",
                    "Room",
                    "Day",
                    "Period",
                    "Status",
                  ]}
                  empty={reviewSlots.length === 0}
                  emptyMessage="No draft periods match this view."
                >
                  {reviewSlots.map((slot) => (
                    <tr key={slot.timetable_slot_id}>
                      <td>{slot.subject_name ?? "Subject"}</td>
                      <td>{slot.target_name}</td>
                      <td>{slot.teacher_name ?? "Teacher"}</td>
                      <td>{slot.room_name}</td>
                      <td>{DAYS[slot.day_of_week - 1]}</td>
                      <td>
                        {slot.period_no} · {slot.start_time.slice(0, 5)}–{slot.end_time.slice(0, 5)}
                      </td>
                      <td>{slot.status}</td>
                    </tr>
                  ))}
                </DataTable>
              </Panel>
              <DataTable
                headers={["Subject", "Period", "Reason it could not be placed"]}
                empty={(report.unplaced ?? []).length === 0}
                emptyMessage="Every required period has been placed. Review the DRAFT periods in the weekly timetable above."
              >
                {(report.unplaced ?? []).map((x, i) => (
                  <tr key={i}>
                    <td>{x.subjectName}</td>
                    <td>{x.periodOrdinal}</td>
                    <td>{x.reason}</td>
                  </tr>
                ))}
              </DataTable>
              <Panel
                title="Manual period swap"
                description="Choose two periods from this draft. The system checks teacher, class, room, availability, bell schedule and fixed-period conflicts before saving the swap."
              >
                <form onSubmit={swapPeriods} className="app-form">
                  <div className="app-form-grid">
                    <SelectField
                      id="c7-swap-first"
                      label="First period"
                      required
                      value={swapFirst}
                      onChange={(e) => setSwapFirst(e.target.value)}
                    >
                      <option value="">Choose a period</option>
                      {(run.slots ?? [])
                        .filter((s) => s.status === "DRAFT")
                        .map((s) => (
                          <option key={s.timetable_slot_id} value={s.timetable_slot_id}>
                            {(s.subject_name ?? "Subject") +
                              " · " +
                              s.target_name +
                              " · " +
                              (s.teacher_name ?? "Teacher") +
                              " · " +
                              DAYS[s.day_of_week - 1] +
                              " P" +
                              s.period_no +
                              " · " +
                              s.start_time.slice(0, 5) +
                              "–" +
                              s.end_time.slice(0, 5)}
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
                      {(run.slots ?? [])
                        .filter((s) => s.status === "DRAFT" && s.timetable_slot_id !== swapFirst)
                        .map((s) => (
                          <option key={s.timetable_slot_id} value={s.timetable_slot_id}>
                            {(s.subject_name ?? "Subject") +
                              " · " +
                              s.target_name +
                              " · " +
                              (s.teacher_name ?? "Teacher") +
                              " · " +
                              DAYS[s.day_of_week - 1] +
                              " P" +
                              s.period_no +
                              " · " +
                              s.start_time.slice(0, 5) +
                              "–" +
                              s.end_time.slice(0, 5)}
                          </option>
                        ))}
                    </SelectField>
                  </div>
                  <div className="app-inline-actions">
                    <Button
                      type="submit"
                      variant="secondary"
                      busy={busy}
                      disabled={
                        busy ||
                        !swapFirst ||
                        !swapSecond ||
                        swapFirst === swapSecond ||
                        run.status !== "DRAFT"
                      }
                    >
                      Swap draft periods
                    </Button>
                  </div>
                </form>
              </Panel>
              <div className="app-inline-actions">
                <Button variant="secondary" onClick={onRefresh}>
                  Refresh timetable views
                </Button>
                <Button
                  onClick={() => setConfirmPublish(true)}
                  disabled={
                    busy ||
                    !report.feasible ||
                    run.unplaced_period_count > 0 ||
                    run.status !== "DRAFT"
                  }
                >
                  Confirm and publish timetable
                </Button>
              </div>
            </>
          ) : (
            <EmptyState
              title="No generated draft yet"
              icon="calendar"
              description="Save weekly requirements and teacher availability, then generate a draft to review placed and unplaced periods."
            />
          )}
        </Panel>
      )}
      <Modal
        isOpen={confirmPublish}
        onClose={() => setConfirmPublish(false)}
        kicker="ADMIN CONFIRMATION"
        title="Publish this timetable?"
        titleId="c7-confirm-publish"
        size="md"
        description="Only the selected replacement scope will be superseded. Other classes and teachers remain unchanged."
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
    </Panel>
  );
}
