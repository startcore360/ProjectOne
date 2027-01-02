import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import StudentsAtRiskPage from "../pages/StudentsAtRiskPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }));
vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post } }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (pick: (state: unknown) => unknown) => pick({ auth: { user: { id: "me", tenantId: "t1" } } }),
}));
vi.mock("../../institution-admin/components/InstitutionPicker", async () => {
  const { useEffect } = await import("react");
  return {
    InstitutionPicker: ({ onChange }: { onChange: (id: string) => void }) => {
      useEffect(() => onChange("i1"), [onChange]);
      return null;
    },
  };
});
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useInstitutions: () => ({ institutions: [], loading: false, error: null, reload: vi.fn() }),
}));

const row = (over = {}) => ({
  enrollmentId: "e1",
  studentName: "Asha Rao",
  studentCode: "S-1",
  rollNumber: "4",
  className: "Class 8 - A",
  attendancePercent: 62.5,
  level: "CRITICAL",
  academicRisk: true,
  reasons: ["LOW_ATTENDANCE", "ABSENT_IN_A_ROW", "LOW_MARKS", "MISSED_ASSIGNMENTS"],
  absentDaysInRow: 4,
  lowMarkSubjects: "Maths, Science",
  missedAssignments: 1,
  remarkCount: 0,
  ...over,
});
const answer = (items: unknown[], total = items.length) => ({
  items,
  page: 0,
  size: 25,
  total,
  counts: { all: 40, atRisk: total, critical: 1, warning: 0 },
  limits: {},
  canAddRemark: true,
});
const student = (over = {}) => ({ ...row(), remarks: [], canAddRemark: true, ...over });
const httpError = (status: number, data: object = {}) =>
  Object.assign(new Error("x"), { isAxiosError: true, response: { status, data } });

function serve(list: unknown, detail: unknown = student()) {
  mocks.get.mockImplementation((url: string) => {
    const data = url.endsWith("/classes")
      ? [{ sectionId: "s1", className: "Class 8 - A" }]
      : url.endsWith("/students")
        ? list
        : detail;
    return data instanceof Error ? Promise.reject(data) : Promise.resolve({ data });
  });
}
const lastFilters = () =>
  mocks.get.mock.calls.filter(([url]) => (url as string).endsWith("/students")).at(-1)?.[1].params;
const openRemarks = async () => {
  fireEvent.click((await screen.findAllByRole("button", { name: "Remarks for Asha Rao" }))[0]);
  return screen.findByRole("dialog");
};

