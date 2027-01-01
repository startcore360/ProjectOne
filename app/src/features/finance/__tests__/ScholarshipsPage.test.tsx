import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import ScholarshipsPage from "../pages/ScholarshipsPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), patch: vi.fn(), put: vi.fn(), actions: [] as string[] }));
vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post, patch: mocks.patch, put: mocks.put } }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (select: (state: unknown) => unknown) =>
    select({ auth: { user: { tenantId: "t1" } }, tenantPermissions: { current: { allowedActions: mocks.actions } } }),
}));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({ useActiveInstitutionId: () => "i1" }));

const scheme = {
  scholarshipSchemeId: "s1", schemeName: "Merit", academicSessionId: "y1", academicYearName: "2026-27", feePolicyId: "p1",
  feePolicyName: "Policy", benefitType: "FIXED", benefitValue: 1000, feeHeadId: null, feeHeadName: null, status: "ACTIVE", version: 3,
};
const award = {
  awardId: "a1", enrollmentId: "e1", studentName: "Asha Rao", studentCode: "S-1", className: "8-A", reason: "First in class",
  amount: 1000, usable: 900, unused: 100, unusedReason: "DUES_TOO_SMALL",
};
const list = {
  listId: "l1", scholarshipSchemeId: "s1", schemeName: "Merit", schemeStatus: "ACTIVE", academicYearName: "2026-27", status: "DRAFT",
  requestStatus: null, createdAt: "2026-12-01T10:00:00Z", students: 1, totalAmount: 1000, appliedAmount: null, decisionNote: null,
  usableAmount: 900, unusedAmount: 100, canManage: true, awards: [award],
};
const candidates = {
  students: [
    { enrollmentId: "e1", studentName: "Asha Rao", studentCode: "S-1", className: "8-A", hasThisScheme: false },
    { enrollmentId: "e2", studentName: "Ravi Das", studentCode: "S-2", className: "8-B", hasThisScheme: true },
  ],
  sections: [{ id: "c1", name: "8-A" }], more: false,
};
const failure = (status: number, data: object) => Object.assign(new Error("x"), { isAxiosError: true, response: { status, data, headers: {} } });

let schemes: unknown[];
let lists: unknown[];
let detail: object;
function open(path = "/finance/scholarships") {
  render(<MemoryRouter initialEntries={[path]}><ScholarshipsPage /></MemoryRouter>);
  return userEvent.setup();
}

