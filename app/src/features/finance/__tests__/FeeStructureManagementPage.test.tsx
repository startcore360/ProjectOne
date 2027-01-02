import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import FeeStructureManagementPage from "../pages/FeeStructureManagementPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), useAppSelector: vi.fn() }));
vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post, put: mocks.put } }));
vi.mock("../../../store/hooks", () => ({ useAppSelector: mocks.useAppSelector }));

const institution = { institutionId: "internal-school-id", name: "Green Valley School", institutionType: "SCHOOL" };
const setup = {
  institution: { name: "Green Valley School", institutionType: "SCHOOL" },
  academicYears: [{ id: "internal-year-id", name: "2026–27", startDate: "2026-06-01" }],
  classes: [{ id: "internal-class-id", name: "Class 5" }],
  feeHeads: [{ id: "internal-head-id", name: "Tuition" }],
  feePolicies: [{ id: "internal-policy-id", name: "Standard fee policy", versionNo: 1, effectiveFrom: "2026-04-01" }],
  feeHeadRules: [{ feePolicyId: "internal-policy-id", feeHeadId: "internal-head-id", feeHeadName: "Tuition",
    minAmount: 0, maxAmount: 99999999.99, prorationMode: "FULL" }],
};
const twoClasses = { ...setup, classes: [...setup.classes, { id: "class-6", name: "Class 6" }] };
const draft = {
  feeStructureId: "hidden-structure-id", className: "Class 5", academicYearName: "2026–27",
  feePolicyName: "Standard fee policy", versionNo: 1, status: "DRAFT", totalAmount: 1000, installmentCount: 1,
};

type User = ReturnType<typeof userEvent.setup>;
// The header button and the empty list both offer it; use the header one once the setup has loaded.
const openNew = async (user: User) => {
  await waitFor(() => expect(screen.getAllByRole("button", { name: "Set up fees" })[0]).toBeEnabled());
  await user.click(screen.getAllByRole("button", { name: "Set up fees" })[0]);
};
const openTab = async (user: User, name: string) => { await user.click(await screen.findByRole("tab", { name: new RegExp(name) })); };
const serve = (routes: Record<string, unknown>) => mocks.get.mockImplementation((url: string) => {
  const key = Object.keys(routes).find((k) => url.endsWith(k));
  return Promise.resolve({ data: key ? routes[key] : [] });
});