describe("StudentsAtRiskPage", () => {
  beforeEach(() => vi.clearAllMocks());

  it("shows each student with the level in words and every reason", async () => {
    serve(answer([row(), row({ enrollmentId: "e2", studentName: "Ravi", level: "NORMAL", reasons: ["LOW_MARKS"] })], 2));
    render(<StudentsAtRiskPage />);
    expect((await screen.findAllByText("Asha Rao")).length).toBeGreaterThan(0);
    for (const text of [
      "Critical",
      "Low attendance (62.5%)",
      "Absent 4 days in a row",
      "1 missed assignment in 30 days",
      "Attendance is fine",
    ]) {
      expect(screen.getAllByText(text).length).toBeGreaterThan(0);
    }
    expect(screen.getAllByText("Below pass mark: Maths, Science").length).toBeGreaterThan(0);
    expect(lastFilters()).toMatchObject({ institutionId: "i1", level: "AT_RISK", page: 0, size: 25 });
  });

  it("filters by level, class and reason, and starts again on the first page", async () => {
    serve(answer([row()], 60));
    render(<StudentsAtRiskPage />);
    await screen.findAllByText("Asha Rao");
    fireEvent.click(screen.getByRole("button", { name: /next/i }));
    await waitFor(() => expect(lastFilters()).toMatchObject({ page: 1 }));
    fireEvent.change(screen.getByLabelText("Level"), { target: { value: "WARNING" } });
    await waitFor(() => expect(lastFilters()).toMatchObject({ level: "WARNING", page: 0 }));
    await screen.findByRole("option", { name: "Class 8 - A" });
    fireEvent.change(screen.getByLabelText("Class"), { target: { value: "s1" } });
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "LOW_MARKS" } });
    await waitFor(() => expect(lastFilters()).toMatchObject({ level: "WARNING", sectionId: "s1", reason: "LOW_MARKS" }));
  });

  it("says so when nobody is at risk, and when the filters match nobody", async () => {
    serve(answer([]));
    render(<StudentsAtRiskPage />);
    expect((await screen.findAllByText("No students are at risk right now.")).length).toBeGreaterThan(0);
    fireEvent.change(screen.getByLabelText("Level"), { target: { value: "CRITICAL" } });
    expect((await screen.findAllByText("No students match these filters.")).length).toBeGreaterThan(0);
  });

  it("offers Try again after an error and keeps the filters on screen", async () => {
    serve(httpError(500));
    render(<StudentsAtRiskPage />);
    expect(await screen.findByText("Students could not be loaded")).toBeInTheDocument();
    expect(screen.getByLabelText("Level")).toBeInTheDocument();
    serve(answer([row()]));
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect((await screen.findAllByText("Asha Rao")).length).toBeGreaterThan(0);
  });

  it("shows the access message when the server refuses", async () => {
    serve(httpError(403, { error: "ACTION_NOT_GRANTED", message: "No access" }));
    render(<StudentsAtRiskPage />);
    await waitFor(() => expect(screen.queryByLabelText("Level")).not.toBeInTheDocument());
    expect(screen.queryByText("Students could not be loaded")).not.toBeInTheDocument();
  });

  it("adds a remark that is private unless Share with family is ticked", async () => {
    serve(answer([row()]));
    render(<StudentsAtRiskPage />);
    const dialog = await openRemarks();
    const share = await within(dialog).findByLabelText(/Share with family/);
    expect(share).not.toBeChecked();
    fireEvent.click(within(dialog).getByRole("button", { name: "Add remark" }));
    expect(await within(dialog).findByText("Write a remark.")).toBeInTheDocument();
    expect(mocks.post).not.toHaveBeenCalled();

    mocks.post.mockResolvedValue({
      data: student({
        remarks: [{ id: "r1", remark: "Met the parents", sharedWithFamily: false, createdAt: "2026-12-01T10:00:00Z", author: "Meena" }],
      }),
    });
    const box = within(dialog).getByLabelText(/New remark/);
    fireEvent.change(box, { target: { value: " Met the parents " } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Add remark" }));
    expect(await within(dialog).findByText("Met the parents")).toBeInTheDocument();
    expect(within(dialog).getByText("Staff only")).toBeInTheDocument();
    expect(box).toHaveValue("");
    expect(mocks.post).toHaveBeenLastCalledWith(
      "/api/tenants/t1/risk/students/e1/remarks",
      { remark: "Met the parents", shareWithFamily: false },
      { params: { institutionId: "i1" } },
    );

    fireEvent.change(box, { target: { value: "Extra class on Friday" } });
    fireEvent.click(share);
    fireEvent.click(within(dialog).getByRole("button", { name: "Add remark" }));
    await waitFor(() =>
      expect(mocks.post).toHaveBeenLastCalledWith(
        expect.any(String),
        { remark: "Extra class on Friday", shareWithFamily: true },
        expect.anything(),
      ),
    );
  });

  it("keeps the text when saving fails, and hides the form from people who only read", async () => {
    serve(answer([row()]));
    mocks.post.mockRejectedValue(
      httpError(422, { error: "STUDENT_NOT_AT_RISK", message: "This student is no longer at risk." }),
    );
    const { unmount } = render(<StudentsAtRiskPage />);
    const dialog = await openRemarks();
    const box = await within(dialog).findByLabelText(/New remark/);
    fireEvent.change(box, { target: { value: "Hello" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Add remark" }));
    expect(await within(dialog).findByText("This student is no longer at risk.")).toBeInTheDocument();
    expect(box).toHaveValue("Hello");
    unmount();

    serve(answer([row()]), student({ canAddRemark: false }));
    render(<StudentsAtRiskPage />);
    const readOnly = await openRemarks();
    expect(await within(readOnly).findByText("No remarks yet.")).toBeInTheDocument();
    expect(within(readOnly).queryByLabelText(/New remark/)).not.toBeInTheDocument();
  });
});
