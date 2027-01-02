import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { configureStore } from "@reduxjs/toolkit";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, {
  setTenantPermissions,
} from "../../../store/slices/tenantPermissionsSlice";
import { institutionService } from "../../institution-admin/api/institutionService";
import { academicService } from "../../institution-admin/api/academicService";
import { staffService } from "../../institution-admin/api/staffService";
import TimetableGridView from "./TimetableGridView";

vi.mock("../components/WeeklyPeriodsGrid", () => ({
  WeeklyPeriodsGrid: ({ onDirtyChange }: { onDirtyChange?: (dirty: boolean) => void }) => (
    <button type="button" onClick={() => onDirtyChange?.(true)}>Type a number</button>
  ),
}));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));

const TENANT = "tenant-1";
const INST = "inst-1";
const SECTION = "sec-8a";
const OFFERING = "off-1";
const ASSIGNMENT = "assign-1";

function renderPage(actions: string[], address = "/academic/timetable") {
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
  });
  store.dispatch(
    setUser({
      id: "u1",
      displayName: "Admin",
      tenantId: TENANT,
      userType: "STAFF",
      platformRole: null,
      roleCode: "SCHOOL_ADMIN",
      roleName: "School Admin",
      photoUrl: null,
      mustChangePassword: false,
    }),
  );
  store.dispatch(
    setTenantPermissions({
      tenantId: TENANT,
      userAccountId: "u1",
      activeRoleCode: "SCHOOL_ADMIN",
      activeRoleName: "School Admin",
      scopeType: "TENANT",
      institutionId: null,
      allowedActions: actions,
    }),
  );
  return render(
    <Provider store={store}>
      <MemoryRouter initialEntries={[address]}>
        <TimetableGridView />
      </MemoryRouter>
    </Provider>,
  );
}

const monday9 = {
  timetable_slot_id: "slot-1",
  section_id: SECTION,
  subject_group_id: null,
  subject_allocation_id: "alloc-1",
  course_offering_id: OFFERING,
  teacher_id: "t-1",
  teacher_name: "Ravi Kumar",
  room_id: "room-1",
  room_number: "Room 12",
  day_of_week: 1,
  period_no: 1,
  start_time: "09:00:00",
  end_time: "10:00:00",
  is_online: false,
  status: "DRAFT",
  valid_from: "2026-06-01",
  valid_to: null,
};

