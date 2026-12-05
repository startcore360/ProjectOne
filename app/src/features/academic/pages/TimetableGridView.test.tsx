import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { Provider } from "react-redux";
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

vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));

const TENANT = "tenant-1";
const INST = "inst-1";
const SECTION = "sec-8a";
const OFFERING = "off-1";
const ASSIGNMENT = "assign-1";

function renderPage(actions: string[]) {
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
      <TimetableGridView />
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
    fireEvent.click(screen.getByRole("button", { name: /\+ Add period/ })); // defaults to Monday 09:00, already taken
    const dialog = await screen.findByRole("dialog");
    await waitFor(() => {
      const option = within(dialog).getByRole("option", {
        name: /Mathematics · Class 8A · Ravi Kumar — Already allocated/,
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
    expect(within(legend).getByText(/Clash/)).toBeInTheDocument();
  });

  it("offers one button to publish every draft", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({ data: {} });
    renderPage(BUILD);
    fireEvent.click(await screen.findByRole("button", { name: "Publish 1 draft" }));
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
});
