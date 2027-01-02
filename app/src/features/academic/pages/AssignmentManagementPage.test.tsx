import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import AssignmentManagementPage from "./AssignmentManagementPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), choices: {} as unknown, actions: [] as string[], permissions: null as unknown }));
vi.mock("../../profile/hooks/useTenantAccess", () => ({
  useTenantAccess: () => ({ can: (action: string) => mocks.actions.includes(action), permissions: mocks.permissions }),
}));
vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post } }));
vi.mock("../../../store/hooks", () => ({ useAppSelector: () => "t1" }));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({ useActiveInstitutionId: () => "i1" }));
vi.mock("../../institution-admin/components/InstitutionPicker", () => ({
  InstitutionPicker: ({ onChange }: { onChange: (id: string) => void }) => (
    <button type="button" onClick={() => onChange("i1")}>Pick school</button>
  ),
}));
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useInstitutions: () => ({ institutions: [{ institutionId: "i1", institutionName: "School" }] }),
}));
vi.mock("../hooks/useAcademicLookups", () => ({
  useAcademicLookups: () => ({
    loading: false, error: "", sectionOptions: [{ id: "all", label: "Every section", classId: "c" }, { id: "col", label: "Semester 1 - A", classId: null }],
    offeringOptions: [{ id: "o-all", label: "Every subject", classId: "c" }],
    sectionNameById: new Map(), offeringNameById: new Map(),
  }),
}));

async function open(choices: unknown) {
  mocks.get.mockImplementation((url: string) =>
    url.endsWith("/choices") ? (choices instanceof Error ? Promise.reject(choices) : Promise.resolve({ data: choices })) : Promise.resolve({ data: [] }));
  render(<MemoryRouter><AssignmentManagementPage /></MemoryRouter>);
  const pick = screen.queryAllByRole("button", { name: "Pick school" })[0];
  if (pick) fireEvent.click(pick);
}

describe("AssignmentManagementPage (TPA-27)", () => {
  beforeEach(() => vi.clearAllMocks());

  it("TCH-07: someone who cannot create sees no form and no choices call is made", async () => {
    mocks.permissions = {};
    await open({ ownOnly: false, items: [] });
    expect(await screen.findByText(/Teachers create them/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Save assignment draft" })).not.toBeInTheDocument();
    expect(mocks.get).not.toHaveBeenCalledWith(expect.stringMatching(/choices$/), expect.anything());
    mocks.permissions = null;
  });

  it("offers a teacher only the sections and subjects they teach", async () => {
    await open({ ownOnly: true, items: [
      { sectionId: "s1", sectionName: "LKG - A", courseOfferingId: "o1", subjectName: "Maths" },
      { sectionId: "s2", sectionName: "LKG - B", courseOfferingId: "o2", subjectName: "English" },
    ] });
    fireEvent.change((await screen.findByRole("option", { name: "LKG - A" })).closest("select") as HTMLSelectElement, { target: { value: "s1" } });
    expect(await screen.findByRole("option", { name: "Maths" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "English" })).not.toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "Every section" })).not.toBeInTheDocument();
  });

  it("tells a teacher with no subject what to do", async () => {
    await open({ ownOnly: true, items: [] });
    expect(await screen.findByText(/You do not teach a subject yet/)).toBeInTheDocument();
  });

  it("shows an error and keeps save disabled for a due date in the past", async () => {
    await open({ ownOnly: false, items: [] });
    fireEvent.change(await screen.findByLabelText("Due date and time", { exact: false, selector: "input" }), { target: { value: "2020-01-01T09:00" } });
    expect(screen.getByText("This time has already passed. Choose a later date and time.")).toBeInTheDocument();
    expect(screen.getByLabelText("Due date and time", { exact: false, selector: "input" })).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByRole("button", { name: /create|save/i })).toBeDisabled();
    expect(mocks.post).not.toHaveBeenCalled();
  });

  it("keeps the full lists for other roles, and when the server has no such list yet", async () => {
    await open(new Error("404"));
    expect(await screen.findByRole("option", { name: "Every section" })).toBeInTheDocument();
  });
});