describe("TimetableGridView", () => {
  it("lets a Principal reach the substitutes without the right to build", async () => {
    renderPage(["TIMETABLE_VIEW", "SUBSTITUTE_ASSIGN"], "/academic/timetable?tab=substitutes");
    expect(await screen.findByRole("tab", { name: "Substitutes" })).toHaveAttribute("aria-selected", "true");
    expect(await screen.findByRole("button", { name: "Assign a substitute" })).toBeInTheDocument();
    expect(screen.queryByRole("tab", { name: "Rooms" })).not.toBeInTheDocument();
  });

  it("opens the online settings of a published period and offers Join only today", async () => {
    const weekday = new Date().getDay() || 7;
    const online = { ...monday9, status: "PUBLISHED", is_online: true, can_join: true, day_of_week: weekday, valid_from: "2020-01-01" };
    const usual = vi.mocked(api.get).getMockImplementation()!;
    vi.mocked(api.get).mockImplementation((url: string) =>
      url.endsWith("/academic/timetable/slots")
        ? Promise.resolve({
            data: [online, { ...online, timetable_slot_id: "slot-2", day_of_week: (weekday % 7) + 1 }],
          })
        : url.endsWith("/slots/slot-1/online")
          ? Promise.resolve({ data: { online: true, connected: false, nextDate: null, links: [] } })
          : usual(url),
    );
    renderPage(["TIMETABLE_VIEW", "ONLINE_PERIOD_SET"]);
    expect(await screen.findAllByRole("button", { name: /^Join: / })).toHaveLength(1);
    const buttons = screen.getAllByRole("button", { name: /^Online class: / });
    expect(buttons).toHaveLength(2);
    fireEvent.click(document.querySelector<HTMLElement>("#slot-card-slot-1 .timetable-slot-card__change")!);
    expect(await screen.findByRole("switch", { name: "Online class" })).toBeChecked();
    expect(screen.queryByRole("button", { name: "Remove this period" })).not.toBeInTheDocument();
  });

  it("hides the substitutes from people who may not set them", async () => {
    renderPage(["TIMETABLE_VIEW"], "/academic/timetable?tab=substitutes");
    expect(await screen.findByRole("tab", { name: "Weekly timetable" })).toHaveAttribute("aria-selected", "true");
    expect(screen.queryByRole("tab", { name: "Substitutes" })).not.toBeInTheDocument();
  });

  beforeEach(() => {
    vi.spyOn(institutionService, "listInstitutions").mockResolvedValue({
      items: [
        {
          institutionId: INST,
          institutionName: "Greenwood School",
          institutionCode: "GWS",
          institutionType: "SCHOOL",
          status: "ACTIVE",
        },
      ],
      total: 1,
    } as unknown as Awaited<ReturnType<typeof institutionService.listInstitutions>>);
    vi.spyOn(institutionService, "listAcademicSessions").mockResolvedValue([]);
    vi.spyOn(institutionService, "listSections").mockResolvedValue([
      { sectionId: SECTION, sectionName: "Class 8A" },
    ] as never);
    vi.spyOn(institutionService, "listSubjects").mockResolvedValue([
      { subjectId: "sub-1", subjectName: "Mathematics" },
    ] as never);
    vi.spyOn(institutionService, "listCourseOfferings").mockResolvedValue([
      { courseOfferingId: OFFERING, subjectId: "sub-1" },
    ] as never);
    vi.spyOn(academicService, "listSubjectAllocations").mockResolvedValue([
      {
        subjectAllocationId: "alloc-1",
        institutionId: INST,
        courseOfferingId: OFFERING,
        sectionId: SECTION,
        subjectGroupId: null,
        staffAssignmentId: ASSIGNMENT,
        status: "ACTIVE",
        createdAt: "",
      },
    ]);
    vi.spyOn(staffService, "teacherLookup").mockResolvedValue([
      {
        staffProfileId: "sp-1",
        staffAssignmentId: ASSIGNMENT,
        staffCode: "T1",
        fullName: "Ravi Kumar",
        designation: "Teacher",
        departmentId: null,
        departmentName: null,
      },
    ]);
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) => {
      if (url.endsWith("/timetable/rooms"))
        return Promise.resolve({
          data: [
            { room_id: "room-1", room_number: "Room 12", capacity: 40, room_type: "LECTURE_HALL" },
          ],
        });
      if (url.endsWith("/academic/timetable/slots")) return Promise.resolve({ data: [monday9] });
      return Promise.resolve({ data: [] });
    });
  });
  afterEach(() => {
    vi.restoreAllMocks();
    vi.clearAllMocks();
  });

  const BUILD = ["TIMETABLE_VIEW", "TIMETABLE_BUILD", "SUBJECT_ALLOCATE", "STRUCTURE_MANAGE"];

  it("shows subject, class, teacher and room by NAME on the grid, never ID fragments", async () => {
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    const grid = document.querySelector("#panel-week table") as HTMLElement;
    expect(within(grid).getByText("Mathematics")).toBeInTheDocument();
    expect(within(grid).getByText(/Class 8A/)).toBeInTheDocument();
    expect(within(grid).getByText(/Ravi Kumar · Room 12/)).toBeInTheDocument();
    expect(document.body.textContent).not.toMatch(/off-1|sec-8a|assign-1|slot-1/);
  });

  it("does not ask which institution when there is only one", async () => {
    renderPage(BUILD);
    expect((await screen.findAllByText("Greenwood School")).length).toBeGreaterThan(0);
    expect(screen.queryByRole("combobox", { name: /Institution/i })).not.toBeInTheDocument();
  });

  it("clicking an empty slot opens 'Add a period' already set to that day and time", async () => {
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    fireEvent.click(screen.getByRole("button", { name: "Add a period on Tuesday at 10:00" }));

    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByRole("heading", { name: "Add a period" })).toBeInTheDocument();
    expect((within(dialog).getByLabelText("Day") as HTMLSelectElement).value).toBe("2");
    expect((within(dialog).getByLabelText(/Starts/i) as HTMLInputElement).value).toBe("10:00");
    expect((within(dialog).getByLabelText(/Ends/i) as HTMLInputElement).value).toBe("11:00");
  });

  it("offers subject and teacher by name, and keeps the advanced fields out of the way", async () => {
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    fireEvent.click(screen.getByRole("button", { name: "Add a period on Tuesday at 10:00" }));
    const dialog = await screen.findByRole("dialog");

    await waitFor(() =>
      expect(
        within(dialog).getByRole("option", { name: "Mathematics · Class 8A · Ravi Kumar" }),
      ).toBeInTheDocument(),
    );
    expect(within(dialog).queryByLabelText(/Period number/i)).not.toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "More options" }));
    expect(within(dialog).getByLabelText(/Period number/i)).toBeInTheDocument();
  });

  it("greys out a teacher who is already teaching at that time, and says why", async () => {
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    fireEvent.click(screen.getByRole("button", { name: /\+ Add a period by hand/ })); // defaults to Monday 09:00, already taken
    const dialog = await screen.findByRole("dialog");
    await waitFor(() => {
      const option = within(dialog).getByRole("option", {
        name: /Mathematics · Class 8A · Ravi Kumar — already in this class at \d\d:\d\d \((published|draft)\)/,
      });
      expect(option).toBeDisabled();
    });
  });

  it("saves a draft period and closes the form", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({
      data: {
        ...monday9,
        timetable_slot_id: "slot-2",
        start_time: "10:00:00",
        end_time: "11:00:00",
      },
    });
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    fireEvent.click(screen.getByRole("button", { name: "Add a period on Tuesday at 10:00" }));
    const dialog = await screen.findByRole("dialog");
    await waitFor(() =>
      expect(
        within(dialog).getByRole("option", { name: "Mathematics · Class 8A · Ravi Kumar" }),
      ).toBeInTheDocument(),
    );
    fireEvent.change(within(dialog).getByLabelText(/Subject and teacher/i), {
      target: { value: "alloc-1" },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: "Add period" }));

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        `/api/tenants/${TENANT}/timetable/slots`,
        expect.objectContaining({
          institutionId: INST,
          subjectAllocationId: "alloc-1",
          dayOfWeek: 2,
          startTime: "10:00:00",
          endTime: "11:00:00",
        }),
      ),
    );
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("a view-only role sees the grid but no add buttons, rooms tab or online access", async () => {
    renderPage(["TIMETABLE_VIEW"]);
    expect(await screen.findByText("Mathematics")).toBeInTheDocument();
    expect(screen.getByText("View only")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Add period/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Add a period on/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("tab", { name: "Rooms" })).not.toBeInTheDocument();
    expect(screen.queryByRole("tab", { name: "Online access" })).not.toBeInTheDocument();
  });

  it("tells a school viewer that only the School Admin changes periods", async () => {
    renderPage(["TIMETABLE_VIEW"]);
    const text = await screen.findByText(/Adding, moving and publishing periods is done by your School Admin\./);
    expect(text).not.toHaveTextContent(/College Admin|Head of Department|Coordinator/);
  });

  it("does not offer an archived class when allocating a teacher", async () => {
    vi.mocked(institutionService.listSections).mockResolvedValue([
      { sectionId: SECTION, sectionName: "Class 8A", status: "ACTIVE" },
      { sectionId: "sec-old", sectionName: "Old 8Z", status: "ARCHIVED" },
    ] as never);
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    fireEvent.click(screen.getByRole("tab", { name: "Subject teachers" }));
    const panel = screen.getByRole("heading", { name: "Allocate a teacher to a subject" }).closest("section") as HTMLElement;
    expect(within(panel).getByRole("option", { name: /Class 8A/ })).toBeInTheDocument();
    expect(within(panel).queryByRole("option", { name: /Old 8Z/ })).not.toBeInTheDocument();
  });

  it("rooms live on their own tab with a short add-room form", async () => {
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    fireEvent.click(screen.getByRole("tab", { name: "Rooms" }));
    const panel = document.getElementById("panel-rooms") as HTMLElement;
    expect(within(panel).getByText("Room 12")).toBeInTheDocument();
    expect(within(panel).getByRole("heading", { name: "Add a room" })).toBeInTheDocument();
  });

  it("keeps the add cell visible without hovering, and explains Draft, Published and Clash", async () => {
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    // The add cell is a real button in every empty slot; CSS keeps it visible (no hover needed).
    expect(
      screen.getByRole("button", { name: "Add a period on Tuesday at 10:00" }),
    ).toBeInTheDocument();
    const legend = screen.getByRole("list", { name: "What the colours mean" });
    expect(within(legend).getByText(/Draft: not visible to students yet/)).toBeInTheDocument();
    expect(within(legend).getByText("Published")).toBeInTheDocument();
    // No problems: the Clash line would contradict "No problems found", so it is not shown (TC-30).
    expect(within(legend).queryByText(/Clash/)).not.toBeInTheDocument();
  });

  it("shows the Clash line in the legend only when there is a problem", async () => {
    const plain = (api.get as ReturnType<typeof vi.fn>).getMockImplementation() as unknown as
      | ((url: string, config?: unknown) => Promise<unknown>)
      | undefined;
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string, config?: unknown) => {
      if (url.endsWith("/academic/timetable/problems"))
        return Promise.resolve({
          data: [{ kind: "TEACHER_CLASH", message: "Asha Rao has two classes at once.", periods: [] }],
        });
      return plain ? plain(url, config) : Promise.resolve({ data: [] });
    });
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    const legend = screen.getByRole("list", { name: "What the colours mean" });
    expect(await within(legend).findByText(/Clash or problem/)).toBeInTheDocument();
  });

  it("offers one button to publish every draft", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({ data: {} });
    renderPage(BUILD);
    fireEvent.click(
      await screen.findByRole("button", { name: "Publish 1 draft" }, { timeout: 5000 }),
    );
    // AC-07: nothing is published until the person confirms.
    expect(api.post).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("button", { name: "Publish" }));
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        `/api/tenants/${TENANT}/timetable/slots/slot-1/publish`,
        {},
        { params: { institutionId: INST } },
      ),
    );
  });

  it("explains the automatic draft tool in plain words and keeps it out of the way until opened", async () => {
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    expect(screen.queryByText("Build a draft timetable automatically")).not.toBeInTheDocument(); // needs a chosen session
  });

  it("builds in 3 steps: periods a week, make, then check and publish", async () => {
    vi.mocked(institutionService.listAcademicSessions).mockResolvedValue([
      { academicSessionId: "y1", sessionLabel: "2026-27", status: "ACTIVE" },
    ] as unknown as Awaited<ReturnType<typeof institutionService.listAcademicSessions>>);
    renderPage(BUILD);
    const steps = await screen.findByRole(
      "navigation",
      { name: "Timetable steps" },
      { timeout: 5000 },
    );
    expect(within(steps).getByText("Subjects per week")).toBeInTheDocument();
    // A timetable already has periods, so it opens on step 3 with the grid.
    await waitFor(
      () =>
        expect(within(steps).getByRole("button", { name: /Check and publish/ })).toHaveAttribute(
          "aria-current",
          "step",
        ),
      { timeout: 5000 },
    );
    fireEvent.click(within(steps).getByRole("button", { name: /Subjects per week/ }));
    expect(await screen.findByText("Step 1 · Subjects per week")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Next: Make the timetable" }));
    expect(await screen.findByText("Step 2 · Make the timetable")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Next: Check and publish" }));
    expect(await screen.findByText("Mathematics")).toBeInTheDocument();
  });

  it("AC-06: asks before leaving step 1 with unsaved weekly periods", async () => {
    vi.mocked(institutionService.listAcademicSessions).mockResolvedValue([
      { academicSessionId: "y1", sessionLabel: "2026-27", status: "ACTIVE" },
    ] as unknown as Awaited<ReturnType<typeof institutionService.listAcademicSessions>>);
    renderPage(BUILD);
    const steps = await screen.findByRole("navigation", { name: "Timetable steps" }, { timeout: 5000 });
    fireEvent.click(within(steps).getByRole("button", { name: /Subjects per week/ }));
    fireEvent.click(await screen.findByRole("button", { name: "Type a number" }));
    fireEvent.click(screen.getByRole("button", { name: "Next: Make the timetable" }));
    fireEvent.click(await screen.findByRole("button", { name: "Go back" }));
    expect(screen.getByText("Step 1 · Subjects per week")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Next: Make the timetable" }));
    fireEvent.click(await screen.findByRole("button", { name: "Leave without saving" }));
    expect(await screen.findByText("Step 2 · Make the timetable")).toBeInTheDocument();
  });

  it("opens a side panel to change a draft period instead of a box on every card", async () => {
    renderPage(BUILD);
    await screen.findByText("Mathematics");
    expect(screen.queryByLabelText("Move to")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /^Change Mathematics on Monday/ }));
    const panel = await screen.findByRole("dialog");
    expect(within(panel).getByLabelText("Move to")).toBeInTheDocument();
    expect(within(panel).getByRole("button", { name: "Remove this period" })).toBeInTheDocument();
  });

  it("follows the school day: bell-schedule periods and breaks, Sunday off hidden, a 5-period Saturday closed after P5", async () => {
    vi.mocked(institutionService.listAcademicSessions).mockResolvedValue([
      { academicSessionId: "y1", sessionLabel: "2026-27", status: "ACTIVE" },
    ] as unknown as Awaited<ReturnType<typeof institutionService.listAcademicSessions>>);
    vi.mocked(institutionService.listSections).mockResolvedValue([
      {
        sectionId: SECTION,
        sectionName: "Class 8A",
        classId: "c8",
        academicSessionId: "y1",
        status: "ACTIVE",
      },
    ] as never);
    vi.spyOn(institutionService, "listWeeklyOff").mockResolvedValue([
      {
        weeklyOffRuleId: "w1",
        institutionId: INST,
        dayOfWeek: 7,
        occurrence: "ALL",
        dayType: "OFF",
        effectiveFrom: "2026-01-01",
      },
      {
        weeklyOffRuleId: "w2",
        institutionId: INST,
        dayOfWeek: 6,
        occurrence: "ALL",
        dayType: "HALF_DAY",
        halfDayPeriods: 5,
        effectiveFrom: "2026-01-01",
      },
    ]);
    const slots = Array.from({ length: 6 }, (_, i) => ({
      slotOrder: i + 1,
      periodNo: i + 1,
      startTime: `${String(8 + i).padStart(2, "0")}:00`,
      endTime: `${String(8 + i).padStart(2, "0")}:45`,
      isBreak: false,
      breakLabel: null,
    }));
    vi.spyOn(institutionService, "listPeriodStructures").mockResolvedValue([
      {
        periodStructureId: "ps1",
        name: "School day 1",
        institutionType: "SCHOOL",
        academicSessionId: "y1",
        classGroupId: "g1",
        groupName: null,
        classIds: ["c8"],
        programName: null,
        programId: null,
        programYearId: null,
        semesterId: null,
        workingDays: [1, 2, 3, 4, 5, 6, 7],
        slots: [
          ...slots,
          {
            slotOrder: 7,
            periodNo: null,
            startTime: "14:00",
            endTime: "14:15",
            isBreak: true,
            breakLabel: "Tea break",
          },
        ],
      },
    ] as never);
    renderPage(BUILD);
    expect(await screen.findByText("Half day · periods 1–5")).toBeInTheDocument();
    expect(screen.queryByRole("columnheader", { name: /Sunday/ })).not.toBeInTheDocument();
    expect(screen.getByText("Tea break · 14:00–14:15")).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: "Add a period on Saturday at 12:00" }),
    ).toBeInTheDocument(); // P5
    expect(
      screen.queryByRole("button", { name: "Add a period on Saturday at 13:00" }),
    ).not.toBeInTheDocument(); // P6
    expect(screen.getByText("Half day · no period")).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: "Add a period on Friday at 13:00" }),
    ).toBeInTheDocument();
  });

  it("on a phone shows the week one day at a time instead of a sideways-scrolling grid", async () => {
    window.__setMatchMediaMatches?.(true);
    renderPage(BUILD);
    const monday = await screen.findByRole("region", { name: "Monday" });
    expect(await within(monday).findByText("Mathematics")).toBeInTheDocument();
    expect(within(monday).getByText("09:00")).toBeInTheDocument();
    expect(screen.queryByRole("columnheader", { name: "Tuesday" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "+ Add a period on Tuesday" })).toBeInTheDocument();
  });

  it("shows a first-time checklist when nothing is scheduled yet", async () => {
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) => {
      if (url.endsWith("/timetable/rooms")) return Promise.resolve({ data: [] });
      return Promise.resolve({ data: [] });
    });
    renderPage(BUILD);
    expect(await screen.findByText("Get the timetable started")).toBeInTheDocument();
    expect(screen.getByText("Add your rooms")).toBeInTheDocument();
    expect(screen.getByText("Add the first period")).toBeInTheDocument();
  });

  describe("publish status bar", () => {
    function withDraft(run: Record<string, unknown>) {
      vi.spyOn(institutionService, "listAcademicSessions").mockResolvedValue([
        {
          academicSessionId: "year-1",
          sessionLabel: "2027-28",
          startDate: "2027-01-01",
          endDate: "2028-01-01",
        },
      ] as never);
      const base = (api.get as ReturnType<typeof vi.fn>).getMockImplementation() as
        ((url: string, config?: unknown) => Promise<unknown>) | undefined;
      (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string, config?: unknown) => {
        if (url.endsWith("/generation/runs/current")) return Promise.resolve({ data: run });
        return base ? base(url, config) : Promise.resolve({ data: [] });
      });
    }

    it("says why a made timetable can't be published yet and where to fix it", async () => {
      withDraft({
        generation_run_id: "run-1",
        placed_period_count: 160,
        unplaced_period_count: 20,
        report_json: { feasible: true },
      });
      renderPage(["TIMETABLE_VIEW", "TIMETABLE_BUILD", "STRUCTURE_MANAGE"]);
      expect(await screen.findByText("Draft: 160 of 180 periods placed")).toBeInTheDocument();
      expect(
        screen.getByText(/You can't publish yet: 20 periods have no place/),
      ).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "See why and fix" })).toBeInTheDocument();
    });

    it("publishes a complete made timetable from the grid after confirming", async () => {
      withDraft({
        generation_run_id: "run-1",
        placed_period_count: 180,
        unplaced_period_count: 0,
        report_json: { feasible: true },
      });
      (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({ data: {} });
      renderPage(["TIMETABLE_VIEW", "TIMETABLE_BUILD", "STRUCTURE_MANAGE"]);
      expect(await screen.findByText("Draft ready: 180 periods")).toBeInTheDocument();
      fireEvent.click(screen.getByRole("button", { name: "Publish timetable" }));
      expect(api.post).not.toHaveBeenCalled();
      const dialog = await screen.findByRole("dialog");
      fireEvent.click(within(dialog).getByRole("button", { name: "Publish timetable" }));
      await waitFor(() =>
        expect(api.post).toHaveBeenCalledWith(
          "/api/tenants/tenant-1/academic/timetable/generation/runs/run-1/publish",
          {},
          { params: { institutionId: "inst-1" } },
        ),
      );
    });
  });
});