describe("ScholarshipsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.actions = ["SCHOLARSHIP_MANAGE"];
    schemes = [scheme];
    lists = [list];
    detail = list;
    mocks.get.mockImplementation((url: string) => Promise.resolve({
      data: url.endsWith("/scholarship-options")
        ? { academicYears: [{ id: "y1", name: "2026-27" }], feePolicies: [{ id: "p1", name: "Policy" }], feeHeads: [{ id: "h1", name: "Tuition" }] }
        : url.endsWith("/scholarship-schemes") ? schemes
        : url.endsWith("/candidates") ? candidates
        : url.endsWith("/scholarship-award-lists") ? lists : detail,
    }));
    mocks.post.mockResolvedValue({ data: { listId: "l1", approvers: "the Principal" } });
    mocks.patch.mockResolvedValue({ data: {} });
    mocks.put.mockResolvedValue({ data: {} });
  });

  it("creates a scheme, and shows the server message under the field", async () => {
    mocks.post.mockRejectedValueOnce(failure(409, { error: "This year already has a scheme with this name.", fieldErrors: { schemeName: "This year already has a scheme with this name." } }));
    const user = open();
    await user.click(await screen.findByRole("button", { name: "New scheme" }));
    const dialog = screen.getByRole("dialog");
    await user.type(within(dialog).getByLabelText(/^Name/), "Merit");
    await user.type(within(dialog).getByLabelText(/^Percentage/), "25");
    await user.click(within(dialog).getByRole("button", { name: "Create scheme" }));
    expect((await within(dialog).findAllByText(/already has a scheme/)).length).toBeGreaterThan(0);
    await user.click(within(dialog).getByRole("button", { name: "Create scheme" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    const [first, second] = mocks.post.mock.calls;
    expect(second[1]).toMatchObject({ institutionId: "i1", academicSessionId: "y1", feePolicyId: "p1", schemeName: "Merit", benefitType: "PERCENT", benefitValue: 25, feeHeadId: null, status: "ACTIVE" });
    expect(second[2].headers["Idempotency-Key"]).toBe(first[2].headers["Idempotency-Key"]);
  });

  it("adds a student only with a reason, and opens the new list", async () => {
    const user = open();
    await user.click(await screen.findByRole("button", { name: "Pick students" }));
    const add = await screen.findByRole("button", { name: "Add Asha Rao" });
    expect(add).toBeDisabled();
    expect(screen.getByText("Already has this scheme")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save list (0)" })).toBeDisabled();
    await user.type(screen.getByLabelText("Reason"), "First in class");
    await user.click(add);
    expect(screen.queryByRole("button", { name: "Add Asha Rao" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Save list (1)" }));
    expect(await screen.findByRole("button", { name: "Send for approval" }, { timeout: 10_000 })).toBeInTheDocument();
    expect(mocks.post).toHaveBeenCalledWith("/tenants/t1/scholarship-schemes/s1/eligibility-runs",
      { students: [{ enrollmentId: "e1", reason: "First in class" }] }, { headers: { "Idempotency-Key": expect.any(String) } });
  });

  it("shows the unused amount with the reason, and sends the list after a question", async () => {
    const user = open("/finance/scholarships?list=l1");
    expect(await screen.findByText("More than the unpaid fees")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Send for approval" }));
    detail = { ...list, status: "PENDING_APPROVAL" };
    await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Send for approval" }));
    expect(await screen.findByText("Sent for approval to the Principal.")).toBeInTheDocument();
    expect(mocks.post).toHaveBeenCalledWith("/tenants/t1/scholarship-award-lists/l1/submission");
    await waitFor(() => expect(screen.queryByRole("button", { name: "Change students" })).not.toBeInTheDocument());
  });

  it("shows why a list was sent back and lets the Accountant correct it", async () => {
    detail = { ...list, status: "REJECTED", requestStatus: "REJECTED", decisionNote: "Asha is not first" };
    const user = open("/finance/scholarships?list=l1");
    expect(await screen.findByText(/Asha is not first/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Change students" }));
    await user.type(screen.getByLabelText(/Reason for Asha Rao/), " 2026");
    await user.click(screen.getByRole("button", { name: "Save list (1)" }));
    await waitFor(() => expect(mocks.put).toHaveBeenCalledWith("/tenants/t1/scholarship-award-lists/l1/awards",
      { students: [{ enrollmentId: "e1", reason: "First in class 2026" }] }));
  });

  it("closes a scheme with its version, and keeps a refusal on the page", async () => {
    mocks.patch.mockRejectedValueOnce(failure(422, { error: "A list of this scheme is waiting for approval. Close the scheme after it is decided." }));
    const user = open();
    await user.click(await screen.findByRole("button", { name: "Close" }));
    await user.click(screen.getByRole("button", { name: "Close scheme" }));
    expect(await screen.findByText(/waiting for approval/)).toBeInTheDocument();
    expect(mocks.patch).toHaveBeenCalledWith("/tenants/t1/scholarship-schemes/s1", { status: "RETIRED" }, { headers: { "If-Match": '"3"' } });
  });

  it("is read only for a person who cannot manage scholarships", async () => {
    mocks.actions = ["LEDGER_VIEW"];
    detail = { ...list, canManage: false };
    const user = open();
    expect(await screen.findByText("Merit")).toBeInTheDocument();
    for (const name of ["New scheme", "Pick students", "Close"]) expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
    expect(mocks.get.mock.calls.some(([url]) => url.endsWith("/scholarship-options"))).toBe(false);
    await user.click(screen.getByRole("tab", { name: /Student lists/ }));
    await user.click(screen.getByRole("button", { name: "Open the list of Merit" }));
    expect(await screen.findByText("Asha Rao")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Send for approval" })).not.toBeInTheDocument();
  });

  it("says what to do when there is nothing yet", async () => {
    schemes = [];
    lists = [];
    const user = open();
    expect(await screen.findByText("No schemes yet")).toBeInTheDocument();
    await user.click(screen.getByRole("tab", { name: /Student lists/ }));
    expect(screen.getByText("No lists yet")).toBeInTheDocument();
  });

  it("offers a retry after a failure", async () => {
    mocks.get.mockRejectedValueOnce(failure(500, {}));
    const user = open();
    await user.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByText("Merit")).toBeInTheDocument();
  });
});
