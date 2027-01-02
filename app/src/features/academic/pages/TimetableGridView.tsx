import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent, DragEvent } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import {
  Form,
  Badge,
  Button,
  CheckboxField,
  ConfirmDialog,
  DataTable,
  Drawer,
  EmptyState,
  Modal,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
  StatusBadge,
  Tabs,
  TextField,
  useConfirm,
} from "../../../design-system/components";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { staffService } from "../../institution-admin/api/staffService";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import {
  institutionService,
  type InstitutionItem,
  type AcademicSessionItem,
  type SchoolClassItem,
  type SectionItem,
  type PeriodStructureItem,
  type WeeklyOffRuleItem,
} from "../../institution-admin/api/institutionService";
import {
  bellFor,
  bellRows,
  closedReason,
  dayPattern,
  visibleDays,
  type GridRow,
} from "../lib/timetableDayPattern";
import { sectionYearLabel } from "../lib/sectionYearLabel";
import {
  academicService,
  type SubjectAllocationItem,
} from "../../institution-admin/api/academicService";
import { TimetableGenerationPanel } from "../components/TimetableGenerationPanel";
import { SubstitutesPanel } from "../components/SubstitutesPanel";
import { JoinClassButton } from "../components/JoinClassButton";
import { OnlinePeriodSettings } from "../components/OnlinePeriodSettings";
import { WeeklyPeriodsGrid } from "../components/WeeklyPeriodsGrid";
import { appliesOn, localToday, nextWeekday, startInside } from "../components/timetableDates";
import { TimetableProblems, type TimetableProblem } from "../components/TimetableProblems";

type Slot = {
  timetable_slot_id: string;
  section_id: string | null;
  subject_group_id: string | null;
  subject_allocation_id: string;
  course_offering_id: string;
  teacher_id: string | null;
  teacher_name?: string;
  room_id: string | null;
  room_number?: string;
  day_of_week: number;
  period_no: number;
  start_time: string;
  end_time: string;
  is_online: boolean;
  status: string;
  valid_from: string;
  valid_to: string | null;
  /** Set when the period came from "Make timetable" (or an edit copy); such periods publish only all together. */
  generation_run_id?: string | null;
  /** Online and published: this person may join the class (teacher, today's substitute, student, builder). */
  can_join?: boolean;
};
const ROOM_TYPE_LABEL: Record<string, string> = {
  CLASSROOM: "Classroom",
  LECTURE_HALL: "Classroom",
  LAB: "Lab",
  HALL: "Hall",
  AUDITORIUM: "Auditorium",
  GROUND: "Ground",
  OTHER: "Other",
};
const DAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];
/** "09:00" -> "10:00": the default length of a period when the school has no bell schedule. */
function plusHourOf(time: string) {
  const total = Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5)) + 60;
  return (
    String(Math.min(23, Math.floor(total / 60))).padStart(2, "0") +
    ":" +
    String(total % 60).padStart(2, "0")
  );
}

