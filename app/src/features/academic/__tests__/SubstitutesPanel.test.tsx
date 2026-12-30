import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

const answer = vi.hoisted(() => ({ yes: true }));
vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useConfirm: () => ({ confirm: () => Promise.resolve(answer.yes), dialog: null }),
}));

import { AssignSubstituteForm, SubstitutesPanel } from "../components/SubstitutesPanel";

const BASE = "/api/tenants/t1/academic/timetable/substitutes";
const row = (over: Record<string, unknown> = {}) => ({
  id: "s1", kind: "SUBJECT", subjectName: "Maths", className: "Class 8 A", originalTeacher: "Ravi Kumar",
  substituteTeacher: "Asha Rao", startDate: "2026-12-30", endDate: "2026-12-30", forLeave: false, state: "ACTIVE", endedBy: null, ...over,
});
const targets = {
  today: "2026-12-30",
  subjects: [{ id: "a1", subjectName: "Maths", className: "Class 8 A", teacherName: "Ravi Kumar" }],
  registers: [{ id: "c1", subjectName: null, className: "Class 8 A", teacherName: "Meera Nair" }],
};
const teachers = [
  { staffAssignmentId: "t-free", name: "Asha Rao", designation: "Teacher", sameSubject: true, free: true, reason: null },
  { staffAssignmentId: "t-busy", name: "Dev Shah", designation: null, sameSubject: false, free: false, reason: "Teaches 30 Dec, period 1" },
];
let rows: unknown[] = [];

describe("substitutes", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    answer.yes = true;
    rows = [];
    vi.mocked(api.get).mockImplementation((url: string) =>
      Promise.resolve({ data: url.endsWith("/targets") ? targets : url.endsWith("/teachers") ? teachers : rows }));
    vi.mocked(api.post).mockResolvedValue({ data: {} });
  });

  it("assigns a free teacher for one day and shows busy ones as not free", async () => {
    render(<SubstitutesPanel tenantId="t1" institutionId="i1" />);
    expect(await screen.findByText(/No substitute is set/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Assign a substitute" }));
    const dialog = within(screen.getByRole("dialog"));
    await dialog.findByRole("option", { name: "Class 8 A · Maths" });
    fireEvent.change(dialog.getByLabelText(/Class and subject/), { target: { value: "a1" } });
    expect(dialog.getByText("Usual teacher: Ravi Kumar")).toBeInTheDocument();
    expect(await dialog.findByRole("option", { name: /Dev Shah · Teaches 30 Dec, period 1/ })).toBeDisabled();
    fireEvent.click(dialog.getByRole("button", { name: "Assign" }));
    await waitFor(() => expect(dialog.getByLabelText(/^Substitute/)).toBeInvalid());
    expect(api.post).not.toHaveBeenCalled();
    fireEvent.change(dialog.getByLabelText(/^Substitute/), { target: { value: "t-free" } });
    fireEvent.click(dialog.getByRole("button", { name: "Assign" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(BASE, {
      institutionId: "i1", subjectAllocationId: "a1", staffAssignmentId: "t-free", startDate: "2026-12-30", endDate: "2026-12-30",
    }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("assigns the daily register by class and shows a refusal next to its field", async () => {
    vi.mocked(api.post).mockRejectedValue({ isAxiosError: true, response: { status: 422, data: {
      code: "SUBSTITUTE_ALREADY_SET", error: "There is already a substitute.", fieldErrors: { startDate: "There is already a substitute." } } } });
    render(<AssignSubstituteForm tenantId="t1" institutionId="i1" onClose={() => {}} onSaved={() => {}} />);
    fireEvent.click(await screen.findByRole("radio", { name: /The daily register/ }));
    await screen.findByRole("option", { name: "Class 8 A" });
    fireEvent.change(screen.getByLabelText(/^Class/), { target: { value: "c1" } });
    await screen.findByRole("option", { name: /Asha Rao/ });
    expect(screen.getByText(/has no fixed period/)).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/^Substitute/), { target: { value: "t-free" } });
    fireEvent.click(screen.getByRole("button", { name: "Assign" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(BASE, expect.objectContaining({ sectionId: "c1" })));
    await waitFor(() => expect(screen.getByLabelText(/First day/)).toBeInvalid());
  });

  it("opens with the teacher that was found", async () => {
    render(<AssignSubstituteForm tenantId="t1" institutionId="i1" onClose={() => {}} onSaved={() => {}}
      start={{ subjectAllocationId: "a1", staffAssignmentId: "t-free", date: "2027-01-04" }} />);
    await waitFor(() => expect(screen.getByLabelText(/^Substitute/)).toHaveValue("t-free"));
    expect(screen.getByLabelText(/Class and subject/)).toHaveValue("a1");
    expect(api.get).toHaveBeenCalledWith(`${BASE}/teachers`, { params: {
      institutionId: "i1", subjectAllocationId: "a1", startDate: "2027-01-04", endDate: "2027-01-04" } });
  });

  it("ends a substitute only after a yes, and offers no End for finished ones", async () => {
    rows = [row(), row({ id: "s2", kind: "REGISTER", subjectName: null, state: "ENDED" })];
    answer.yes = false;
    render(<SubstitutesPanel tenantId="t1" institutionId="i1" />);
    const end = await screen.findByRole("button", { name: "End Asha Rao for Maths, Class 8 A" });
    expect(screen.queryByRole("button", { name: /Daily register/ })).not.toBeInTheDocument();
    fireEvent.click(end);
    await Promise.resolve();
    expect(api.post).not.toHaveBeenCalled();
    answer.yes = true;
    fireEvent.click(end);
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${BASE}/s1/end`));
  });

  it("says when it is not allowed, and lets you try again after an error", async () => {
    vi.mocked(api.get).mockRejectedValueOnce({ isAxiosError: true, response: { status: 500, data: {} } });
    const { unmount } = render(<SubstitutesPanel tenantId="t1" institutionId="i1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByText(/No substitute is set/)).toBeInTheDocument();
    unmount();
    vi.mocked(api.get).mockRejectedValue({ isAxiosError: true, response: { status: 403, data: { error: "Not allowed" } } });
    render(<SubstitutesPanel tenantId="t1" institutionId="i1" />);
    await waitFor(() => expect(screen.queryByText("Substitute teachers")).not.toBeInTheDocument());
  });
});
