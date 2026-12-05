import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent, DragEvent } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import {
  Badge,
  Button,
  CheckboxField,
  DataTable,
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
} from "../../institution-admin/api/institutionService";
import { sectionDisplayLabel } from "../../institution-admin/lib/sectionLabel";
import {
  academicService,
  type SubjectAllocationItem,
} from "../../institution-admin/api/academicService";
import { TimetableGenerationPanel } from "../components/TimetableGenerationPanel";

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

export default function TimetableGridView() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const { canAny } = useTenantAccess();
  const canBuild = canAny(["TIMETABLE_BUILD"]);
  const canListAllocations = canAny(["SUBJECT_ALLOCATE"]);
  const canManageStructure = canAny(["STRUCTURE_MANAGE"]);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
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
  const [conflictSlots, setConflictSlots] = useState<Slot[]>([]);
  const [roomId, setRoomId] = useState("");
  const [day, setDay] = useState("1");
  const [start, setStart] = useState("09:00");
  const [end, setEnd] = useState("10:00");
  const [validFrom, setValidFrom] = useState(new Date().toISOString().slice(0, 10));
  const [validTo, setValidTo] = useState("");
  const [roomNumber, setRoomNumber] = useState("");
  const [roomCapacity, setRoomCapacity] = useState("40");
  const [roomType, setRoomType] = useState("LECTURE_HALL");
  const [isOnline, setIsOnline] = useState(false);
  const [meetingUrl, setMeetingUrl] = useState("");
  const [meetingProvider, setMeetingProvider] = useState("ZOOM");
  const [occurrenceDate, setOccurrenceDate] = useState(new Date().toISOString().slice(0, 10));
  const [tokenExpiry, setTokenExpiry] = useState(() =>
    new Date(Date.now() + 7 * 86400000).toISOString().slice(0, 16),
  );
  const [dragged, setDragged] = useState<Slot | null>(null);
  const [toast, setToast] = useState("");
  const [feedback, setFeedback] = useState("");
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
            "Already allocated to this class at " +
            sameClass.start_time.slice(0, 5) +
            "–" +
            sameClass.end_time.slice(0, 5),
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
        if (!institutionId && available.length === 1) setInstitutionId(available[0].institutionId);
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
        : Promise.resolve([] as SectionItem[]),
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
        if (!sessionId && sessionRows.length === 1) setSessionId(sessionRows[0].academicSessionId);
        if (!sectionId && sectionRows.length === 1) setSectionId(sectionRows[0].sectionId);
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
      setSlots(res.data);
      setFeedback("");
    } catch (e) {
      setFeedback(getApiErrorMessage(e));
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
          setFeedback(
            "Draft timetable slot created. One-time student meeting token: " +
              meeting.data.accessToken,
          );
        } catch {
          setFeedback(
            "Draft timetable slot created, but the online meeting link could not be saved. Open the period and add the meeting link again.",
          );
        }
      } else setFeedback("Draft timetable slot created.");
      setPeriodOpen(false);
      await load();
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
    setBusy(true);
    setFeedback("");
    setToast("");
    try {
      await api.post(
        "/api/tenants/" + tenantId + "/timetable/slots/" + slot.timetable_slot_id + "/publish",
        {},
        { params: { institutionId } },
      );
      setFeedback("Timetable slot published.");
      await load();
    } catch (e) {
      setToast(getApiErrorMessage(e));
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
      setFeedback("Online meeting access verified.");
    } catch (e) {
      setFeedback(getApiErrorMessage(e));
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
      setFeedback(
        "The teacher was allocated to the subject. You can now choose it when you add a period.",
      );
    } catch (e) {
      setFeedback(getApiErrorMessage(e) + " Check the subject, class and teacher, then try again.");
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
      setFeedback(
        getApiErrorMessage(e) +
          " Next, check that you have structure-management access and try again. Contact your institution Admin or EDU 360 support if access is missing.",
      );
    } finally {
      setBusy(false);
    }
  }
  function dropOn(dayOfWeek: number, time: string, event: DragEvent<HTMLElement>) {
    event.preventDefault();
    if (dragged) moveSlot(dragged, dayOfWeek, time);
    setDragged(null);
  }
  /** Moves a draft period to another day or time. Used by drag-and-drop and by the Move control. */
  function moveSlot(moving: Slot, dayOfWeek: number, time: string) {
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
    const clashes = slots.some((slot) => {
      const dateOverlap =
        (!moving.valid_to || moving.valid_to >= slot.valid_from) &&
        (!slot.valid_to || slot.valid_to >= moving.valid_from);
      const teacherClash = Boolean(moving.teacher_id && slot.teacher_id === moving.teacher_id);
      const roomClash = Boolean(moving.room_id && slot.room_id === moving.room_id);
      return (
        slot.timetable_slot_id !== moving.timetable_slot_id &&
        slot.day_of_week === dayOfWeek &&
        dateOverlap &&
        (teacherClash || roomClash) &&
        startAt < slot.end_time &&
        newEnd > slot.start_time
      );
    });
    if (clashes)
      setToast(
        "Potential clash detected. The current database may reject this move; review the conflict before retrying.",
      );
    const clashWarning = clashes
      ? "Clash warning: this move overlaps an existing teacher or room booking. The timetable rule allows the change; review the warning before publishing."
      : "";
    void api
      .put("/api/tenants/" + tenantId + "/timetable/slots/" + moving.timetable_slot_id, {
        institutionId,
        dayOfWeek,
        periodNo: moving.period_no,
        startTime: startAt,
        endTime: newEnd,
        roomId: moving.room_id,
      })
      .then(() => {
        setToast(clashWarning);
        setFeedback("Draft timetable slot moved.");
        void load();
      })
      .catch((e: unknown) => {
        const failure = e as { response?: { data?: { code?: string; message?: string } } };
        const code = failure.response?.data?.code ?? "";
        setToast(
          code.includes("TEACHER_DOUBLE_BOOKED")
            ? "Teacher is already scheduled. The current database constraint blocks this move."
            : code.includes("ROOM_OCCUPIED")
              ? "Room is already booked. The current database constraint blocks this move."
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
    void Promise.allSettled([
      institutionService.listSubjects(tenantId, institutionId),
      institutionService.listCourseOfferings(tenantId, institutionId),
      staffService.teacherLookup(tenantId, institutionId, "SUBJECT_ALLOCATE"),
      institutionService.listSchoolClasses(tenantId, institutionId),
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
  const sectionName = (id: string | null) =>
    id
      ? (sections.find((item) => item.sectionId === id)?.sectionName ?? "Class")
      : "Elective group";
  const subjectName = (offeringId: string) => subjectByOffering.get(offeringId) ?? "Subject";
  const allocationLabel = (allocation: SubjectAllocationItem) =>
    subjectName(allocation.courseOfferingId) +
    " · " +
    sectionName(allocation.sectionId) +
    " · " +
    (teacherByAssignment.get(allocation.staffAssignmentId) ?? "Teacher");

  // ---- layout state
  type TimetableTab = "week" | "teachers" | "rooms" | "online";
  const [tab, setTab] = useState<TimetableTab>("week");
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
  const dayCount = slots.some((slot) => slot.day_of_week === 7) ? 7 : 6;
  const plusHour = (time: string) => {
    const total = Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5)) + 60;
    return (
      String(Math.min(23, Math.floor(total / 60))).padStart(2, "0") +
      ":" +
      String(total % 60).padStart(2, "0")
    );
  };
  function openAddPeriod(dayNumber?: number, time?: string) {
    if (dayNumber) setDay(String(dayNumber));
    if (time) {
      setStart(time);
      setEnd(plusHour(time));
      setPeriodNo(String(Math.max(1, timeRows.indexOf(time) + 1)));
    }
    setPeriodOpen(true);
  }

  // A slot clashes when another slot of the same session overlaps it in time and shares its teacher or room.
  const clashOf = (slot: Slot) =>
    conflictSlots.some(
      (other) =>
        other.timetable_slot_id !== slot.timetable_slot_id &&
        other.day_of_week === slot.day_of_week &&
        (!slot.valid_to || slot.valid_to >= other.valid_from) &&
        (!other.valid_to || other.valid_to >= slot.valid_from) &&
        slot.start_time < other.end_time &&
        slot.end_time > other.start_time &&
        ((Boolean(slot.teacher_id) && slot.teacher_id === other.teacher_id) ||
          (Boolean(slot.room_id) && slot.room_id === other.room_id)),
    );
  const draftSlots = slots.filter((slot) => slot.status === "DRAFT");
  async function publishAllDrafts() {
    if (!tenantId || draftSlots.length === 0) return;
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
      setFeedback(done + (done === 1 ? " period was" : " periods were") + " published.");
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
  const slotCard = (slot: Slot) => (
    <div
      className={
        "timetable-slot-card" +
        (slot.status === "DRAFT"
          ? " timetable-slot-card--draft timetable-slot-card--movable"
          : " timetable-slot-card--published") +
        (clashOf(slot) ? " timetable-slot-card--clash" : "")
      }
      key={slot.timetable_slot_id}
      draggable={slot.status === "DRAFT"}
      onDragStart={() => setDragged(slot)}
      title={
        clashOf(slot)
          ? "Clash: this teacher or room is booked at the same time elsewhere."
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
        {slot.is_online ? " Online" : ""}
      </span>
      {canBuild && slot.status === "DRAFT" && (
        <>
          <SelectField
            id={"move-" + slot.timetable_slot_id}
            label="Move to day"
            value={String(slot.day_of_week)}
            disabled={busy}
            onChange={(e) => moveSlot(slot, Number(e.target.value), slot.start_time.slice(0, 5))}
          >
            {DAYS.slice(0, dayCount).map((name, index) => (
              <option key={name} value={index + 1}>
                {name}
              </option>
            ))}
          </SelectField>
          <Button
            size="sm"
            variant="secondary"
            disabled={busy}
            onClick={() => void publishSlot(slot)}
          >
            Publish
          </Button>
        </>
      )}
    </div>
  );
  return (
    <div className="app-page">
      <PageHeader
        title="Timetable"
        description={
          canBuild
            ? "Plan the weekly timetable for each class. Choose a class, teacher or room, then click an empty slot to add a period. Periods stay as drafts until you publish them."
            : "View the published weekly timetable. Choose a class, teacher or room to see its periods for the week."
        }
        actions={
          canBuild ? (
            <Button onClick={() => openAddPeriod()} disabled={!institutionId}>
              + Add period
            </Button>
          ) : (
            <Badge tone="info">View only</Badge>
          )
        }
      />
      {!canBuild && (
        <Notice tone="info">
          You can view the published timetable for your own classes. Adding, moving and publishing
          periods is for the College Admin, School Admin, Head of Department and Department
          Coordinator.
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
          <SelectField
            id="timetable-view"
            label="Show by"
            value={viewMode}
            onChange={(e) => setViewMode(e.target.value as "SECTION" | "TEACHER" | "ROOM")}
          >
            <option value="SECTION">Class</option>
            <option value="TEACHER">Teacher</option>
            <option value="ROOM">Room</option>
          </SelectField>
          {viewMode === "SECTION" && canManageStructure && (
            <SelectField
              id="timetable-section"
              label="Class / section"
              value={sectionId}
              onChange={(e) => setSectionId(e.target.value)}
            >
              <option value="">All classes</option>
              {sections.map((item) => (
                <option key={item.sectionId} value={item.sectionId}>
                  {sectionDisplayLabel(item, schoolClasses)}
                </option>
              ))}
            </SelectField>
          )}
          {viewMode === "TEACHER" && (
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
          {viewMode === "ROOM" && (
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
        {moreFilters && (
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
              hint="Leave empty to see everything that applies today."
            />
          </div>
        )}
      </section>

      {optionsLoading && (
        <div role="status" aria-busy="true">
          <span className="sr-only">Loading timetable setup…</span>
          <SkeletonCard />
        </div>
      )}
      {optionsError && <Notice tone="danger">{optionsError}</Notice>}
      {feedback && (
        <Notice tone="info" onDismiss={() => setFeedback("")}>
          {feedback}
        </Notice>
      )}
      {toast && (
        <Notice tone="danger" onDismiss={() => setToast("")}>
          {toast}
        </Notice>
      )}

      <Tabs
        ariaLabel="Timetable sections"
        items={[
          { id: "week", label: "Weekly timetable" },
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
                (sessions.find((item) => item.academicSessionId === sessionId)?.sessionLabel ?? "")
              : "")
          }
          action={
            canBuild && draftSlots.length > 0 ? (
              <Button size="sm" busy={busy} disabled={busy} onClick={() => void publishAllDrafts()}>
                {"Publish " + draftSlots.length + (draftSlots.length === 1 ? " draft" : " drafts")}
              </Button>
            ) : undefined
          }
        >
          <ul className="timetable-legend" aria-label="What the colours mean">
            <li>
              <span className="timetable-legend__swatch timetable-legend__swatch--draft" />
              Draft: not visible to students yet
            </li>
            <li>
              <span className="timetable-legend__swatch timetable-legend__swatch--published" />
              Published
            </li>
            <li>
              <span className="timetable-legend__swatch timetable-legend__swatch--clash" />
              Clash: a teacher or room is double-booked
            </li>
          </ul>
          {narrow ? (
            <div className="timetable-days">
              {slotsLoading ? (
                <SkeletonCard />
              ) : (
                DAYS.slice(0, dayCount).map((name, index) => {
                  const daySlots = slots
                    .filter((slot) => slot.day_of_week === index + 1)
                    .sort((x, y) => x.start_time.localeCompare(y.start_time));
                  return (
                    <section key={name} className="timetable-day" aria-label={name}>
                      <h3 className="timetable-day__title">{name}</h3>
                      {daySlots.map((slot) => (
                        <div key={slot.timetable_slot_id} className="timetable-day__slot">
                          <span className="timetable-day__time">{slot.start_time.slice(0, 5)}</span>
                          {slotCard(slot)}
                        </div>
                      ))}
                      {daySlots.length === 0 && <p className="timetable-day__empty">No periods</p>}
                      {canBuild && institutionId && (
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
                    <th scope="col">Time</th>
                    {DAYS.slice(0, dayCount).map((name) => (
                      <th scope="col" key={name}>
                        {name}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {slotsLoading ? (
                    <tr>
                      <td colSpan={dayCount + 1}>
                        <SkeletonCard />
                      </td>
                    </tr>
                  ) : (
                    timeRows.map((time) => (
                      <tr key={time}>
                        <th scope="row">{time}</th>
                        {DAYS.slice(0, dayCount).map((name, index) => {
                          const cell = byCell.get(index + 1 + "-" + time) ?? [];
                          return (
                            <td
                              key={name}
                              onDragOver={(e) => e.preventDefault()}
                              onDrop={(e) => dropOn(index + 1, time, e)}
                            >
                              {cell.map((slot) => slotCard(slot))}
                              {canBuild && cell.length === 0 && institutionId && (
                                <button
                                  type="button"
                                  className="timetable-add-cell"
                                  aria-label={"Add a period on " + name + " at " + time}
                                  onClick={() => openAddPeriod(index + 1, time)}
                                >
                                  <span aria-hidden="true">+</span>
                                </button>
                              )}
                            </td>
                          );
                        })}
                      </tr>
                    ))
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
          <details className="timetable-auto">
            <summary>
              <strong>Build a draft timetable automatically</strong>
              <span>
                Optional. Instead of adding periods one by one, tell the system how many periods
                each subject needs and when teachers are free. It proposes a draft; nothing goes
                live until you review and publish it.
              </span>
            </summary>
            <TimetableGenerationPanel
              tenantId={tenantId}
              institutionId={institutionId}
              academicSessionId={sessionId}
              allocations={allocations.map((item) => ({ ...item, label: allocationLabel(item) }))}
              sections={sections}
              onRefresh={() => {
                void load();
              }}
            />
          </details>
        )}
      </div>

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
                <form onSubmit={allocateTeacher} className="app-form">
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
                      {sections.map((item) => (
                        <option key={item.sectionId} value={item.sectionId}>
                          {sectionDisplayLabel(item, schoolClasses)}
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
                        busy || !institutionId || !allocOffering || !allocSection || !allocTeacher
                      }
                    >
                      Allocate teacher
                    </Button>
                  </div>
                </form>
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
              <form onSubmit={createRoom} className="app-form">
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
              </form>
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
            <form onSubmit={accessMeeting} className="app-form">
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
            </form>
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
          <form id="add-period-form" onSubmit={createSlot} className="app-form">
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
                  .map((item) => {
                    const conflict = allocationConflict(item);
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
                  value={occurrenceDate}
                  onChange={(e) => setOccurrenceDate(e.target.value)}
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
                  value={validFrom}
                  onChange={(e) => setValidFrom(e.target.value)}
                />
                <TextField
                  id="period-valid-to"
                  label="Until (optional)"
                  type="date"
                  min={validFrom}
                  value={validTo}
                  onChange={(e) => setValidTo(e.target.value)}
                />
              </div>
            )}
          </form>
        </Modal>
      )}
    </div>
  );
}