export default function TimetableGridView() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const { canAny } = useTenantAccess();
  const canBuild = canAny(["TIMETABLE_BUILD"]);
  const canAssignSubstitute = canAny(["SUBSTITUTE_ASSIGN"]);
  const canSetOnline = canAny(["ONLINE_PERIOD_SET"]);
  const canListAllocations = canAny(["SUBJECT_ALLOCATE"]);
  const canManageStructure = canAny(["STRUCTURE_MANAGE"]);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const navigate = useNavigate();
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [schoolClasses, setSchoolClasses] = useState<SchoolClassItem[]>([]);
  const [allocations, setAllocations] = useState<SubjectAllocationItem[]>([]);
  const [rooms, setRooms] = useState<
    Array<{
      room_id: string;
      room_number: string;
      building?: string;
      capacity?: number;
      room_type?: string;
    }>
  >([]);
  const [optionsLoading, setOptionsLoading] = useState(false);
  const [slotsLoading, setSlotsLoading] = useState(false);
  const [optionsError, setOptionsError] = useState("");
  const [institutionId, setInstitutionId] = useState("");
  const [sessionId, setSessionId] = useState("");
  const [sectionId, setSectionId] = useState("");
  const [viewMode, setViewMode] = useState<"SECTION" | "TEACHER" | "ROOM">("SECTION");
  const [teacherFilter, setTeacherFilter] = useState("");
  const [roomFilter, setRoomFilter] = useState("");
  const [dateFilter, setDateFilter] = useState("");
  const [dayFilter, setDayFilter] = useState("");
  const [subjectAllocationId, setSubjectAllocationId] = useState("");
  const [periodNo, setPeriodNo] = useState("1");
  const [slots, setSlots] = useState<Slot[]>([]);
  const [laterCount, setLaterCount] = useState(0);
  const [conflictSlots, setConflictSlots] = useState<Slot[]>([]);
  const [roomId, setRoomId] = useState("");
  const [day, setDay] = useState("1");
  const [start, setStart] = useState("09:00");
  const [end, setEnd] = useState("10:00");
  const [validFrom, setValidFrom] = useState(localToday());
  const [validTo, setValidTo] = useState("");
  const [roomNumber, setRoomNumber] = useState("");
  const [roomCapacity, setRoomCapacity] = useState("40");
  const [roomType, setRoomType] = useState("LECTURE_HALL");
  const [isOnline, setIsOnline] = useState(false);
  const [meetingUrl, setMeetingUrl] = useState("");
  const [meetingProvider, setMeetingProvider] = useState("ZOOM");
  const [occurrenceDate, setOccurrenceDate] = useState(localToday());
  const [tokenExpiry, setTokenExpiry] = useState(() => localToday() + "T23:59");
  // The link of a new period is for its first class, and the code works until the end of that day.
  const today = localToday();
  const firstClass = nextWeekday(Number(day), validFrom > today ? validFrom : today);
  useEffect(() => {
    setOccurrenceDate(firstClass);
    setTokenExpiry(firstClass + "T23:59");
  }, [firstClass]);
  const [dragged, setDragged] = useState<Slot | null>(null);
  const [toast, setToast] = useState("");
  const [feedback, setFeedback] = useState("");
  // The result of something just done; the number makes the same sentence show again.
  const [done, setDone] = useState({ text: "", n: 0 });
  const showDone = (text: string) => setDone((value) => ({ text, n: value.n + 1 }));
  const { confirm, dialog: confirmDialog } = useConfirm();
  // Unsaved weekly periods (step 1) are lost when the step changes, so the change asks first.
  const [weeklyDirty, setWeeklyDirty] = useState(false);
  const [busy, setBusy] = useState(false);
  const [studentAccessToken, setStudentAccessToken] = useState("");
  const [accessUrl, setAccessUrl] = useState("");
  const selectedInstitution = institutions.find((item) => item.institutionId === institutionId);
  const overlaps = (slot: Slot) =>
    slot.day_of_week === Number(day) &&
    (!validTo || validTo >= slot.valid_from) &&
    (!slot.valid_to || slot.valid_to >= validFrom) &&
    start + ":00" < slot.end_time &&
    end + ":00" > slot.start_time;
  const allocationConflict = (allocation: SubjectAllocationItem) => {
    const sameClass = conflictSlots.find(
      (slot) =>
        slot.subject_allocation_id === allocation.subjectAllocationId &&
        (allocation.sectionId
          ? slot.section_id === allocation.sectionId
          : slot.subject_group_id === allocation.subjectGroupId) &&
        overlaps(slot),
    );
    return sameClass
      ? {
          slot: sameClass,
          reason:
            "already in this class at " +
            sameClass.start_time.slice(0, 5) +
            (sameClass.status === "PUBLISHED" ? " (published)" : " (draft)"),
        }
      : null;
  };
  const roomConflict = (room: string) => {
    const occupied = conflictSlots.find((slot) => slot.room_id === room && overlaps(slot));
    return occupied
      ? {
          slot: occupied,
          reason:
            "Room already allocated " +
            occupied.start_time.slice(0, 5) +
            "–" +
            occupied.end_time.slice(0, 5),
        }
      : null;
  };

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    setOptionsLoading(true);
    setOptionsError("");
    institutionService
      .listInstitutions(tenantId)
      .then(async (response) => {
        if (!active) return;
        const available = response.items.filter((item) => item.status === "ACTIVE");
        setInstitutions(available);
        // Functional update: pick the only institution unless one is already chosen, without re-running this load.
        if (available.length === 1) setInstitutionId((current) => current || available[0].institutionId);
      })
      .catch((error) => {
        if (active) setOptionsError(getApiErrorMessage(error));
      })
      .finally(() => {
        if (active) setOptionsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId]);
  useEffect(() => {
    if (!tenantId || !institutionId) return;
    let active = true;
    setOptionsLoading(true);
    setOptionsError("");
    Promise.all([
      canManageStructure
        ? institutionService.listAcademicSessions(tenantId, institutionId)
        : canBuild
          ? api
              .get<AcademicSessionItem[]>(
                "/api/tenants/" + tenantId + "/academic/timetable/generation/sessions",
                { params: { institutionId } },
              )
              .then((res) => res.data)
          : Promise.resolve([] as AcademicSessionItem[]),
      canManageStructure
        ? institutionService.listSections(tenantId, institutionId)
        : institutionService
            .timetableLabels(tenantId, institutionId)
            .then((l) => l?.sections ?? ([] as SectionItem[])),
      api
        .get<typeof rooms>("/api/tenants/" + tenantId + "/timetable/rooms", {
          params: { institutionId },
        })
        .then((res) => res.data),
      canListAllocations
        ? academicService.listSubjectAllocations(tenantId, institutionId)
        : Promise.resolve([] as SubjectAllocationItem[]),
    ])
      .then(([sessionRows, sectionRows, roomRows, allocationRows]) => {
        if (!active) return;
        setSessions(sessionRows);
        setSections(sectionRows);
        setRooms(roomRows);
        setAllocations(allocationRows);
        if (sessionRows.length === 1) setSessionId((current) => current || sessionRows[0].academicSessionId);
        if (sectionRows.length === 1) setSectionId((current) => current || sectionRows[0].sectionId);
      })
      .catch((error) => {
        if (active) setOptionsError(getApiErrorMessage(error));
      })
      .finally(() => {
        if (active) setOptionsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, canListAllocations, canManageStructure, canBuild]);
  useEffect(() => {
    if (!tenantId || !institutionId) {
      setConflictSlots([]);
      return;
    }
    let active = true;
    api
      .get<Slot[]>("/api/tenants/" + tenantId + "/academic/timetable/slots", {
        params: { institutionId, academicSessionId: sessionId || undefined },
      })
      .then((res) => {
        if (active) setConflictSlots(res.data);
      })
      .catch(() => {
        if (active) setConflictSlots([]);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, sessionId]);
  const load = useCallback(async () => {
    if (!tenantId || !institutionId) {
      setSlots([]);
      return;
    }
    setSlotsLoading(true);
    try {
      const res = await api.get<Slot[]>("/api/tenants/" + tenantId + "/academic/timetable/slots", {
        params: {
          institutionId,
          sectionId: viewMode === "SECTION" ? sectionId || undefined : undefined,
          teacherId: viewMode === "TEACHER" ? teacherFilter || undefined : undefined,
          roomId: viewMode === "ROOM" ? roomFilter || undefined : undefined,
          academicSessionId: sessionId || undefined,
          date: dateFilter || undefined,
          dayOfWeek: dayFilter || undefined,
        },
      });
      // With no date picked, show only what applies today: an ended period and the one that
      // replaced it must never both appear as lessons. Later changes are counted, not shown.
      const all = Array.isArray(res.data) ? res.data : [];
      if (dateFilter) {
        setSlots(all);
        setLaterCount(0);
      } else {
        // "Today" inside the chosen school year: a year that has not started yet shows its first
        // day, a finished year its last day, so published periods never disappear.
        const year = sessions.find((item) => item.academicSessionId === sessionId);
        const today = startInside(localToday(), year?.startDate ?? "", year?.endDate ?? "");
        if (!year) {
          // No school year chosen: only hide periods that have already ended.
          setSlots(all.filter((slot) => !slot.valid_to || slot.valid_to.slice(0, 10) >= today));
          setLaterCount(0);
        } else {
          setSlots(all.filter((slot) => appliesOn(slot, today)));
          setLaterCount(
            all.filter(
              (slot) => slot.status !== "DRAFT" && (slot.valid_from ?? "").slice(0, 10) > today,
            ).length,
          );
        }
      }
      setFeedback("");
    } catch (e) {
      setToast(getApiErrorMessage(e));
    } finally {
      setSlotsLoading(false);
    }
  }, [
    tenantId,
    institutionId,
    sectionId,
    sessionId,
    viewMode,
    teacherFilter,
    roomFilter,
    dateFilter,
    dayFilter,
    sessions,
  ]);
  useEffect(() => {
    void load();
  }, [load]);

  async function createSlot(event: FormEvent) {
    event.preventDefault();
    if (!tenantId) return;
    setBusy(true);
    setToast("");
    setFeedback("");
    let done = "Draft timetable slot created.";
    try {
      const allocation = allocations.find(
        (item) => item.subjectAllocationId === subjectAllocationId,
      );
      if (!allocation)
        throw new Error("Choose an active subject allocation before creating a period.");
      const response = await api.post("/api/tenants/" + tenantId + "/timetable/slots", {
        institutionId,
        sectionId: allocation.sectionId ?? null,
        subjectGroupId: allocation.subjectGroupId ?? null,
        subjectAllocationId,
        periodNo: Number(periodNo),
        dayOfWeek: Number(day),
        startTime: start + ":00",
        endTime: end + ":00",
        roomId: roomId || null,
        isOnline,
        validFrom,
        validTo: validTo || null,
      });
      const created = response.data as Slot;
      const conflicts = slots.filter(
        (slot) =>
          slot.timetable_slot_id !== created.timetable_slot_id &&
          slot.day_of_week === created.day_of_week &&
          (!created.valid_to || created.valid_to >= slot.valid_from) &&
          (!slot.valid_to || slot.valid_to >= created.valid_from) &&
          created.start_time < slot.end_time &&
          created.end_time > slot.start_time &&
          ((created.teacher_id && created.teacher_id === slot.teacher_id) ||
            (created.room_id && created.room_id === slot.room_id)),
      );
      if (conflicts.length)
        setToast(
          "Saved with a clash warning: a teacher or room is already scheduled during this period. Review before publishing.",
        );
      if (isOnline && meetingUrl) {
        // FE-ERROR-004: the slot already exists here, so a meeting-link failure must not read as "slot not created".
        try {
          const meeting = await api.post(
            "/api/tenants/" +
              tenantId +
              "/timetable/slots/" +
              response.data.timetable_slot_id +
              "/meeting-link",
            {
              institutionId,
              occurrenceDate,
              provider: meetingProvider,
              joinUrl: meetingUrl,
              externalMeetingId: null,
              tokenExpiresAt: new Date(tokenExpiry).toISOString(),
            },
          );
          done =
            "Draft timetable slot created. Give the students this code, it is shown only now: " +
            meeting.data.accessToken;
        } catch {
          done =
            "Draft timetable slot created, but the online meeting link could not be saved. Open the period and add the meeting link again.";
        }
      }
      setPeriodOpen(false);
      await load();
      // After the reload, which clears the message: the code above is never shown again.
      setFeedback(done);
    } catch (e) {
      const failure = e as { response?: { data?: { code?: string; message?: string } } };
      const code = failure.response?.data?.code ?? "";
      setToast(
        code.includes("TEACHER_DOUBLE_BOOKED")
          ? "Teacher is already scheduled. The current database constraint blocks this save."
          : code.includes("ROOM_OCCUPIED")
            ? "Room is already booked. The current database constraint blocks this save."
            : (failure.response?.data?.message ?? getApiErrorMessage(e)),
      );
    } finally {
      setBusy(false);
    }
  }
  async function publishSlot(slot: Slot) {
    if (!tenantId) return;
    const ok = await confirm({
      title: "Publish this period?",
      message: "Students and teachers will see it.",
      confirmLabel: "Publish",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setFeedback("");
    setToast("");
    try {
      await api.post(
        "/api/tenants/" + tenantId + "/timetable/slots/" + slot.timetable_slot_id + "/publish",
        {},
        { params: { institutionId } },
      );
      showDone("Period published.");
      await load();
    } catch (e) {
      const code = (e as { response?: { data?: { code?: string } } }).response?.data?.code ?? "";
      if (code === "TIMETABLE_PUBLISH_WHOLE_DRAFT") {
        // The page was showing an old view: refresh it and take the user to the right place.
        setToast(
          "This period is part of the timetable that was made automatically, so it is published " +
            "with the whole timetable. Use Publish timetable under Make the timetable (opened below).",
        );
        await load();
        openMakeTimetable();
      } else setToast(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }
  async function accessMeeting(event: FormEvent) {
    event.preventDefault();
    if (!tenantId) return;
    setBusy(true);
    setFeedback("");
    setAccessUrl("");
    try {
      const response = await api.post(
        "/api/tenants/" + tenantId + "/timetable/meeting-link-access",
        { accessToken: studentAccessToken },
      );
      setAccessUrl(response.data.meetingUrl);
      showDone("Online meeting access verified.");
    } catch (e) {
      setToast(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }
  async function allocateTeacher(event: FormEvent) {
    event.preventDefault();
    if (!tenantId || !institutionId) return;
    setBusy(true);
    setFeedback("");
    try {
      await academicService.allocateSubject(tenantId, {
        institutionId,
        courseOfferingId: allocOffering,
        sectionId: allocSection || undefined,
        staffAssignmentId: allocTeacher,
      });
      setAllocations(await academicService.listSubjectAllocations(tenantId, institutionId));
      setAllocOffering("");
      setAllocSection("");
      setAllocTeacher("");
      showDone(
        "The teacher was allocated to the subject. You can now choose it when you add a period.",
      );
    } catch (e) {
      setToast(getApiErrorMessage(e) + " Check the subject, class and teacher, then try again.");
    } finally {
      setBusy(false);
    }
  }
  async function createRoom(event: FormEvent) {
    event.preventDefault();
    if (!tenantId) return;
    setBusy(true);
    setFeedback("");
    try {
      const res = await api.post("/api/tenants/" + tenantId + "/timetable/rooms", {
        institutionId,
        roomNumber,
        capacity: Number(roomCapacity),
        roomType,
      });
      setRoomId(res.data.room_id ?? res.data.roomId);
      setRooms(
        await api
          .get<typeof rooms>("/api/tenants/" + tenantId + "/timetable/rooms", {
            params: { institutionId },
          })
          .then((r) => r.data),
      );
      setRoomNumber("");
      setFeedback(
        "The room was added to this institution and is available for timetable selection. Review the room name and capacity before assigning it; contact your institution Admin or EDU 360 support if details need correction.",
      );
    } catch (e) {
      setToast(
        getApiErrorMessage(e) +
          " Next, check that you have structure-management access and try again. Contact your institution Admin or EDU 360 support if access is missing.",
      );
    } finally {
      setBusy(false);
    }
  }
  function dropOn(
    dayOfWeek: number,
    time: string,
    event: DragEvent<HTMLElement>,
    periodNumber?: number,
  ) {
    event.preventDefault();
    if (dragged) moveSlot(dragged, dayOfWeek, time, periodNumber);
    setDragged(null);
  }
  /** Moves a draft period to another day or time. Used by drag-and-drop and by the Move control. With a bell schedule
   *  the row it lands on gives the new period number, so the half-day check on the server sees the right period. */
  function moveSlot(moving: Slot, dayOfWeek: number, time: string, periodNumber?: number) {
    if (!tenantId || moving.status !== "DRAFT") return;
    const startAt = time + ":00";
    const old = moving.start_time.slice(0, 5).split(":").map(Number);
    const duration =
      Number(moving.end_time.slice(0, 2)) * 60 +
      Number(moving.end_time.slice(3, 5)) -
      (old[0] * 60 + old[1]);
    const endMinutes = Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5)) + duration;
    const newEnd =
      String(Math.floor(endMinutes / 60)).padStart(2, "0") +
      ":" +
      String(endMinutes % 60).padStart(2, "0") +
      ":00";
    // The server refuses a period that puts a class, teacher or room in two places at once and says who has
    // that time and what to do, so its message is shown as it is.
    void api
      .put("/api/tenants/" + tenantId + "/timetable/slots/" + moving.timetable_slot_id, {
        institutionId,
        dayOfWeek,
        periodNo: periodNumber && periodNumber > 0 ? periodNumber : moving.period_no,
        startTime: startAt,
        endTime: newEnd,
        roomId: moving.room_id,
      })
      .then(() => {
        setToast("");
        showDone("Moved to " + DAYS[dayOfWeek - 1] + ".");
        void load();
      })
      .catch((e: unknown) => {
        const failure = e as { response?: { data?: { code?: string; message?: string } } };
        const code = failure.response?.data?.code ?? "";
        setFeedback("");
        // The class already has a lesson there: if both lessons are in the same draft, offer to swap them.
        const occupant = slots.find(
          (item) =>
            item.timetable_slot_id !== moving.timetable_slot_id &&
            item.day_of_week === dayOfWeek &&
            item.start_time === startAt &&
            item.status === "DRAFT" &&
            Boolean(moving.generation_run_id) &&
            item.generation_run_id === moving.generation_run_id &&
            ((moving.section_id && item.section_id === moving.section_id) ||
              (moving.subject_group_id && item.subject_group_id === moving.subject_group_id)),
        );
        setSwapOffer(
          code.includes("CLASS_BUSY") && occupant ? { first: moving, second: occupant } : null,
        );
        setToast(
          code.includes("TEACHER_DOUBLE_BOOKED")
            ? "Not moved: this teacher is already teaching another class at that time. Choose another day or period."
            : code.includes("ROOM_OCCUPIED")
              ? "Not moved: that room is already in use at that time. Choose another day, period or room."
              : (failure.response?.data?.message ?? getApiErrorMessage(e)),
        );
      });
  }
  const byCell = useMemo(() => {
    const map = new Map<string, Slot[]>();
    slots.forEach((slot) => {
      const key = slot.day_of_week + "-" + slot.start_time.slice(0, 5);
      map.set(key, [...(map.get(key) ?? []), slot]);
    });
    return map;
  }, [slots]);

  // ---- labels: show names, never ID fragments (best effort: a role without the lookup rights just sees plain words)
  const [subjectByOffering, setSubjectByOffering] = useState<Map<string, string>>(new Map());
  const [teacherByAssignment, setTeacherByAssignment] = useState<Map<string, string>>(new Map());
  const [offeringOptions, setOfferingOptions] = useState<Array<{ id: string; label: string }>>([]);
  const [teacherOptions, setTeacherOptions] = useState<Array<{ id: string; label: string }>>([]);
  const [allocOffering, setAllocOffering] = useState("");
  const [allocSection, setAllocSection] = useState("");
  const [allocTeacher, setAllocTeacher] = useState("");
  useEffect(() => {
    if (!tenantId || !institutionId) {
      setSubjectByOffering(new Map());
      setTeacherByAssignment(new Map());
      setOfferingOptions([]);
      setTeacherOptions([]);
      return;
    }
    let active = true;
    // Names for every period on the grid come from the read-only labels list; the normal lists are the fallback.
    const labels = institutionService.timetableLabels(tenantId, institutionId);
    void Promise.allSettled([
      labels.then((l) => l?.subjects ?? institutionService.listSubjects(tenantId, institutionId)),
      labels.then((l) => l?.courseOfferings ?? institutionService.listCourseOfferings(tenantId, institutionId)),
      staffService.teacherLookup(tenantId, institutionId, "SUBJECT_ALLOCATE"),
      labels.then((l) => l?.classes ?? institutionService.listSchoolClasses(tenantId, institutionId)),
    ]).then(([subjectsResult, offeringsResult, teachersResult, classesResult]) => {
      if (!active) return;
      const subjectNames = new Map<string, string>();
      if (subjectsResult.status === "fulfilled")
        subjectsResult.value.forEach((item) => subjectNames.set(item.subjectId, item.subjectName));
      const classNames = new Map<string, string>();
      if (classesResult.status === "fulfilled") {
        setSchoolClasses(classesResult.value);
        classesResult.value.forEach((item) => classNames.set(item.classId, item.className));
      } else setSchoolClasses([]);
      const byOffering = new Map<string, string>();
      const optionsByOffering = new Map<string, string>();
      if (offeringsResult.status === "fulfilled")
        offeringsResult.value.forEach((item) => {
          const name = subjectNames.get(item.subjectId);
          if (!name) return;
          byOffering.set(item.courseOfferingId, name);
          // Same subject is offered in many classes, so the dropdown adds the class name ("Mathematics - Grade 1").
          const className = item.classId ? classNames.get(item.classId) : undefined;
          optionsByOffering.set(item.courseOfferingId, className ? `${name} - ${className}` : name);
        });
      setSubjectByOffering(byOffering);
      setOfferingOptions(
        Array.from(optionsByOffering.entries()).map(([id, label]) => ({ id, label })),
      );
      const teachers = new Map<string, string>();
      if (teachersResult.status === "fulfilled")
        teachersResult.value.forEach((item) => teachers.set(item.staffAssignmentId, item.fullName));
      setTeacherByAssignment(teachers);
      setTeacherOptions(Array.from(teachers.entries()).map(([id, label]) => ({ id, label })));
    });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);
  // "UKG - A", never a bare "A": two classes can both have a section A.
  const sectionName = (id: string | null) => {
    if (!id) return "Elective group";
    const section = sections.find((item) => item.sectionId === id);
    return section ? sectionLabel(section) : "Class";
  };
  const sectionLabel = (section: SectionItem) =>
    sectionYearLabel(section, sections, schoolClasses, sessions);
  const subjectName = (offeringId: string) => subjectByOffering.get(offeringId) ?? "Subject";
  const allocationLabel = (allocation: SubjectAllocationItem) =>
    subjectName(allocation.courseOfferingId) +
    " · " +
    sectionName(allocation.sectionId) +
    " · " +
    (teacherByAssignment.get(allocation.staffAssignmentId) ?? "Teacher");

  // ---- layout state
  type TimetableTab = "week" | "substitutes" | "teachers" | "rooms" | "online";
  // The Exams page links straight to the Rooms tab (?tab=rooms). Without the right to build, it stays on the week.
  const { search: addressSearch } = useLocation();
  const [tab, setTab] = useState<TimetableTab>("week");
  const openRooms = canBuild && new URLSearchParams(addressSearch).get("tab") === "rooms";
  useEffect(() => {
    if (openRooms) setTab("rooms");
  }, [openRooms]);
  // The search box links to the substitutes (?tab=substitutes); they are shown with the finished timetable.
  const openSubstitutes =
    canAssignSubstitute && new URLSearchParams(addressSearch).get("tab") === "substitutes";
  const [substitutesKey, setSubstitutesKey] = useState(0);
  const [periodOpen, setPeriodOpen] = useState(false);
  // On a phone the seven-column grid would scroll sideways, so the week is shown one day at a time.
  const [narrow, setNarrow] = useState(
    () =>
      typeof window !== "undefined" && Boolean(window.matchMedia?.("(max-width: 640px)").matches),
  );
  useEffect(() => {
    const query =
      typeof window !== "undefined" ? window.matchMedia?.("(max-width: 640px)") : undefined;
    if (!query) return;
    const update = () => setNarrow(query.matches);
    query.addEventListener?.("change", update);
    return () => query.removeEventListener?.("change", update);
  }, []);
  const [moreFilters, setMoreFilters] = useState(false);
  const [periodMore, setPeriodMore] = useState(false);
  const DEFAULT_TIMES = useMemo(
    () => Array.from({ length: 9 }, (_, i) => String(8 + i).padStart(2, "0") + ":00"),
    [],
  );
  const timeRows = useMemo(
    () =>
      Array.from(
        new Set([...DEFAULT_TIMES, ...slots.map((slot) => slot.start_time.slice(0, 5))]),
      ).sort(),
    [DEFAULT_TIMES, slots],
  );
  // The school's own day: weekly offs, half days and the bell schedule (read-only; failures fall back to hours).
  const [weeklyRules, setWeeklyRules] = useState<WeeklyOffRuleItem[]>([]);
  const [bellStructures, setBellStructures] = useState<PeriodStructureItem[]>([]);
  useEffect(() => {
    if (!tenantId || !institutionId) return undefined;
    let active = true;
    institutionService
      .listWeeklyOff(tenantId, institutionId)
      .then((rows) => active && setWeeklyRules(rows))
      .catch(() => active && setWeeklyRules([]));
    institutionService
      .listPeriodStructures(tenantId, institutionId)
      .then((rows) => active && setBellStructures(rows))
      .catch(() => active && setBellStructures([]));
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);
  const pattern = useMemo(() => dayPattern(weeklyRules), [weeklyRules]);
  const sectionClassId = sections.find((item) => item.sectionId === sectionId)?.classId ?? null;
  // CI-005: the class/section picker must not offer archived sections (e.g. a duplicate "Grade 1 - A"
  // left behind). The full list stays available for labelling existing slots.
  const activeSections = useMemo(
    () => sections.filter((item) => item.status === "ACTIVE"),
    [sections],
  );
  const bell = useMemo(
    () =>
      sessionId
        ? bellFor(bellStructures, sessionId, sectionClassId)
        : { structure: null, ambiguous: false },
    [bellStructures, sessionId, sectionClassId],
  );
  /** Rows of the week grid: the bell schedule's periods and breaks, else hourly rows; a saved period at a time the
   *  bell schedule does not have still gets its own row so it is never hidden. */
  const gridRows = useMemo<GridRow[]>(() => {
    if (!bell.structure) {
      return timeRows.map((time, index) => ({
        kind: "period",
        time,
        end: plusHourOf(time),
        periodNo: index + 1,
      }));
    }
    const rows = bellRows(bell.structure);
    const known = new Set(rows.map((row) => row.time));
    const extra = Array.from(
      new Set(slots.map((slot) => slot.start_time.slice(0, 5)).filter((t) => !known.has(t))),
    );
    return [
      ...rows,
      ...extra.map((time) => {
        const saved = slots.find((slot) => slot.start_time.slice(0, 5) === time);
        return {
          kind: "period" as const,
          time,
          end: saved ? saved.end_time.slice(0, 5) : plusHourOf(time),
          periodNo: saved?.period_no ?? 0,
        };
      }),
    ].sort((a, b) => a.time.localeCompare(b.time));
  }, [bell.structure, timeRows, slots]);
  const gridDays = useMemo(
    () =>
      visibleDays(
        pattern,
        bell.structure?.workingDays ?? null,
        slots.map((slot) => slot.day_of_week),
      ),
    [pattern, bell.structure, slots],
  );
  const periodRows = gridRows.filter(
    (row): row is Extract<GridRow, { kind: "period" }> => row.kind === "period",
  );
  /** The subject this lesson's class already has at that time, if any (draft or published). */
  const classLessonAt = (moving: Slot, dayNumber: number, time: string) => {
    const other = slots.find(
      (item) =>
        item.timetable_slot_id !== moving.timetable_slot_id &&
        item.day_of_week === dayNumber &&
        item.start_time.slice(0, 5) === time &&
        ((moving.section_id && item.section_id === moving.section_id) ||
          (moving.subject_group_id && item.subject_group_id === moving.subject_group_id)),
    );
    return other ? subjectName(other.course_offering_id) : null;
  };
  const plusHour = (time: string) => {
    const total = Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5)) + 60;
    return (
      String(Math.min(23, Math.floor(total / 60))).padStart(2, "0") +
      ":" +
      String(total % 60).padStart(2, "0")
    );
  };
  function openAddPeriod(dayNumber?: number, time?: string, row?: GridRow) {
    if (dayNumber) setDay(String(dayNumber));
    if (row && row.kind === "period" && row.periodNo > 0) {
      setStart(row.time);
      setEnd(row.end);
      setPeriodNo(String(row.periodNo));
    } else if (time) {
      setStart(time);
      setEnd(plusHour(time));
      setPeriodNo(String(Math.max(1, timeRows.indexOf(time) + 1)));
    }
    // A new period starts today, or on the school year's first day if the year has not started.
    const year = sessions.find((item) => item.academicSessionId === sessionId);
    if (year) {
      const inside = startInside(localToday(), year.startDate ?? "", year.endDate ?? "");
      if (!validFrom || validFrom < (year.startDate ?? "") || validFrom > (year.endDate ?? "9999"))
        setValidFrom(inside);
    }
    setPeriodOpen(true);
  }

  // Only periods added by hand publish one by one; periods from "Make timetable" publish all together there.
  const draftSlots = slots.filter((slot) => slot.status === "DRAFT" && !slot.generation_run_id);
  const [swapOffer, setSwapOffer] = useState<{ first: Slot; second: Slot } | null>(null);
  // The 3-step builder (people who build the timetable): 1 subjects per week, 2 make, 3 check and publish.
  const [builderStep, setBuilderStep] = useState<1 | 2 | 3>(3);
  const [stepChosen, setStepChosen] = useState(false);
  const [rulesOpen, setRulesOpen] = useState(false);
  const [openSlotId, setOpenSlotId] = useState("");
  const [removeSlot, setRemoveSlot] = useState<Slot | null>(null);
  const [panelKey, setPanelKey] = useState(0);
  const goToStep = useCallback((step: 1 | 2 | 3) => {
    setBuilderStep(step);
    setStepChosen(true);
    window.scrollTo?.({ top: 0, behavior: "smooth" });
  }, []);
  /** A step chosen by the person. */
  const changeStep = async (step: 1 | 2 | 3) => {
    if (builderStep === 1 && step !== 1 && weeklyDirty) {
      const ok = await confirm({
        title: "Leave without saving?",
        message: "The weekly periods you typed are not saved. Go back and press Save all to keep them.",
        confirmLabel: "Leave without saving",
        cancelLabel: "Go back",
      });
      if (!ok) return;
      setWeeklyDirty(false);
    }
    goToStep(step);
  };
  useEffect(() => {
    if (!openSubstitutes) return;
    setTab("substitutes");
    goToStep(3);
  }, [openSubstitutes, goToStep]);
  // "Problems to fix": found by the server, so the list and the red cards always agree.
  const [problems, setProblems] = useState<TimetableProblem[]>([]);
  const [problemsLoading, setProblemsLoading] = useState(false);
  const [problemsError, setProblemsError] = useState("");
  const [pendingShow, setPendingShow] = useState("");
  const loadProblems = useCallback(async () => {
    if (!tenantId || !institutionId || !canBuild) {
      setProblems([]);
      return;
    }
    setProblemsLoading(true);
    try {
      const res = await api.get<TimetableProblem[]>(
        "/api/tenants/" + tenantId + "/academic/timetable/problems",
        { params: { institutionId, academicSessionId: sessionId || undefined } },
      );
      setProblems(Array.isArray(res.data) ? res.data : []);
      setProblemsError("");
    } catch (e) {
      setProblemsError(getApiErrorMessage(e));
    } finally {
      setProblemsLoading(false);
    }
  }, [tenantId, institutionId, sessionId, canBuild]);
  // The made timetable that is still a draft: the status bar says if it can be published, and why not.
  type DraftRun = {
    generation_run_id: string;
    placed_period_count?: number;
    unplaced_period_count?: number;
    report_json?: { feasible?: boolean; kind?: string } | null;
  };
  const [draftRun, setDraftRun] = useState<DraftRun | null>(null);
  const [confirmRunPublish, setConfirmRunPublish] = useState(false);
  const loadDraftRun = useCallback(async () => {
    if (!tenantId || !institutionId || !sessionId || !canBuild) {
      setDraftRun(null);
      return;
    }
    try {
      const res = await api.get<DraftRun | "">(
        "/api/tenants/" + tenantId + "/academic/timetable/generation/runs/current",
        { params: { institutionId, academicSessionId: sessionId } },
      );
      setDraftRun(
        res.data && typeof res.data === "object" && "generation_run_id" in res.data
          ? res.data
          : null,
      );
    } catch {
      setDraftRun(null);
    }
  }, [tenantId, institutionId, sessionId, canBuild]);
  // Any change to the periods on screen can add or clear a problem.
  useEffect(() => {
    void loadProblems();
    void loadDraftRun();
  }, [loadProblems, loadDraftRun, slots]);
  /** "Change timetable": an editable copy of the published one; students see no change until it is published. */
  async function startEditCopy() {
    if (!tenantId || !sessionId) return;
    setBusy(true);
    try {
      await api.post(
        "/api/tenants/" + tenantId + "/academic/timetable/generation/runs/edit-copy",
        {},
        { params: { institutionId, academicSessionId: sessionId } },
      );
      setFeedback(
        "Editing a copy. Change periods in the grid; students keep seeing the published timetable until you publish the changes.",
      );
      setPanelKey((key) => key + 1);
      await load();
    } catch (e) {
      setToast(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }
  // Open where the work is: step 1 when nothing exists yet for this year, otherwise step 3 (check and publish).
  useEffect(() => {
    if (!canBuild || stepChosen || slotsLoading || !sessionId) return;
    if (slots.length === 0 && !draftRun) setBuilderStep(1);
    else setBuilderStep(3);
  }, [canBuild, stepChosen, slotsLoading, sessionId, slots.length, draftRun]);
  // Builders see one class at a time: pick the first class when none is chosen.
  useEffect(() => {
    if (canBuild && viewMode === "SECTION" && !sectionId && activeSections.length > 0)
      setSectionId(activeSections[0].sectionId);
  }, [canBuild, viewMode, sectionId, activeSections]);
  async function publishDraftRun() {
    if (!tenantId || !draftRun) return;
    setBusy(true);
    setConfirmRunPublish(false);
    try {
      await api.post(
        "/api/tenants/" +
          tenantId +
          "/academic/timetable/generation/runs/" +
          draftRun.generation_run_id +
          "/publish",
        {},
        { params: { institutionId } },
      );
      setFeedback(
        "The timetable is published. Students and teachers see it now; the previous one is kept as history.",
      );
      setPanelKey((key) => key + 1);
      await load();
    } catch (e) {
      setToast(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }
  /** The short reason shown on a card, taken from the problem it belongs to. */
  const problemOf = (slot: Slot): string => {
    for (const problem of problems) {
      const mine = problem.periods.find((item) => item.slotId === slot.timetable_slot_id);
      if (!mine) continue;
      if (problem.kind === "PUBLISHED_ALONE") return "Published on its own: see Problems to fix";
      const other = problem.periods.find((item) => item.slotId !== slot.timetable_slot_id);
      return "Clash" + (other ? " with " + other.label : "") + ": see Problems to fix";
    }
    return "";
  };
  function focusCard(slotId: string): boolean {
    const card = document.getElementById("slot-card-" + slotId);
    if (!card) return false;
    card.scrollIntoView({ behavior: "smooth", block: "center" });
    card.focus({ preventScroll: true });
    card.classList.add("timetable-slot-card--focus");
    window.setTimeout(() => card.classList.remove("timetable-slot-card--focus"), 2500);
    return true;
  }
  function showPeriod(slotId: string) {
    if (focusCard(slotId)) return;
    // The period is in another class's view: switch to that class, then show it once it has loaded.
    const period = problems.flatMap((item) => item.periods).find((item) => item.slotId === slotId);
    if (period?.sectionId) {
      setViewMode("SECTION");
      setSectionId(period.sectionId);
      setDayFilter("");
      setDateFilter("");
      setPendingShow(slotId);
    } else setToast("This period isn't in the current view. Clear the filters and try again.");
  }
  useEffect(() => {
    if (pendingShow && focusCard(pendingShow)) setPendingShow("");
  }, [slots, pendingShow]);
  async function removeProblemPeriod(slotId: string) {
    if (!tenantId) return;
    setBusy(true);
    try {
      await api.delete("/api/tenants/" + tenantId + "/timetable/slots/" + slotId, {
        params: { institutionId },
      });
      showDone("Period removed.");
      await load();
    } catch (e) {
      setToast(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }
  async function returnProblemPeriod(slotId: string) {
    if (!tenantId) return;
    setBusy(true);
    try {
      await api.post(
        "/api/tenants/" + tenantId + "/timetable/slots/" + slotId + "/return-to-draft",
        {},
        { params: { institutionId } },
      );
      setFeedback(
        "Put back into the draft. It is published with the whole timetable under Make the timetable.",
      );
      await load();
    } catch (e) {
      setToast(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  }
  /** Swaps two lessons of the same draft (the server checks teachers, rooms and fixed periods again). */
  async function swapOffered() {
    if (!tenantId || !swapOffer?.first.generation_run_id) return;
    setBusy(true);
    try {
      await api.put(
        "/api/tenants/" +
          tenantId +
          "/academic/timetable/generation/runs/" +
          swapOffer.first.generation_run_id +
          "/swap",
        {
          firstSlotId: swapOffer.first.timetable_slot_id,
          secondSlotId: swapOffer.second.timetable_slot_id,
        },
        { params: { institutionId } },
      );
      setToast("");
      setSwapOffer(null);
      showDone("The two lessons were swapped.");
      await load();
    } catch (e) {
      setSwapOffer(null);
      setToast(
        "Could not swap: " +
          getApiErrorMessage(e) +
          " Pick a free period in Move to instead (free periods are marked “free”).",
      );
    } finally {
      setBusy(false);
    }
  }
  function openMakeTimetable() {
    if (canBuild) {
      goToStep(2);
      return;
    }
    const panel = document.getElementById("timetable-auto") as HTMLDetailsElement | null;
    if (!panel) return;
    panel.open = true;
    panel.scrollIntoView({ behavior: "smooth", block: "start" });
  }
  async function publishAllDrafts() {
    if (!tenantId || draftSlots.length === 0) return;
    const count = draftSlots.length;
    const ok = await confirm({
      title: count === 1 ? "Publish 1 draft period?" : `Publish ${count} draft periods?`,
      message: "Students and teachers will see them.",
      confirmLabel: "Publish",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setFeedback("");
    setToast("");
    let done = 0;
    try {
      for (const slot of draftSlots) {
        await api.post(
          "/api/tenants/" + tenantId + "/timetable/slots/" + slot.timetable_slot_id + "/publish",
          {},
          { params: { institutionId } },
        );
        done++;
      }
      showDone(done + (done === 1 ? " period was" : " periods were") + " published.");
    } catch (e) {
      setToast(
        getApiErrorMessage(e) +
          " " +
          done +
          " published before the problem; the rest stay as drafts.",
      );
    } finally {
      setBusy(false);
      await load();
    }
  }
  /** Note under a day name: a half day's last period, or an every-other-week off day. */
  const dayNote = (dayNumber: number) => {
    const limit = pattern.halfDayLimit.get(dayNumber);
    if (limit) return `Half day · periods 1–${limit}`;
    return pattern.alternateNote.get(dayNumber) ?? null;
  };
  /** A saved period that the weekly pattern now rules out: kept, never deleted, but flagged so it gets moved. */
  const outsideHours = (slot: Slot) =>
    closedReason(pattern, slot.day_of_week, slot.period_no) ? (
      <p className="timetable-outside-hours">Outside school hours: move or remove</p>
    ) : null;
  const slotCard = (slot: Slot) => (
    <div
      className={
        "timetable-slot-card" +
        (slot.status === "DRAFT"
          ? " timetable-slot-card--draft timetable-slot-card--movable"
          : " timetable-slot-card--published") +
        (problemOf(slot) ? " timetable-slot-card--clash" : "")
      }
      key={slot.timetable_slot_id}
      id={"slot-card-" + slot.timetable_slot_id}
      tabIndex={-1}
      draggable={slot.status === "DRAFT"}
      onDragStart={() => setDragged(slot)}
      title={
        problemOf(slot)
          ? problemOf(slot)
          : slot.status === "DRAFT"
            ? "Draft. Drag it to another time to move it."
            : undefined
      }
    >
      <strong>{subjectName(slot.course_offering_id)}</strong>
      <span>
        {slot.start_time.slice(0, 5)}–{slot.end_time.slice(0, 5)} · {sectionName(slot.section_id)}
      </span>
      <span>
        {slot.teacher_name ?? "Teacher not set"} ·{" "}
        {slot.room_number ?? (slot.is_online ? "Online" : "No room")}
      </span>
      <span>
        <StatusBadge
          value={
            slot.status === "DRAFT"
              ? "Draft"
              : slot.status === "PUBLISHED"
                ? "Published"
                : slot.status
          }
        />
        {slot.generation_run_id && slot.status === "DRAFT" ? (
          <Badge tone="info" title="Made by Make timetable: published with the whole timetable">
            Made
          </Badge>
        ) : null}
        {slot.is_online ? " Online" : ""}
      </span>
      {problemOf(slot) && <span className="timetable-slot-card__problem">{problemOf(slot)}</span>}
      {canBuild && slot.status === "DRAFT" && (
        <Button
          size="sm"
          variant="secondary"
          className="timetable-slot-card__change"
          aria-label={
            "Change " + subjectName(slot.course_offering_id) + " on " + DAYS[slot.day_of_week - 1]
          }
          onClick={() => setOpenSlotId(slot.timetable_slot_id)}
        >
          Change
        </Button>
      )}
      {canSetOnline && slot.status === "PUBLISHED" && (
        <Button
          size="sm"
          variant="secondary"
          className="timetable-slot-card__change"
          aria-label={
            "Online class: " +
            subjectName(slot.course_offering_id) +
            " on " +
            DAYS[slot.day_of_week - 1]
          }
          onClick={() => setOpenSlotId(slot.timetable_slot_id)}
        >
          Online class
        </Button>
      )}
      {tenantId &&
        slot.can_join &&
        nextWeekday(slot.day_of_week, today) === today &&
        appliesOn(slot, today) && (
          <JoinClassButton
            tenantId={tenantId}
            slotId={slot.timetable_slot_id}
            title={
              subjectName(slot.course_offering_id) + ", today at " + slot.start_time.slice(0, 5)
            }
          />
        )}
    </div>
  );
  /** The side panel for one period: move it, publish it (added by hand) or remove it. */
  const slotActions = (slot: Slot) => (
    <div className="app-stack">
      <SelectField
        id={"move-" + slot.timetable_slot_id}
        label="Move to"
        value=""
        disabled={busy}
        onChange={(e) => {
          const [dayText, rowTime] = e.target.value.split("|");
          const row = periodRows.find((item) => item.time === rowTime);
          if (row)
            moveSlot(slot, Number(dayText), row.time, row.periodNo > 0 ? row.periodNo : undefined);
          setOpenSlotId("");
        }}
      >
        <option value="">Choose a time</option>
        {gridDays.map((dayNumber) => (
          <optgroup key={dayNumber} label={DAYS[dayNumber - 1]}>
            {periodRows
              .filter((row) => !closedReason(pattern, dayNumber, row.periodNo))
              .map((row) => {
                const here =
                  dayNumber === slot.day_of_week && row.time === slot.start_time.slice(0, 5);
                const busyWith = classLessonAt(slot, dayNumber, row.time);
                return (
                  <option key={row.time} value={dayNumber + "|" + row.time} disabled={here}>
                    {(row.periodNo > 0 ? "Period " + row.periodNo : row.time) +
                      (here ? " (now)" : busyWith ? " · has " + busyWith : " · free")}
                  </option>
                );
              })}
          </optgroup>
        ))}
      </SelectField>
      {!slot.generation_run_id && (
        <Button
          size="sm"
          variant="secondary"
          disabled={busy}
          onClick={() => void publishSlot(slot)}
        >
          Publish
        </Button>
      )}
      <Button variant="secondary" disabled={busy} onClick={() => setRemoveSlot(slot)}>
        Remove this period
      </Button>
    </div>
  );
  return (
    <div className="app-page">
      <PageHeader
        title="Timetable"
        description={
          canBuild
            ? "Build the timetable in 3 steps: say how many periods each subject gets, make it, then check and publish."
            : "View the published weekly timetable. Choose a class, teacher or room to see its periods for the week."
        }
        actions={
          canBuild ? (
            builderStep === 3 ? (
              <Button variant="secondary" onClick={() => openAddPeriod()} disabled={!institutionId}>
                + Add a period by hand
              </Button>
            ) : undefined
          ) : (
            <Badge tone="info">View only</Badge>
          )
        }
      />
      {canBuild && (
        <nav className="tt-stepper" aria-label="Timetable steps">
          <ol>
            {(
              [
                [1, "Subjects per week", "How many periods each subject gets"],
                [2, "Make", "One button makes the whole week"],
                [3, "Check and publish", "Look it over, change a period, publish"],
              ] as const
            ).map(([step, title, hint]) => (
              <li key={step}>
                <button
                  type="button"
                  className={
                    "tt-stepper__step" + (builderStep === step ? " tt-stepper__step--active" : "")
                  }
                  aria-current={builderStep === step ? "step" : undefined}
                  onClick={() => void changeStep(step)}
                >
                  <span className="tt-stepper__number" aria-hidden="true">
                    {step}
                  </span>
                  <span className="tt-stepper__text">
                    <strong>{title}</strong>
                    <span>{hint}</span>
                  </span>
                </button>
              </li>
            ))}
          </ol>
        </nav>
      )}
      {!canBuild && (
        <Notice tone="info">
          You see only the published periods that apply to you. Adding, moving and publishing
          periods is done by your {institutions.find((item) => item.institutionId === institutionId)?.institutionType === "COLLEGE" ? "College Admin, Head of Department or Department Coordinator" : "School Admin"}.
        </Notice>
      )}

      <section className="app-panel timetable-toolbar" aria-label="Choose what to show">
        <div className="app-filter-bar">
          <InstitutionPicker
            id="timetable-institution"
            institutions={institutions}
            value={institutionId}
            onChange={(id) => {
              setInstitutionId(id);
              setSessionId("");
              setSectionId("");
              setSubjectAllocationId("");
            }}
          />
          <SelectField
            id="timetable-session"
            label="Academic session"
            value={sessionId}
            onChange={(e) => setSessionId(e.target.value)}
          >
            <option value="">All sessions</option>
            {sessions.map((item) => (
              <option key={item.academicSessionId} value={item.academicSessionId}>
                {item.sessionLabel}
              </option>
            ))}
          </SelectField>
          {(!canBuild || builderStep === 3) && (
            <SelectField
              id="timetable-view"
              label={canBuild ? "View by" : "Show by"}
              value={viewMode}
              onChange={(e) => setViewMode(e.target.value as "SECTION" | "TEACHER" | "ROOM")}
            >
              <option value="SECTION">Class</option>
              <option value="TEACHER">Teacher</option>
              <option value="ROOM">Room</option>
            </SelectField>
          )}
          {viewMode === "SECTION" && canManageStructure && !canBuild && (
            <SelectField
              id="timetable-section"
              label="Class / section"
              value={sectionId}
              onChange={(e) => setSectionId(e.target.value)}
            >
              <option value="">All classes</option>
              {activeSections.map((item) => (
                <option key={item.sectionId} value={item.sectionId}>
                  {sectionLabel(item)}
                </option>
              ))}
            </SelectField>
          )}
          {viewMode === "TEACHER" && (!canBuild || builderStep === 3) && (
            <SelectField
              id="timetable-teacher"
              label="Teacher"
              value={teacherFilter}
              onChange={(e) => setTeacherFilter(e.target.value)}
            >
              <option value="">All teachers</option>
              {Array.from(
                new Map(
                  slots
                    .filter((slot) => slot.teacher_id)
                    .map((slot) => [slot.teacher_id!, slot.teacher_name ?? "Teacher"]),
                ).entries(),
              ).map(([id, name]) => (
                <option key={id} value={id}>
                  {name}
                </option>
              ))}
            </SelectField>
          )}
          {viewMode === "ROOM" && (!canBuild || builderStep === 3) && (
            <SelectField
              id="timetable-room"
              label="Room"
              value={roomFilter}
              onChange={(e) => setRoomFilter(e.target.value)}
            >
              <option value="">All rooms</option>
              {rooms.map((item) => (
                <option key={item.room_id} value={item.room_id}>
                  {item.room_number}
                </option>
              ))}
            </SelectField>
          )}
        </div>
        {(!canBuild || builderStep === 3) && (
          <div className="timetable-toolbar__actions">
            <Button
              variant="tertiary"
              size="sm"
              onClick={() => setMoreFilters((value) => !value)}
              aria-expanded={moreFilters}
            >
              {moreFilters ? "Fewer filters" : "More filters"}
            </Button>
            <Button
              variant="secondary"
              size="sm"
              onClick={() => void load()}
              disabled={!institutionId || busy}
            >
              Refresh
            </Button>
          </div>
        )}
        {canBuild && builderStep === 3 && viewMode === "SECTION" && activeSections.length > 0 && (
          <div className="tt-class-tabs" role="group" aria-label="Class">
            {activeSections.map((item) => (
              <button
                key={item.sectionId}
                type="button"
                className={
                  "tt-class-tab" + (sectionId === item.sectionId ? " tt-class-tab--active" : "")
                }
                aria-pressed={sectionId === item.sectionId}
                onClick={() => setSectionId(item.sectionId)}
              >
                {sectionLabel(item)}
              </button>
            ))}
          </div>
        )}
        {moreFilters && (!canBuild || builderStep === 3) && (
          <div className="app-filter-bar">
            <SelectField
              id="timetable-day"
              label="Day"
              value={dayFilter}
              onChange={(e) => setDayFilter(e.target.value)}
            >
              <option value="">Every day</option>
              {DAYS.map((name, index) => (
                <option key={name} value={index + 1}>
                  {name}
                </option>
              ))}
            </SelectField>
            <TextField
              id="timetable-date"
              label="Effective on"
              type="date"
              value={dateFilter}
              onChange={(e) => setDateFilter(e.target.value)}
              hint={
                !dateFilter && laterCount > 0
                  ? "Showing today's timetable. " +
                    laterCount +
                    (laterCount === 1 ? " published change starts" : " published changes start") +
                    " later: pick a date to see it."
                  : "Leave empty to see the timetable that applies today."
              }
            />
          </div>
        )}
      </section>

      {canBuild && builderStep !== 3 && !(tenantId && institutionId && sessionId) && (
        <EmptyState
          title="Choose the school year"
          icon="building"
          description="Pick the institution and the academic year above to start building its timetable."
        />
      )}
      {canBuild && builderStep === 1 && tenantId && institutionId && sessionId && (
        <Panel
          title="Step 1 · Subjects per week"
          description="Say how many periods a week each subject gets in each class. Use Copy to fill the other sections at once. Rules are optional."
          action={
            <Button size="sm" variant="secondary" onClick={() => setRulesOpen(true)}>
              Rules (optional)
            </Button>
          }
        >
          <WeeklyPeriodsGrid
            tenantId={tenantId}
            institutionId={institutionId}
            academicSessionId={sessionId}
            onSaved={() => setPanelKey((key) => key + 1)}
            onDirtyChange={setWeeklyDirty}
          />
          <div className="tt-step-footer">
            <Button onClick={() => void changeStep(2)}>Next: Make the timetable</Button>
          </div>
        </Panel>
      )}
      {canBuild && builderStep === 2 && tenantId && institutionId && sessionId && (
        <Panel
          title="Step 2 · Make the timetable"
          description="One button places every period: no class, teacher or room is booked twice. Nothing changes for students until you publish in step 3."
          action={
            <Button size="sm" variant="secondary" onClick={() => setRulesOpen(true)}>
              Rules (optional)
            </Button>
          }
        >
          <TimetableGenerationPanel
            view="make"
            tenantId={tenantId}
            institutionId={institutionId}
            academicSessionId={sessionId}
            sessionStart={sessions.find((item) => item.academicSessionId === sessionId)?.startDate}
            sessionEnd={sessions.find((item) => item.academicSessionId === sessionId)?.endDate}
            sessionLabel={
              sessions.find((item) => item.academicSessionId === sessionId)?.sessionLabel
            }
            onNavigate={(path) => navigate(path)}
            allocations={allocations.map((item) => ({ ...item, label: allocationLabel(item) }))}
            sections={sections}
            refreshKey={panelKey}
            onGoToStep={(step) => goToStep(step)}
            onOpenRules={() => setRulesOpen(true)}
            onRefresh={() => {
              void load();
            }}
          />
          <div className="tt-step-footer">
            <Button variant="secondary" onClick={() => goToStep(1)}>
              Back
            </Button>
            <Button onClick={() => goToStep(3)}>Next: Check and publish</Button>
          </div>
        </Panel>
      )}
      {canBuild && tenantId && institutionId && sessionId && (
        <Drawer
          isOpen={rulesOpen}
          onClose={() => setRulesOpen(false)}
          title="Rules (optional)"
          description="Teacher days off and fixed periods like Assembly. Most schools don't need to change anything here."
          size="lg"
        >
          <TimetableGenerationPanel
            view="rules"
            tenantId={tenantId}
            institutionId={institutionId}
            academicSessionId={sessionId}
            sessionStart={sessions.find((item) => item.academicSessionId === sessionId)?.startDate}
            sessionEnd={sessions.find((item) => item.academicSessionId === sessionId)?.endDate}
            sessionLabel={
              sessions.find((item) => item.academicSessionId === sessionId)?.sessionLabel
            }
            onNavigate={(path) => navigate(path)}
            allocations={allocations.map((item) => ({ ...item, label: allocationLabel(item) }))}
            sections={sections}
            refreshKey={panelKey}
            onGoToStep={(step) => goToStep(step)}
            onOpenRules={() => setRulesOpen(true)}
            onRefresh={() => {
              void load();
            }}
          />
        </Drawer>
      )}

      {optionsLoading && (
        <div role="status" aria-busy="true">
          <span className="sr-only">Loading timetable setup…</span>
          <SkeletonCard />
        </div>
      )}
      {optionsError && <Notice tone="danger">{optionsError}</Notice>}
      {done.text && (
        <Notice key={done.n} tone="success" onDismiss={() => setDone((value) => ({ ...value, text: "" }))}>
          {done.text}
        </Notice>
      )}
      {confirmDialog}
      {feedback && (
        <Notice tone="info" onDismiss={() => setFeedback("")}>
          {feedback}
        </Notice>
      )}
      {toast && (
        <Notice
          tone="danger"
          onDismiss={() => {
            setToast("");
            setSwapOffer(null);
          }}
        >
          {toast}
          {swapOffer && (
            <span className="timetable-fix-actions">
              <Button size="sm" busy={busy} disabled={busy} onClick={() => void swapOffered()}>
                Swap these two lessons
              </Button>
              <Button
                size="sm"
                variant="secondary"
                disabled={busy}
                onClick={() => {
                  setToast("");
                  setSwapOffer(null);
                }}
              >
                Choose another time
              </Button>
            </span>
          )}
        </Notice>
      )}
      {(!canBuild || builderStep === 3) && (
        <>
          {canBuild && (
            <TimetableProblems
              problems={problems}
              loading={problemsLoading}
              error={problemsError}
              busy={busy}
              canBuild={canBuild}
              onShow={showPeriod}
              onRemove={removeProblemPeriod}
              onReturnToDraft={returnProblemPeriod}
              onOpenMake={openMakeTimetable}
              onRetry={() => void loadProblems()}
            />
          )}
          {canBuild &&
            !draftRun &&
            sessionId &&
            slots.some((slot) => slot.status === "PUBLISHED") && (
              <Notice tone="success" inline title="Published">
                Students and teachers see this timetable.
                <span className="timetable-fix-actions">
                  <Button
                    size="sm"
                    variant="secondary"
                    disabled={busy}
                    onClick={() => void startEditCopy()}
                  >
                    Change timetable
                  </Button>
                </span>
              </Notice>
            )}
          {canBuild && !draftRun && sessionId && !slotsLoading && slots.length === 0 && (
            <Notice tone="info" title="No timetable yet">
              Start with step 1: say how many periods a week each subject gets, then make the
              timetable.
              <span className="timetable-fix-actions">
                <Button size="sm" onClick={() => goToStep(1)}>
                  Go to step 1
                </Button>
              </span>
            </Notice>
          )}
          {canBuild &&
            draftRun &&
            (() => {
              const placed = draftRun.placed_period_count ?? 0;
              const unplaced = draftRun.unplaced_period_count ?? 0;
              const total = placed + unplaced;
              const editCopy = draftRun.report_json?.kind === "EDIT_COPY";
              const ready = unplaced === 0 && draftRun.report_json?.feasible !== false;
              if (editCopy)
                return (
                  <Notice tone="info" title="You are editing a copy of the published timetable">
                    Move or swap lessons in the grid. Students keep seeing the published timetable
                    until you publish the changes and choose the day they start.
                    <span className="timetable-fix-actions">
                      <Button size="sm" onClick={() => goToStep(2)}>
                        Choose the start day and publish
                      </Button>
                    </span>
                  </Notice>
                );
              return ready ? (
                <Notice tone="info" title={"Draft ready: " + placed + " periods"}>
                  Every period has a place. Check the grid, then publish. Students and teachers
                  don't see the draft until you do.
                  <span className="timetable-fix-actions">
                    <Button size="sm" disabled={busy} onClick={() => setConfirmRunPublish(true)}>
                      Publish timetable
                    </Button>
                  </span>
                </Notice>
              ) : (
                <Notice
                  tone="warning"
                  title={"Draft: " + placed + " of " + total + " periods placed"}
                >
                  {"You can't publish yet: " +
                    (unplaced > 0
                      ? unplaced + (unplaced === 1 ? " period has" : " periods have") + " no place"
                      : "the setup has problems") +
                    ". Students would see an incomplete timetable. Fix what is listed, press Make it again, and Publish appears here."}
                  <span className="timetable-fix-actions">
                    <Button size="sm" onClick={openMakeTimetable}>
                      See why and fix
                    </Button>
                  </span>
                </Notice>
              );
            })()}
          <ConfirmDialog
            isOpen={confirmRunPublish}
            onClose={() => setConfirmRunPublish(false)}
            onConfirm={() => void publishDraftRun()}
            title="Publish this timetable?"
            kicker="TIMETABLE"
            message="Students and teachers will see it. The timetable they see now is kept as history."
            confirmLabel="Publish timetable"
            confirmTone="primary"
            busy={busy}
          />

          <Tabs
            ariaLabel="Timetable sections"
            items={[
              { id: "week", label: "Weekly timetable" },
              ...(canAssignSubstitute ? [{ id: "substitutes", label: "Substitutes" }] : []),
              ...(canListAllocations ? [{ id: "teachers", label: "Subject teachers" }] : []),
              ...(canBuild
                ? [
                    { id: "rooms", label: "Rooms" },
                    { id: "online", label: "Online access" },
                  ]
                : []),
            ]}
            activeId={tab}
            onChange={(id) => setTab(id as TimetableTab)}
          />

          <div
            id="panel-week"
            role="tabpanel"
            aria-labelledby="tab-week"
            hidden={tab !== "week"}
            className="app-stack"
          >
            <Panel
              title="Weekly timetable"
              description={
                (selectedInstitution?.institutionName ?? "Choose an institution") +
                (sessionId
                  ? " · " +
                    (sessions.find((item) => item.academicSessionId === sessionId)?.sessionLabel ??
                      "")
                  : "")
              }
              action={
                canBuild && draftSlots.length > 0 ? (
                  <Button
                    size="sm"
                    busy={busy}
                    disabled={busy}
                    onClick={() => void publishAllDrafts()}
                  >
                    {"Publish " +
                      draftSlots.length +
                      (draftSlots.length === 1 ? " draft" : " drafts")}
                  </Button>
                ) : undefined
              }
            >
              {institutionId && sessionId && sectionId && !bell.structure && (
                <p className="timetable-bell-note">
                  No bell schedule for this class yet, so hourly rows are shown. Set one in Classes
                  &amp; structure (Bell schedule tab) to see your real periods and breaks here.
                </p>
              )}
              {bell.ambiguous && (
                <p className="timetable-bell-note">
                  This class is in more than one bell schedule for this year; showing “
                  {bell.structure?.name}”.
                </p>
              )}
              <ul className="timetable-legend" aria-label="What the colours mean">
                {canBuild && (
                  <li>
                    <span className="timetable-legend__swatch timetable-legend__swatch--draft" />
                    Draft: not visible to students yet
                  </li>
                )}
                <li>
                  <span className="timetable-legend__swatch timetable-legend__swatch--published" />
                  Published
                </li>
                {/* Only when something is wrong, so it never contradicts "No problems found". */}
                {problems.length > 0 && (
                  <li>
                    <span className="timetable-legend__swatch timetable-legend__swatch--clash" />
                    Clash or problem: see Problems to fix above the grid
                  </li>
                )}
              </ul>
              {narrow ? (
                <div className="timetable-days">
                  {slotsLoading ? (
                    <SkeletonCard />
                  ) : (
                    gridDays.map((dayNumber) => {
                      const name = DAYS[dayNumber - 1];
                      const index = dayNumber - 1;
                      const daySlots = slots
                        .filter((slot) => slot.day_of_week === dayNumber)
                        .sort((x, y) => x.start_time.localeCompare(y.start_time));
                      const note = dayNote(dayNumber);
                      return (
                        <section key={name} className="timetable-day" aria-label={name}>
                          <h3 className="timetable-day__title">{name}</h3>
                          {note && <p className="timetable-day-note">{note}</p>}
                          {daySlots.map((slot) => (
                            <div key={slot.timetable_slot_id} className="timetable-day__slot">
                              <span className="timetable-day__time">
                                {slot.start_time.slice(0, 5)}
                              </span>
                              {slotCard(slot)}
                              {outsideHours(slot)}
                            </div>
                          ))}
                          {daySlots.length === 0 && (
                            <p className="timetable-day__empty">No periods</p>
                          )}
                          {canBuild && institutionId && !pattern.offDays.has(dayNumber) && (
                            <Button
                              size="sm"
                              variant="secondary"
                              onClick={() => openAddPeriod(index + 1)}
                            >
                              {"+ Add a period on " + name}
                            </Button>
                          )}
                        </section>
                      );
                    })
                  )}
                </div>
              ) : (
                <div className="timetable-scroll">
                  <table className="timetable-workspace-grid">
                    <thead>
                      <tr>
                        <th scope="col">{bell.structure ? "Period" : "Time"}</th>
                        {gridDays.map((dayNumber) => {
                          const note = dayNote(dayNumber);
                          return (
                            <th scope="col" key={dayNumber}>
                              {DAYS[dayNumber - 1]}
                              {note && <span className="timetable-day-note">{note}</span>}
                            </th>
                          );
                        })}
                      </tr>
                    </thead>
                    <tbody>
                      {slotsLoading ? (
                        <tr>
                          <td colSpan={gridDays.length + 1}>
                            <SkeletonCard />
                          </td>
                        </tr>
                      ) : (
                        gridRows.map((row) =>
                          row.kind === "break" ? (
                            <tr key={"break-" + row.time} className="timetable-break-row">
                              <th scope="row">{row.time}</th>
                              <td colSpan={gridDays.length}>
                                {row.label} · {row.time}–{row.end}
                              </td>
                            </tr>
                          ) : (
                            <tr key={row.time}>
                              <th scope="row">
                                {bell.structure && row.periodNo > 0 ? (
                                  <>
                                    <span className="timetable-period-no">P{row.periodNo}</span>{" "}
                                    {row.time}
                                  </>
                                ) : (
                                  row.time
                                )}
                              </th>
                              {gridDays.map((dayNumber) => {
                                const name = DAYS[dayNumber - 1];
                                const time = row.time;
                                const cell = byCell.get(dayNumber + "-" + time) ?? [];
                                const closed = closedReason(
                                  pattern,
                                  dayNumber,
                                  row.periodNo > 0 ? row.periodNo : null,
                                );
                                return (
                                  <td
                                    key={dayNumber}
                                    className={closed ? "timetable-cell--closed" : undefined}
                                    onDragOver={closed ? undefined : (e) => e.preventDefault()}
                                    onDrop={
                                      closed
                                        ? undefined
                                        : (e) =>
                                            dropOn(
                                              dayNumber,
                                              time,
                                              e,
                                              bell.structure ? row.periodNo : undefined,
                                            )
                                    }
                                  >
                                    {cell.map((slot) => (
                                      <div key={slot.timetable_slot_id}>
                                        {slotCard(slot)}
                                        {outsideHours(slot)}
                                      </div>
                                    ))}
                                    {closed && cell.length === 0 && (
                                      <span className="timetable-closed-cell">{closed}</span>
                                    )}
                                    {canBuild && !closed && institutionId && cell.length === 0 && (
                                      <button
                                        type="button"
                                        className="timetable-add-cell"
                                        aria-label={"Add a period on " + name + " at " + time}
                                        onClick={() => openAddPeriod(dayNumber, time, row)}
                                      >
                                        <span aria-hidden="true">+</span>
                                      </button>
                                    )}
                                  </td>
                                );
                              })}
                            </tr>
                          ),
                        )
                      )}
                    </tbody>
                  </table>
                </div>
              )}
              {!slotsLoading &&
                institutionId &&
                slots.length === 0 &&
                (canBuild ? (
                  <div className="timetable-setup">
                    <h3>Get the timetable started</h3>
                    <ol className="timetable-setup__steps">
                      <li className={rooms.length > 0 ? "is-done" : ""}>
                        <span>{rooms.length > 0 ? "Done" : "1"}</span>
                        <div>
                          <strong>Add your rooms</strong>
                          <p>Classrooms and labs that periods are placed in.</p>
                        </div>
                        <Button size="sm" variant="secondary" onClick={() => setTab("rooms")}>
                          {rooms.length > 0 ? "View rooms" : "Add rooms"}
                        </Button>
                      </li>
                      {canListAllocations && (
                        <li className={allocations.length > 0 ? "is-done" : ""}>
                          <span>{allocations.length > 0 ? "Done" : "2"}</span>
                          <div>
                            <strong>Choose who teaches each subject</strong>
                            <p>You pick from this list when you add a period.</p>
                          </div>
                          <Button size="sm" variant="secondary" onClick={() => setTab("teachers")}>
                            {allocations.length > 0 ? "View teachers" : "Allocate teachers"}
                          </Button>
                        </li>
                      )}
                      <li>
                        <span>{canListAllocations ? "3" : "2"}</span>
                        <div>
                          <strong>Add the first period</strong>
                          <p>Click any empty slot on the grid, or use the button.</p>
                        </div>
                        <Button size="sm" onClick={() => openAddPeriod()}>
                          + Add period
                        </Button>
                      </li>
                    </ol>
                  </div>
                ) : (
                  <EmptyState
                    title="No periods yet"
                    icon="calendar"
                    description="Nothing has been published for this selection yet."
                  />
                ))}
              {!institutionId && (
                <EmptyState
                  title="Choose an institution"
                  icon="building"
                  description="Pick the institution above to see its timetable."
                />
              )}
            </Panel>
            {canBuild && tenantId && sessionId && institutionId && (
              <TimetableGenerationPanel
                view="substitute"
                tenantId={tenantId}
                institutionId={institutionId}
                academicSessionId={sessionId}
                allocations={allocations.map((item) => ({ ...item, label: allocationLabel(item) }))}
                sections={sections}
                onRefresh={() => {
                  void load();
                }}
                canAssignSubstitute={canAssignSubstitute}
                onSubstituteAssigned={() => {
                  setSubstitutesKey((key) => key + 1);
                  setTab("substitutes");
                }}
              />
            )}
          </div>

          {canAssignSubstitute && (
            <div
              id="panel-substitutes"
              role="tabpanel"
              aria-labelledby="tab-substitutes"
              hidden={tab !== "substitutes"}
              className="app-stack"
            >
              {tab === "substitutes" &&
                (tenantId && institutionId ? (
                  <SubstitutesPanel
                    key={institutionId + substitutesKey}
                    tenantId={tenantId}
                    institutionId={institutionId}
                  />
                ) : (
                  <EmptyState
                    title="Choose an institution"
                    icon="building"
                    description="Its substitute teachers are shown here."
                  />
                ))}
            </div>
          )}

          {canListAllocations && (
            <div
              id="panel-teachers"
              role="tabpanel"
              aria-labelledby="tab-teachers"
              hidden={tab !== "teachers"}
              className="app-stack"
            >
              {tab === "teachers" && (
                <>
                  <Panel
                    title="Subject teachers"
                    description="Who teaches which subject. You choose from this list when you add a period."
                  >
                    <DataTable
                      headers={["Subject", "Class", "Teacher", "Status"]}
                      empty={allocations.length === 0}
                      emptyMessage="No teacher is allocated yet. Allocate the first one below."
                    >
                      {allocations.map((item) => (
                        <tr key={item.subjectAllocationId}>
                          <td>
                            <strong>{subjectName(item.courseOfferingId)}</strong>
                          </td>
                          <td>{sectionName(item.sectionId)}</td>
                          <td>{teacherByAssignment.get(item.staffAssignmentId) ?? "Teacher"}</td>
                          <td>
                            <StatusBadge status={item.status} />
                          </td>
                        </tr>
                      ))}
                    </DataTable>
                  </Panel>
                  <Panel title="Allocate a teacher to a subject">
                    <Form onSubmit={allocateTeacher} className="app-form">
                      <div className="app-form-grid">
                        <SelectField
                          id="alloc-subject"
                          label="Subject"
                          required
                          value={allocOffering}
                          onChange={(e) => setAllocOffering(e.target.value)}
                        >
                          <option value="">Choose a subject</option>
                          {offeringOptions.map((item) => (
                            <option key={item.id} value={item.id}>
                              {item.label}
                            </option>
                          ))}
                        </SelectField>
                        <SelectField
                          id="alloc-section"
                          label="Class / section"
                          required
                          value={allocSection}
                          onChange={(e) => setAllocSection(e.target.value)}
                        >
                          <option value="">Choose a class</option>
                          {activeSections.map((item) => (
                            <option key={item.sectionId} value={item.sectionId}>
                              {sectionLabel(item)}
                            </option>
                          ))}
                        </SelectField>
                        <SelectField
                          id="alloc-teacher"
                          label="Teacher"
                          required
                          value={allocTeacher}
                          onChange={(e) => setAllocTeacher(e.target.value)}
                          hint={
                            teacherOptions.length === 0
                              ? "No teachers found. Add a teacher under Staff first."
                              : undefined
                          }
                        >
                          <option value="">Choose a teacher</option>
                          {teacherOptions.map((item) => (
                            <option key={item.id} value={item.id}>
                              {item.label}
                            </option>
                          ))}
                        </SelectField>
                      </div>
                      <div className="timetable-form-actions">
                        <Button
                          type="submit"
                          busy={busy}
                          disabled={
                            busy ||
                            !institutionId ||
                            !allocOffering ||
                            !allocSection ||
                            !allocTeacher
                          }
                        >
                          Allocate teacher
                        </Button>
                      </div>
                    </Form>
                  </Panel>
                </>
              )}
            </div>
          )}

          {canBuild && (
            <div
              id="panel-rooms"
              role="tabpanel"
              aria-labelledby="tab-rooms"
              hidden={tab !== "rooms"}
              className="app-stack"
            >
              <Panel title="Rooms" description="Rooms and labs that periods can be placed in.">
                <DataTable
                  headers={["Room", "Type", "Capacity", "Building"]}
                  empty={rooms.length === 0}
                  emptyMessage="No rooms yet. Add the first room below."
                >
                  {rooms.map((room) => (
                    <tr key={room.room_id}>
                      <td>
                        <strong>{room.room_number}</strong>
                      </td>
                      <td>{ROOM_TYPE_LABEL[room.room_type ?? ""] ?? "—"}</td>
                      <td>{room.capacity ?? "—"}</td>
                      <td>{room.building ?? "—"}</td>
                    </tr>
                  ))}
                </DataTable>
              </Panel>
              {canManageStructure && (
                <Panel title="Add a room">
                  <Form onSubmit={createRoom} className="app-form">
                    <div className="app-form-grid">
                      <TextField
                        id="room-number"
                        label="Room name or number"
                        required
                        value={roomNumber}
                        onChange={(e) => setRoomNumber(e.target.value)}
                        placeholder="e.g. 12 or Physics Lab"
                      />
                      <TextField
                        id="room-capacity"
                        label="Seats"
                        type="number"
                        min="1"
                        max="10000"
                        value={roomCapacity}
                        onChange={(e) => setRoomCapacity(e.target.value)}
                      />
                      <SelectField
                        id="room-type"
                        label="Type"
                        value={roomType}
                        onChange={(e) => setRoomType(e.target.value)}
                      >
                        <option value="LECTURE_HALL">Classroom / lecture hall</option>
                        <option value="LAB">Lab</option>
                        <option value="AUDITORIUM">Auditorium</option>
                      </SelectField>
                    </div>
                    <div className="timetable-form-actions">
                      <Button type="submit" busy={busy} disabled={busy || !institutionId}>
                        Add room
                      </Button>
                    </div>
                  </Form>
                </Panel>
              )}
            </div>
          )}

          {canBuild && (
            <div
              id="panel-online"
              role="tabpanel"
              aria-labelledby="tab-online"
              hidden={tab !== "online"}
              className="app-stack"
            >
              <Panel
                title="Check an online class link"
                description="Students get a one-time access code for online periods. Enter it here to check that it opens the right meeting."
              >
                <Form onSubmit={accessMeeting} className="app-form">
                  <TextField
                    id="student-access-token"
                    label="Student access code"
                    required
                    value={studentAccessToken}
                    onChange={(e) => setStudentAccessToken(e.target.value)}
                  />
                  <div className="timetable-form-actions">
                    <Button type="submit" busy={busy} disabled={busy || !studentAccessToken}>
                      Check access
                    </Button>
                  </div>
                </Form>
                {accessUrl && (
                  <p>
                    <a href={accessUrl} target="_blank" rel="noopener noreferrer">
                      Open the meeting link
                    </a>
                  </p>
                )}
              </Panel>
            </div>
          )}
        </>
      )}

      {(canBuild || canSetOnline) &&
        (() => {
          const slot = slots.find((item) => item.timetable_slot_id === openSlotId);
          return (
            <Drawer
              isOpen={Boolean(slot)}
              onClose={() => setOpenSlotId("")}
              title={
                slot
                  ? subjectName(slot.course_offering_id) + " · " + sectionName(slot.section_id)
                  : "Period"
              }
              description={
                slot
                  ? DAYS[slot.day_of_week - 1] +
                    ", " +
                    slot.start_time.slice(0, 5) +
                    "–" +
                    slot.end_time.slice(0, 5) +
                    " · " +
                    (slot.teacher_name ?? "Teacher not set") +
                    " · " +
                    (slot.room_number ?? (slot.is_online ? "Online" : "No room"))
                  : undefined
              }
              size="sm"
            >
              {slot && (
                <>
                  {problemOf(slot) && (
                    <Notice tone="warning" inline>
                      {problemOf(slot)}
                    </Notice>
                  )}
                  {canBuild && slot.status === "DRAFT" && (
                    <>
                      <p className="app-hint">
                        Pick a new time: each choice says if the class is free then. You can also
                        drag the card to another cell.
                      </p>
                      {slotActions(slot)}
                    </>
                  )}
                  {canSetOnline && tenantId && (
                    <OnlinePeriodSettings
                      key={slot.timetable_slot_id}
                      tenantId={tenantId}
                      institutionId={institutionId}
                      slotId={slot.timetable_slot_id}
                      onChanged={() => void load()}
                    />
                  )}
                </>
              )}
            </Drawer>
          );
        })()}
      <ConfirmDialog
        isOpen={removeSlot !== null}
        onClose={() => setRemoveSlot(null)}
        onConfirm={() => {
          const slot = removeSlot;
          setRemoveSlot(null);
          setOpenSlotId("");
          if (slot) void removeProblemPeriod(slot.timetable_slot_id);
        }}
        title="Remove this period?"
        kicker="TIMETABLE"
        message="It is removed from the draft. You can add it again later."
        confirmLabel="Remove period"
        busy={busy}
      />
      {canBuild && (
        <Modal
          isOpen={periodOpen}
          onClose={() => setPeriodOpen(false)}
          kicker="TIMETABLE"
          title="Add a period"
          titleId="add-period-title"
          size="md"
          description="Choose what is taught, when, and where. It is saved as a draft until you publish it."
          footer={
            <>
              {!subjectAllocationId ? (
                <span className="app-note">Choose the subject and teacher to add the period.</span>
              ) : isOnline && !meetingUrl ? (
                <span className="app-note">Add the meeting link to add the period.</span>
              ) : null}
              <Button variant="secondary" onClick={() => setPeriodOpen(false)} disabled={busy}>
                Cancel
              </Button>
              <Button
                type="submit"
                form="add-period-form"
                busy={busy}
                disabled={
                  busy || !institutionId || !subjectAllocationId || (isOnline && !meetingUrl)
                }
              >
                Add period
              </Button>
            </>
          }
        >
          <Form id="add-period-form" onSubmit={createSlot} className="app-form">
            {canListAllocations ? (
              <SelectField
                id="period-allocation"
                label="Subject and teacher"
                required
                value={subjectAllocationId}
                onChange={(e) => {
                  setSubjectAllocationId(e.target.value);
                  const allocation = allocations.find(
                    (item) => item.subjectAllocationId === e.target.value,
                  );
                  if (allocation?.sectionId) setSectionId(allocation.sectionId);
                }}
                hint={
                  allocations.length === 0
                    ? "Nothing to choose yet. Open the Subject teachers tab and allocate a teacher to a subject first."
                    : "Greyed-out choices are already teaching at that time."
                }
              >
                <option value="">Choose subject and teacher</option>
                {allocations
                  .filter(
                    (item) =>
                      item.status === "ACTIVE" &&
                      (!sectionId || !item.sectionId || item.sectionId === sectionId),
                  )
                  // Best choice first: choices free at this time, then the subject with the fewest periods placed so far.
                  // Greyed-out (already teaching) choices go last.
                  .map((item) => ({
                    item,
                    conflict: allocationConflict(item),
                    placed: slots.filter((slot) => slot.subject_allocation_id === item.subjectAllocationId).length,
                  }))
                  .sort(
                    (a, b) =>
                      Number(Boolean(a.conflict)) - Number(Boolean(b.conflict)) ||
                      a.placed - b.placed ||
                      allocationLabel(a.item).localeCompare(allocationLabel(b.item)),
                  )
                  .map(({ item, conflict }) => {
                    return (
                      <option
                        key={item.subjectAllocationId}
                        value={item.subjectAllocationId}
                        disabled={Boolean(conflict)}
                        title={conflict?.reason}
                      >
                        {allocationLabel(item)}
                        {conflict ? " — " + conflict.reason : ""}
                      </option>
                    );
                  })}
              </SelectField>
            ) : (
              <TextField
                id="period-allocation"
                label="Subject allocation reference"
                required
                value={subjectAllocationId}
                onChange={(e) => setSubjectAllocationId(e.target.value)}
                hint="You can't browse allocations with your role. Enter the reference your institution gave you."
              />
            )}
            <SelectField
              id="period-day"
              label="Day"
              value={day}
              onChange={(e) => setDay(e.target.value)}
            >
              {DAYS.map((name, index) => (
                <option key={name} value={index + 1}>
                  {name}
                </option>
              ))}
            </SelectField>
            <div className="app-form-grid">
              <TextField
                id="period-start"
                label="Starts"
                type="time"
                value={start}
                onChange={(e) => setStart(e.target.value)}
              />
              <TextField
                id="period-end"
                label="Ends"
                type="time"
                value={end}
                onChange={(e) => setEnd(e.target.value)}
              />
            </div>
            <SelectField
              id="period-room"
              label="Room"
              value={roomId}
              onChange={(e) => setRoomId(e.target.value)}
              hint="Rooms already booked at this time are greyed out."
            >
              <option value="">No room / online</option>
              {rooms.map((item) => {
                const conflict = roomConflict(item.room_id);
                return (
                  <option
                    key={item.room_id}
                    value={item.room_id}
                    disabled={Boolean(conflict)}
                    title={conflict?.reason}
                  >
                    {item.room_number}
                    {item.building ? " · " + item.building : ""}
                    {conflict ? " — " + conflict.reason : ""}
                  </option>
                );
              })}
            </SelectField>
            <CheckboxField
              id="period-online"
              label="This is an online period"
              checked={isOnline}
              onChange={(e) => setIsOnline(e.target.checked)}
            />
            {isOnline && (
              <div className="app-form-grid">
                <TextField
                  id="period-meeting-url"
                  label="Meeting link"
                  type="url"
                  required
                  placeholder="https://"
                  value={meetingUrl}
                  onChange={(e) => setMeetingUrl(e.target.value)}
                />
                <SelectField
                  id="period-provider"
                  label="Meeting app"
                  value={meetingProvider}
                  onChange={(e) => setMeetingProvider(e.target.value)}
                >
                  <option value="ZOOM">Zoom</option>
                  <option value="GOOGLE_MEET">Google Meet</option>
                  <option value="MS_TEAMS">Microsoft Teams</option>
                </SelectField>
                <TextField
                  id="period-occurrence"
                  label="Class date"
                  type="date"
                  required
                  hint={"Must be a " + DAYS[Number(day) - 1] + "."}
                  value={occurrenceDate}
                  onChange={(e) => {
                    setOccurrenceDate(e.target.value);
                    if (e.target.value) setTokenExpiry(e.target.value + "T23:59");
                  }}
                />
                <TextField
                  id="period-token-expiry"
                  label="Student code expires"
                  type="datetime-local"
                  value={tokenExpiry}
                  onChange={(e) => setTokenExpiry(e.target.value)}
                />
              </div>
            )}
            <Button
              variant="tertiary"
              size="sm"
              onClick={() => setPeriodMore((value) => !value)}
              aria-expanded={periodMore}
            >
              {periodMore ? "Hide more options" : "More options"}
            </Button>
            {periodMore && (
              <div className="app-form-grid">
                <TextField
                  id="period-number"
                  label="Period number"
                  type="number"
                  min="1"
                  max="20"
                  required
                  value={periodNo}
                  onChange={(e) => setPeriodNo(e.target.value)}
                />
                <TextField
                  id="period-valid-from"
                  label="Starts from"
                  type="date"
                  required
                  min={sessions.find((item) => item.academicSessionId === sessionId)?.startDate}
                  max={sessions.find((item) => item.academicSessionId === sessionId)?.endDate}
                  hint="Must be inside the chosen school year."
                  value={validFrom}
                  onChange={(e) => setValidFrom(e.target.value)}
                />
                <TextField
                  id="period-valid-to"
                  label="Until (optional)"
                  type="date"
                  min={validFrom}
                  max={sessions.find((item) => item.academicSessionId === sessionId)?.endDate}
                  value={validTo}
                  onChange={(e) => setValidTo(e.target.value)}
                />
              </div>
            )}
          </Form>
        </Modal>
      )}
    </div>
  );
}
