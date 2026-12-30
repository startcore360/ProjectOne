import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { FamilyRiskView } from "../components/FamilyRiskView";

const mocks = vi.hoisted(() => ({ get: vi.fn() }));
vi.mock("../../../services/axios", () => ({ default: { get: mocks.get } }));

const risk = (over = {}) => ({
  ready: true,
  attendancePercent: 60,
  level: "CRITICAL",
  reasons: ["LOW_ATTENDANCE", "MISSED_ASSIGNMENTS"],
  absentDaysInRow: 1,
  lowMarkSubjects: null,
  missedAssignments: 2,
  expectedPercent: 75,
  remarks: [{ id: "r1", remark: "Please come to the extra class", createdAt: "2026-12-01T10:00:00Z", author: "Meena" }],
  ...over,
});
const show = () => render(<FamilyRiskView endpoint="/api/tenants/t1/risk/me" teacherLabel="Faculty" />);

describe("FamilyRiskView", () => {
  beforeEach(() => vi.clearAllMocks());

  it("explains the level and the reasons in kind words, with the shared notes", async () => {
    mocks.get.mockResolvedValue({ data: risk() });
    show();
    expect(await screen.findByText("Needs support")).toBeInTheDocument();
    expect(screen.getByText("Attendance is 60%. We hope for at least 75%.")).toBeInTheDocument();
    expect(screen.getByText("2 assignments were not handed in during the last 30 days.")).toBeInTheDocument();
    expect(screen.getByText("Please come to the extra class")).toBeInTheDocument();
    expect(screen.queryByText(/critical|risk|staff only/i)).not.toBeInTheDocument();
  });

  it("does not say On track when attendance is fine but there is another reason", async () => {
    mocks.get.mockResolvedValue({ data: risk({ level: "NORMAL", attendancePercent: 95, reasons: ["LOW_MARKS"], lowMarkSubjects: "Maths" }) });
    show();
    expect(await screen.findByText("Needs attention")).toBeInTheDocument();
    expect(screen.queryByText("On track")).not.toBeInTheDocument();
  });

  it("shows good news, and an empty state before the first check", async () => {
    mocks.get.mockResolvedValueOnce({ data: risk({ level: "NORMAL", reasons: [], remarks: [] }) });
    const { unmount } = show();
    expect(await screen.findByText("On track")).toBeInTheDocument();
    expect(screen.getByText("No notes yet")).toBeInTheDocument();
    unmount();
    mocks.get.mockResolvedValueOnce({ data: { ready: false, reasons: [], remarks: [] } });
    show();
    expect(await screen.findByText(/nothing to show yet/)).toBeInTheDocument();
    expect(screen.queryByText("On track")).not.toBeInTheDocument();
  });

  it("offers Try again on an error but not when access is refused", async () => {
    mocks.get.mockRejectedValueOnce(Object.assign(new Error("x"), { isAxiosError: true, response: { status: 500, data: {} } }));
    mocks.get.mockResolvedValueOnce({ data: risk() });
    const { unmount } = show();
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByText("Needs support")).toBeInTheDocument();
    unmount();
    mocks.get.mockRejectedValueOnce(Object.assign(new Error("x"), { isAxiosError: true, response: { status: 403, data: {} } }));
    show();
    expect(await screen.findByText(/not available for your account/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Try again" })).not.toBeInTheDocument();
  });
});