describe("FeeStructureManagementPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useAppSelector.mockReturnValue("tenant-123");
    serve({ "/fee-setup/institutions": [institution], "/fee-setup/options": setup, "/fee-structures": [], "/approval-readiness": { canSubmit: true } });
    mocks.post.mockResolvedValue({ data: { id: "new-internal-id", created: true, feeStructureId: "new-structure-id" } });
    mocks.put.mockResolvedValue({ data: {} });
  });

  it("sets up fees in one table: names only, equal instalments, saved and sent in one click", async () => {
    // A year that has not begun yet keeps its start date as the first due date (a past one starts from today).
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(new Date("2026-05-01T09:00:00"));
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    expect(await screen.findByRole("checkbox", { name: "Tuition" })).toBeChecked();
    expect(screen.getByRole("option", { name: "2026–27" })).toBeInTheDocument();
    expect(screen.queryByText(/internal-(school|year|class|head|policy)-id/)).not.toBeInTheDocument();
    expect(screen.queryByText(/JSON|feeHeadId|installmentNo|policy/i)).not.toBeInTheDocument();
    await user.type(screen.getByLabelText("Tuition for Class 5"), "30000");
    const count = screen.getByLabelText(/^Number of instalments/);
    await user.clear(count); await user.type(count, "3");
    expect(screen.getByText(/^3 equal instalments, due/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Save and send for approval (1)" }));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-structures", expect.objectContaining({
      classId: "internal-class-id", academicSessionId: "internal-year-id", feePolicyId: "internal-policy-id",
      lines: [{ feeHeadId: "internal-head-id", amount: 30000 }],
      installments: [
        { installmentNo: 1, dueDate: "2026-06-01", amount: 10000 },
        { installmentNo: 2, dueDate: "2026-09-01", amount: 10000 },
        { installmentNo: 3, dueDate: "2026-12-01", amount: 10000 },
      ],
    })));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-structures/new-structure-id/submit"));
    expect(await screen.findByText(/1 sent for approval/)).toBeInTheDocument();
    vi.useRealTimers();
  });

  it("copies the first class's fees to every class", async () => {
    serve({ "/fee-setup/institutions": [institution], "/fee-setup/options": twoClasses });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    await user.type(await screen.findByLabelText("Tuition for Class 5"), "1200");
    await user.click(screen.getByRole("button", { name: "Same fees for all classes" }));
    expect(screen.getByLabelText("Tuition for Class 6")).toHaveValue(1200);
    expect(screen.getByRole("button", { name: "Save and send for approval (2)" })).toBeEnabled();
  });

  it("keeps the classes that saved and offers to retry the one that failed", async () => {
    serve({ "/fee-setup/institutions": [institution], "/fee-setup/options": twoClasses, "/approval-readiness": { canSubmit: true } });
    mocks.post.mockImplementation((url: string, body?: { classId?: string }) => {
      if (url.endsWith("/fee-structures") && body?.classId === "class-6") {
        return Promise.reject({ isAxiosError: true, response: { status: 422, data: { status: 422, error: "This class is not open for fees." } } });
      }
      return Promise.resolve({ data: { feeStructureId: "new-structure-id" } });
    });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    await user.type(await screen.findByLabelText("Tuition for Class 5"), "1000");
    await user.type(screen.getByLabelText("Tuition for Class 6"), "1000");
    await user.click(screen.getByRole("button", { name: "Save and send for approval (2)" }));
    expect(await screen.findByRole("button", { name: "Try again for 1" })).toBeEnabled();
    expect(screen.getByText("Sent for approval")).toBeInTheDocument();
    expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-structures/new-structure-id/submit");
  });

  it("shows a clear error for a negative amount and blocks saving", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    await user.type(await screen.findByLabelText("Tuition for Class 5"), "-500");
    expect(screen.getByText("Enter 0 or more.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Save and send for approval/ })).toBeDisabled();
  });

  it("shows a fee item's allowed range when an amount is outside the fee limits", async () => {
    serve({ "/fee-setup/institutions": [institution], "/fee-setup/options": { ...setup,
      feeHeadRules: [{ ...setup.feeHeadRules[0], minAmount: 10000, maxAmount: 50000 }] } });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    await user.type(await screen.findByLabelText("Tuition for Class 5"), "500");
    expect(screen.getByText(/^Allowed: .*10,000.* to .*50,000/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Save and send for approval/ })).toBeDisabled();
  });

  it("sets up the standard fee items from the form when there are none", async () => {
    serve({ "/fee-setup/institutions": [institution], "/fee-setup/options": { ...setup, feePolicies: [], feeHeadRules: [] } });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    await user.click(await screen.findByRole("button", { name: "Set up the standard fee items" }));
    expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-policies/standard", {
      institutionId: "internal-school-id", effectiveFrom: null,
    });
  });

  it("adds a fee item with the chosen type, and a school fee when no type is chosen", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    await user.type(await screen.findByLabelText("Add your own fee item"), "Library fine");
    await user.selectOptions(screen.getByLabelText("Type"), "Library");
    expect(screen.getByText(/Fines for late books go to the student's fee account/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Add" }));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-heads", {
      institutionId: "internal-school-id", name: "Library fine", category: "LIBRARY",
    }));
    await waitFor(() => expect(screen.getByLabelText("Type")).toHaveValue("ACADEMIC"));
    await user.type(screen.getByLabelText("Add your own fee item"), "Sports");
    await user.click(screen.getByRole("button", { name: "Add" }));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-heads", {
      institutionId: "internal-school-id", name: "Sports", category: "ACADEMIC",
    }));
  });

  it("lets a college set fees by programme year or by semester", async () => {
    const college = { institutionId: "internal-college-id", name: "North College", institutionType: "COLLEGE" };
    const collegeSetup = {
      institution: { name: "North College", institutionType: "COLLEGE" },
      academicYears: [{ id: "year-id", name: "2026–27" }],
      programs: [{ id: "program-id", name: "BSc Computer Science" }],
      programYears: [{ id: "program-year-id", programId: "program-id", programName: "BSc Computer Science", name: "Year 1" }],
      semesters: [{ id: "semester-id", programId: "program-id", programName: "BSc Computer Science", programYearName: "Year 1", name: "Semester 1" }],
      feeHeads: [{ id: "head-id", name: "Tuition" }],
      feePolicies: [{ id: "policy-id", name: "Standard fee policy", versionNo: 1 }],
    };
    serve({ "/fee-setup/institutions": [college], "/fee-setup/options": collegeSetup });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    expect(await screen.findByLabelText("Tuition for BSc Computer Science · Year 1")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Semester" }));
    expect(screen.getByLabelText("Tuition for BSc Computer Science · Year 1 · Semester 1")).toBeInTheDocument();
  });

  it("checks for a second approver before sending and links to Users when absent", async () => {
    serve({ "/fee-setup/institutions": [institution], "/fee-setup/options": setup, "/fee-structures": [draft], "/approval-readiness": { canSubmit: false } });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    expect(await screen.findByText("Not sent")).toBeInTheDocument();
    await user.click(await screen.findByRole("button", { name: "Send for approval" }));
    expect(await screen.findByText(/Fees need a second person to approve/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open Users" })).toHaveAttribute("href", "/admin/users");
    expect(mocks.post).not.toHaveBeenCalledWith(expect.stringContaining("/submit"), undefined);
  });

  it("sends when the approver has not signed in yet and says they must sign in", async () => {
    serve({ "/fee-setup/institutions": [institution], "/fee-setup/options": setup, "/fee-structures": [draft], "/approval-readiness": {
      canSubmit: true, approverPendingSignIn: true,
      message: "Your Principal has not signed in yet. They must sign in once before they can approve.",
    } });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await user.click(await screen.findByRole("button", { name: "Send for approval" }));
    expect(mocks.post).not.toHaveBeenCalledWith("/tenants/tenant-123/fee-structures/hidden-structure-id/submit");
    await user.click(await screen.findByRole("button", { name: "Yes, send it" }));
    expect(await screen.findByText(/must sign in once before they can approve/)).toBeInTheDocument();
    expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-structures/hidden-structure-id/submit");
  });

  it("counts students for approved fees and offers one button to create invoices", async () => {
    serve({ "/fee-setup/institutions": [institution], "/fee-setup/options": setup,
      "/fee-structures": [{ ...draft, feeStructureId: "live-id", status: "LIVE" }],
      "/assignment-preview": { eligibleStudents: 5, totalPerStudent: 1000, installmentCount: 1 } });
    mocks.post.mockResolvedValue({ data: { enrollmentsAssigned: 5, invoicesCreated: 5 } });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    expect(await screen.findByRole("button", { name: "Create invoices for 5 students" })).toBeInTheDocument();
    expect(screen.getByText("Approved")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /Create invoices for all approved \(5 students\)/ }));
    await user.click(await screen.findByRole("button", { name: "Create invoices" }));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-structures/live-id/assign-all"));
    expect(await screen.findByText(/5 invoices created/)).toBeInTheDocument();
  });

  it("creates the standard fee limits in one click on the Fee limits tab", async () => {
    serve({ "/fee-setup/institutions": [institution], "/fee-setup/options": { ...setup, feePolicies: [] } });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openTab(user, "Fee limits");
    await user.click(await screen.findByRole("button", { name: "Create the standard policy" }));
    expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-policies/standard", {
      institutionId: "internal-school-id", effectiveFrom: null,
    });
    expect(await screen.findByText(/Standard fee policy created with Tuition, Development, Library and Examination/)).toBeInTheDocument();
  });

  it("lets the admin edit a fee item's limits by name", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openTab(user, "Fee limits");
    await screen.findByRole("option", { name: "Standard fee policy · v1" });
    expect(await screen.findAllByText("Tuition")).not.toHaveLength(0);
    const maximum = screen.getByLabelText(/^Maximum amount/);
    await user.clear(maximum);
    await user.type(maximum, "50000");
    await user.click(screen.getByRole("button", { name: "Save policy changes" }));
    expect(mocks.put).toHaveBeenCalledWith("/tenants/tenant-123/fee-policies/internal-policy-id",
      expect.objectContaining({ headRules: [{
        feeHeadId: "internal-head-id", minAmount: 0, maxAmount: 50000, prorationMode: "FULL",
      }] }));
  });

  it("keeps who-handles-fees and reports out of the way on their own tabs", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    expect(await screen.findByText("No fees set up yet")).toBeInTheDocument();
    expect(screen.queryByText("Collection and dues reports")).not.toBeInTheDocument();
    await openTab(user, "Reports");
    expect(await screen.findByText("Collection and dues reports")).toBeInTheDocument();
  });

  it("FN-50: a dues report that fails shows its error, never a false 'No outstanding dues'", async () => {
    const user = userEvent.setup();
    const base = { "/fee-setup/institutions": [institution], "/fee-setup/options": setup, "/fee-structures": [], "/approval-readiness": { canSubmit: true } };
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/fee-reports/dues")) return Promise.reject({ response: { status: 403, data: { error: "You don't have permission to do this." } } });
      if (url.endsWith("/fee-reports/daily")) return Promise.resolve({ data: [] });
      const key = Object.keys(base).find((k) => url.endsWith(k));
      return Promise.resolve({ data: key ? (base as Record<string, unknown>)[key] : [] });
    });
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openTab(user, "Reports");
    expect(screen.getByText("Leave both dates blank for this month so far.")).toBeInTheDocument();
    await user.click(await screen.findByRole("button", { name: "Load reports" }));
    expect(await screen.findByText("This report could not be loaded.")).toBeInTheDocument();
    expect(screen.queryByText("No outstanding dues")).not.toBeInTheDocument();
    expect(screen.getByText("No collections in this date range")).toBeInTheDocument();
  });
});
