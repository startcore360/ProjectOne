import { describe, expect, it, vi, beforeEach } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { Provider } from "react-redux";
import { configureStore } from "@reduxjs/toolkit";
import SchoolCalendar from "./SchoolCalendar";
import { institutionService } from "../../api/institutionService";

vi.mock("../../api/institutionService", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../api/institutionService")>();
  return {
    ...actual,
    institutionService: {
      ...actual.institutionService,
      getCalendarFeed: vi.fn(),
      listWeeklyOff: vi.fn(),
      listAcademicSessions: vi.fn(),
      addCalendarEvent: vi.fn(),
      updateCalendarEvent: vi.fn(),
      deleteCalendarEvent: vi.fn(),
      addWeeklyOff: vi.fn(),
      deleteWeeklyOff: vi.fn(),
      listInstitutions: vi.fn(),
    },
  };
});
vi.mock("../../../../hooks", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../../../hooks")>();
  return {
    ...actual,
    useInstitutions: () => ({
      institutions: [{ institutionId: "inst-1", institutionName: "Manoj School", institutionType: "SCHOOL" }],
      loading: false,
      error: null,
      reload: vi.fn(),
    }),
  };
});
vi.mock("../../hooks/useActiveInstitutionId", () => ({ useActiveInstitutionId: () => "inst-1" }));

const today = new Date();
const iso = (d: number) => `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(d).padStart(2, "0")}`;
const session = { academicSessionId: "s1", tenantId: "t-1", institutionId: null, sessionLabel: "Year", startDate: `${today.getFullYear()}-01-01`, endDate: `${today.getFullYear()}-12-31`, academicYear: today.getFullYear(), status: "ACTIVE", rowVersion: 1 };

function renderPage() {
  const store = configureStore({
    reducer: { auth: () => ({ user: { tenantId: "t-1" } }), tenantPermissions: () => ({ current: null }) },
  });
  return render(
    <Provider store={store}>
      <MemoryRouter>
        <SchoolCalendar />
      </MemoryRouter>
    </Provider>,
  );
}

const feedOf = (items: unknown[], canEdit = true) =>
  ({ canEditEvents: canEdit, canEditWeek: canEdit, items, weeklyOff: [] }) as never;

describe("SchoolCalendar", () => {
  beforeEach(() => {
    vi.mocked(institutionService.getCalendarFeed).mockReset();
    vi.mocked(institutionService.listWeeklyOff).mockReset().mockResolvedValue([]);
    vi.mocked(institutionService.listAcademicSessions).mockReset().mockResolvedValue([session]);
    vi.mocked(institutionService.addCalendarEvent).mockReset().mockResolvedValue({});
  });

  it("picks the school and year for you and shows holidays, exams and assignment due dates together", async () => {
    vi.mocked(institutionService.getCalendarFeed).mockResolvedValue(feedOf([
      { kind: "HOLIDAY", title: "Founders Day", startDate: iso(10), endDate: iso(10), sourceId: "a", editable: true, eventType: "LOCAL_HOLIDAY", detail: null },
      { kind: "EXAM", title: "Term 1 Exams", startDate: iso(10), endDate: iso(12), sourceId: "b", editable: false, eventType: "EXAM", detail: null },
      { kind: "TASK", title: "Maths worksheet", startDate: iso(10), endDate: iso(10), sourceId: "c", editable: false, eventType: "ASSIGNMENT", detail: "Assignment due" },
    ]));
    renderPage();
    await screen.findAllByText("Founders Day");
    expect(screen.queryByText(/choose an institution/i)).not.toBeInTheDocument();
    // Build the label the same way the calendar does, so the test passes in any locale (en-IN writes "10 December").
    const tenthLabel = new Date(`${iso(10)}T00:00:00`).toLocaleDateString(undefined, {
      weekday: "long", day: "numeric", month: "long", year: "numeric",
    });
    fireEvent.click(screen.getByRole("gridcell", { name: new RegExp(`^${tenthLabel}`) }));
    expect((await screen.findAllByText("Maths worksheet")).length).toBeGreaterThan(1);
    expect(screen.getAllByText("Term 1 Exams").length).toBeGreaterThan(0);
    // Only the school's own holiday can be changed; exams and assignments cannot.
    expect(screen.getAllByRole("button", { name: "Change" })).toHaveLength(1);
  });

  it("lets a person without edit rights see the calendar but not change it", async () => {
    vi.mocked(institutionService.getCalendarFeed).mockResolvedValue(feedOf([
      { kind: "HOLIDAY", title: "Founders Day", startDate: iso(10), endDate: iso(10), sourceId: "a", editable: false, eventType: "LOCAL_HOLIDAY", detail: null },
    ], false));
    renderPage();
    await screen.findAllByText("Founders Day");
    expect(screen.queryByRole("button", { name: "Add holidays" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Change" })).not.toBeInTheDocument();
  });

  it("adds a quick holiday from the tick list and skips ones that already exist", async () => {
    vi.mocked(institutionService.getCalendarFeed).mockResolvedValue(feedOf([]));
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Add holidays" }));
    fireEvent.click(await screen.findByLabelText(/Republic Day/));
    fireEvent.click(screen.getByRole("button", { name: "Add 1 holiday" }));
    await waitFor(() => expect(institutionService.addCalendarEvent).toHaveBeenCalledTimes(1));
    expect(vi.mocked(institutionService.addCalendarEvent).mock.calls[0][1]).toMatchObject({
      eventType: "LOCAL_HOLIDAY",
      title: "Republic Day",
      institutionId: "inst-1",
      academicSessionId: "s1",
    });
  });

  it("asks for the academic year first when none exists", async () => {
    vi.mocked(institutionService.getCalendarFeed).mockResolvedValue(feedOf([]));
    vi.mocked(institutionService.listAcademicSessions).mockResolvedValue([]);
    renderPage();
    expect(await screen.findByText("Create your academic year first")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Add event" })).toBeDisabled();
  });

  it("asks for this school's academic years only", async () => {
    vi.mocked(institutionService.getCalendarFeed).mockResolvedValue(feedOf([]));
    renderPage();
    await waitFor(() => expect(institutionService.listAcademicSessions).toHaveBeenCalledWith("t-1", "inst-1"));
  });

  it("does not say there is no academic year when the years could not be read", async () => {
    vi.mocked(institutionService.getCalendarFeed).mockResolvedValue(feedOf([]));
    vi.mocked(institutionService.listAcademicSessions).mockRejectedValue(new Error("403"));
    renderPage();
    expect(await screen.findByRole("button", { name: "Add holidays" })).toBeInTheDocument();
    expect(screen.queryByText("Create your academic year first")).not.toBeInTheDocument();
  });

  it("never asks a viewer to create the academic year", async () => {
    vi.mocked(institutionService.getCalendarFeed).mockResolvedValue(feedOf([
      { kind: "HOLIDAY", title: "Founders Day", startDate: iso(10), endDate: iso(10), sourceId: "a", editable: false, eventType: "LOCAL_HOLIDAY", detail: null },
    ], false));
    vi.mocked(institutionService.listAcademicSessions).mockResolvedValue([]);
    renderPage();
    await screen.findAllByText("Founders Day");
    expect(screen.queryByText("Create your academic year first")).not.toBeInTheDocument();
  });

  it("shows a try again button when the calendar cannot load", async () => {
    vi.mocked(institutionService.getCalendarFeed).mockRejectedValue(new Error("down"));
    renderPage();
    expect(await screen.findByRole("button", { name: "Try again" })).toBeInTheDocument();
  });
});