const work = (id: string, section: string, status: string) =>
  ({ assignment_id: id, title: `Work ${id}`, max_marks: 10, due_at: "2099-01-01T10:00:00Z", status, section_id: section });
const sheet = { assignmentId: "a1", title: "Work a1", items: [
  { enrollmentId: "e1", studentName: "Asha", rollNumber: "1", status: null, teacherRemark: null },
  { enrollmentId: "e2", studentName: "Bala", rollNumber: "2", status: "PENDING", teacherRemark: "Half done" },
] };

describe("AssignmentManagementPage homework marking", () => {
  beforeEach(() => { vi.clearAllMocks(); mocks.actions = ["HOMEWORK_STATUS_MARK"]; });

  async function openList(statuses: () => Promise<unknown>) {
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/homework-statuses")) return statuses();
      if (url.endsWith("/choices")) return Promise.resolve({ data: { ownOnly: false, items: [] } });
      return Promise.resolve({ data: [work("a1", "all", "PUBLISHED"), work("a2", "all", "DRAFT"), work("a3", "col", "PUBLISHED")] });
    });
    render(<MemoryRouter><AssignmentManagementPage /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Pick school" }));
    await screen.findByText("Work a1");
  }
  const open = async (statuses: () => Promise<unknown> = () => Promise.resolve({ data: sheet })) => {
    await openList(statuses);
    fireEvent.click(screen.getByRole("button", { name: "Mark homework" }));
  };

  it("offers marking only for published school homework", async () => {
    await openList(() => Promise.resolve({ data: sheet }));
    expect(screen.getAllByRole("button", { name: "Mark homework" })).toHaveLength(1);
  });

  it("hides marking from a role that may not mark", async () => {
    mocks.actions = [];
    await openList(() => Promise.resolve({ data: sheet }));
    expect(screen.queryByRole("button", { name: "Mark homework" })).not.toBeInTheDocument();
  });

  it("shows saved marks and sends only the changed students", async () => {
    await open();
    expect(await screen.findByDisplayValue("Half done")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save" })).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/Asha \(Roll 1\)/), { target: { value: "COMPLETED" } });
    mocks.post.mockResolvedValueOnce({ data: sheet });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledWith(
      "/api/tenants/t1/academic/assignments/a1/homework-statuses",
      { items: [{ enrollmentId: "e1", status: "COMPLETED", teacherRemark: null }] },
    ));
  });

  it("marks everyone completed", async () => {
    await open();
    fireEvent.click(await screen.findByRole("button", { name: "Mark all completed" }));
    mocks.post.mockResolvedValueOnce({ data: sheet });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(mocks.post.mock.calls[0][1].items).toEqual([
      { enrollmentId: "e1", status: "COMPLETED", teacherRemark: null },
      { enrollmentId: "e2", status: "COMPLETED", teacherRemark: "Half done" },
    ]));
  });

  it("asks for a status when there is only a remark", async () => {
    await open();
    fireEvent.change(await screen.findByLabelText(/Remark for Asha/), { target: { value: "Good" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("Choose a status to save this remark.")).toBeInTheDocument();
    expect(mocks.post).not.toHaveBeenCalled();
  });

  it("shows why saving failed", async () => {
    await open();
    fireEvent.click(await screen.findByRole("button", { name: "Mark all completed" }));
    mocks.post.mockRejectedValueOnce({ isAxiosError: true, response: { status: 422, data: { error: "A student is no longer in this class. Reload the list and try again." } } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect((await screen.findAllByText(/A student is no longer in this class/)).length).toBeGreaterThan(0);
  });

  it("shows an empty class", async () => {
    await open(() => Promise.resolve({ data: { items: [] } }));
    expect(await screen.findByText("No students in this class")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Save" })).not.toBeInTheDocument();
  });

  it("retries after a load error", async () => {
    const statuses = vi.fn().mockRejectedValueOnce({ response: { status: 500 } }).mockResolvedValue({ data: sheet });
    await open(statuses);
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByDisplayValue("Half done")).toBeInTheDocument();
  });

  it("explains a refusal without a retry", async () => {
    await open(() => Promise.reject({ response: { status: 404 } }));
    expect(await screen.findByText(/only for your own classes/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Try again" })).not.toBeInTheDocument();
  });
});
