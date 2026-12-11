import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { clearSharedGet } from "../api/sharedGet";
import api from "../../../services/axios";
import engagementStyles from "../../../design-system/components.css?raw";
import {
  EngagementClassGoalEditor,
  EngagementFeatureSwitch,
  EngagementLeadershipPanel,
  EngagementStudentPanel,
  EngagementTeacherPanel,
} from "./EngagementPanels";

vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), put: vi.fn() },
}));

const studentView = {
  attendance: { current: "ATTENDANCE", currentDays: 4, bestDays: 7 },
  homework: { current: "HOMEWORK_ON_TIME", currentDays: 2, bestDays: 3 },
  library: { current: "LIBRARY_ON_TIME", currentDays: 1, bestDays: 2 },
  weeklyGoal: { progress: 3, target: 5 },
  classProgress: { attendancePercent: 82.5, targetPercent: 90 },
  badges: [{ code: "ATTENDANCE_5_DAY", earnedOn: "2026-11-30", reason: "Reached a 5-day attendance streak" }],
};

describe("C19 engagement panels", () => {
  beforeEach(() => { vi.clearAllMocks(); clearSharedGet(); });

  it("shows a loading state while student engagement is being fetched", () => {
    vi.mocked(api.get).mockReturnValueOnce(new Promise(() => {}) as never);
    render(<EngagementStudentPanel endpoint="/engagement/student" />);
    expect(screen.getByRole("status")).toHaveTextContent(/loading your progress/i);
  });

  it("shows the friendly first-streak empty state", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ status: 200, data: {
      attendance: { currentDays: 0, bestDays: 0 },
      homework: { currentDays: 0, bestDays: 0 },
      library: { currentDays: 0, bestDays: 0 },
      weeklyGoal: { progress: 0, target: 0 },
      classProgress: { attendancePercent: 0, targetPercent: null },
      badges: [],
    } } as never);
    render(<EngagementStudentPanel endpoint="/engagement/student" />);
    expect(await screen.findByText("Start your first streak today")).toBeInTheDocument();
    expect(screen.getByText("No scheduled attendance days this week.")).toBeInTheDocument();
    expect(screen.getByText("Attendance · class goal not set")).toBeInTheDocument();
    expect(screen.queryByRole("progressbar", { name: /weekly goal/i })).not.toBeInTheDocument();
  });

  it("renders student streaks, best streaks, shared class progress and append-only badges", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ status: 200, data: studentView } as never);
    render(<EngagementStudentPanel endpoint="/engagement/student" />);
    expect(await screen.findByText("4 days")).toBeInTheDocument();
    expect(screen.getByText("Best: 7 days")).toBeInTheDocument();
    expect(screen.getByRole("progressbar", { name: /weekly goal/i })).toBeInTheDocument();
    expect(screen.getByText(/attendance · target 90%/i)).toBeInTheDocument();
    expect(screen.getByText("Attendance 5 Day")).toBeInTheDocument();
  });

  it("shows denied state without a retry control", async () => {
    vi.mocked(api.get).mockRejectedValueOnce({ response: { status: 403 } });
    render(<EngagementStudentPanel endpoint="/engagement/student" />);
    expect(await screen.findByRole("alert")).toHaveTextContent(/does not have access/i);
    expect(screen.queryByRole("button", { name: "Retry" })).not.toBeInTheDocument();
  });

  it("offers retry for a recoverable error", async () => {
    vi.mocked(api.get)
      .mockRejectedValueOnce(new Error("offline"))
      .mockResolvedValueOnce({ status: 200, data: studentView } as never);
    render(<EngagementStudentPanel endpoint="/engagement/student" />);
    fireEvent.click(await screen.findByRole("button", { name: "Retry" }));
    expect(await screen.findByText("4 days")).toBeInTheDocument();
    expect(api.get).toHaveBeenCalledTimes(2);
  });

  it("hides the student tile when the institution feature is off", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ status: 204, data: undefined } as never);
    const { container } = render(<EngagementStudentPanel endpoint="/engagement/student" />);
    await waitFor(() => expect(container.firstChild).toBeNull());
  });

  it("shows teacher weekly wrap-up and lets the assigned class teacher save the shared goal", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ status: 200, data: {
      marking: { current: "TEACHER_MARKING", currentDays: 5, bestDays: 8 },
      allHomeworkCheckedThisWeek: true,
      classesTakenThisWeek: 12,
      homeworkCheckedThisWeek: 18,
      homeworkSubmittedThisWeek: 18,
      classSectionRef: "opaque-section-ref",
      classGoalPercent: 90,
      badges: [],
    } } as never);
    vi.mocked(api.put).mockResolvedValueOnce({ status: 204, data: undefined } as never);
    render(<EngagementTeacherPanel tenantId="tenant-1" endpoint="/engagement/teacher" />);
    expect(await screen.findByText(/all submitted homework is checked this week/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Save class goal" }));
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(
      expect.stringContaining("/sections/opaque-section-ref/goal"),
      expect.objectContaining({ targetPercent: 90, month: expect.stringMatching(/^\d{4}-\d{2}-01$/) }),
    ));
  });

  it("does not invent a class target when none has been configured", () => {
    render(<EngagementClassGoalEditor tenantId="tenant-1" sectionRef="section-1" targetPercent={null} />);
    expect(screen.getByRole("spinbutton", { name: /monthly attendance goal/i })).toHaveValue(null);
    expect(screen.getByRole("button", { name: "Save class goal" })).toBeDisabled();
  });

  it("saves a college goal against its program and semester scope", async () => {
    vi.mocked(api.put).mockResolvedValueOnce({ status: 204, data: undefined } as never);
    render(<EngagementClassGoalEditor tenantId="tenant-1" programRef="program-1" semesterRef="semester-2" targetPercent={92} />);
    fireEvent.click(screen.getByRole("button", { name: "Save class goal" }));
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(
      expect.stringContaining("/programs/program-1/semesters/semester-2/goal"),
      expect.objectContaining({ targetPercent: 92, month: expect.stringMatching(/^\d{4}-\d{2}-01$/) }),
    ));
  });

  it("shows aggregate leadership totals without individual names or rankings", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ status: 200, data: {
      activeAttendanceStreakPercent: 65.2,
      homeworkOnTimeRateThisWeek: 88.4,
      badgesEarnedThisWeek: 21,
      teachersOnMarkingStreak: 8,
      classes: [{ institutionLabel: "North Campus", classOrProgram: "Class 8", sectionOrSemester: "A", progressPercent: 82, targetPercent: 90, sectionRef: "section-1" }],
    } } as never);
    render(<MemoryRouter><EngagementLeadershipPanel tenantId="tenant-1" /></MemoryRouter>);
    expect(await screen.findByText("65.2%")).toBeInTheDocument();
    expect(screen.getByText("88.4%")).toBeInTheDocument();
    expect(screen.getByText("21")).toBeInTheDocument();
    expect(screen.getByText("8")).toBeInTheDocument();
    expect(screen.queryByText(/student name|teacher name|rank|leaderboard/i)).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "View details" })).toHaveAttribute("href", "/engagement");
  });

  it("keeps progress animation opt-in to users who have not requested reduced motion", () => {
    expect(engagementStyles).toMatch(/@media\s*\(prefers-reduced-motion:\s*no-preference\)[\s\S]*?\.app-engagement__ring-value[\s\S]*?transition:/);
  });

  it("explains the feature-off setting and submits the institution switch", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ status: 200, data: { enabled: false } } as never);
    vi.mocked(api.put).mockResolvedValueOnce({ status: 200, data: { enabled: true } } as never);
    render(<EngagementFeatureSwitch tenantId="tenant-1" institutionId="institution-1" />);
    expect(await screen.findByText(/not calculated and no engagement tiles/i)).toBeInTheDocument();
    fireEvent.click(await screen.findByRole("switch", { name: /engagement/i }));
    await waitFor(() => expect(api.put).toHaveBeenCalledWith(
      "/api/tenants/tenant-1/engagement/settings/institution-1", { enabled: true },
    ));
  });
});
