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
  academicYears: [{ id: "internal-year-id", name: "2026–27" }],
  classes: [{ id: "internal-class-id", name: "Class 5" }],
  feeHeads: [{ id: "internal-head-id", name: "Tuition" }],
  feePolicies: [{ id: "internal-policy-id", name: "Standard fee policy", versionNo: 1, effectiveFrom: "2026-04-01" }],
  feeHeadRules: [{ feePolicyId: "internal-policy-id", feeHeadId: "internal-head-id", feeHeadName: "Tuition",
    minAmount: 0, maxAmount: 99999999.99, prorationMode: "FULL" }],
};

type User = ReturnType<typeof userEvent.setup>;
// The header button and the empty list both offer it; use the header one once the setup has loaded.
const openNew = async (user: User) => {
  await waitFor(() => expect(screen.getAllByRole("button", { name: "New fee structure" })[0]).toBeEnabled());
  await user.click(screen.getAllByRole("button", { name: "New fee structure" })[0]);
};
const openTab = async (user: User, name: string) => { await user.click(await screen.findByRole("tab", { name: new RegExp(name) })); };

describe("FeeStructureManagementPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useAppSelector.mockReturnValue("tenant-123");
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/fee-setup/institutions")) return Promise.resolve({ data: [institution] });
      if (url.endsWith("/fee-setup/options")) return Promise.resolve({ data: setup });
      if (url.endsWith("/fee-structures")) return Promise.resolve({ data: [] });
      return Promise.resolve({ data: [] });
    });
    mocks.post.mockResolvedValue({ data: { id: "new-internal-id", created: true } });
    mocks.put.mockResolvedValue({ data: {} });
  });

  it("uses name-based dropdowns and never renders IDs or JSON", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    expect(await screen.findByRole("option", { name: "Green Valley School · School", hidden: true })).toBeInTheDocument();
    await openNew(user);
    expect(await screen.findByRole("option", { name: "Class 5" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "2026–27" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Standard fee policy · v1" })).toBeInTheDocument();
    expect(screen.queryByText(/internal-(school|year|class|head|policy)-id/)).not.toBeInTheDocument();
    expect(screen.queryByText(/JSON|feeHeadId|installmentNo/)).not.toBeInTheDocument();
  });

  it("shows the required installment total message and prevents an invalid draft", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    await screen.findByRole("option", { name: "Class 5" });
    await user.selectOptions(screen.getByLabelText(/^Academic year/), "internal-year-id");
    await user.selectOptions(screen.getByLabelText(/^Class/), "internal-class-id");
    await user.selectOptions(screen.getByLabelText(/^Fee policy/), "internal-policy-id");
    await user.selectOptions(screen.getByLabelText(/^Fee head/), "internal-head-id");
    await user.type(screen.getAllByLabelText("Amount")[0], "1000");
    await user.type(screen.getByLabelText("Due date"), "2026-06-01");
    await user.type(screen.getAllByLabelText("Amount")[1], "900");
    expect(screen.getByText("Installments must add up to the total.")).toBeInTheDocument();
    expect(screen.getByText("Paid so far")).toBeInTheDocument();
    const save = screen.getByRole("button", { name: "Save draft structure" });
    expect(save).toBeDisabled();
    await user.click(save);
    expect(mocks.post).not.toHaveBeenCalledWith("/tenants/tenant-123/fee-structures", expect.anything());
  });

  it("checks for a second approver before submitting and links to Users when absent", async () => {
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/fee-setup/institutions")) return Promise.resolve({ data: [institution] });
      if (url.endsWith("/fee-setup/options")) return Promise.resolve({ data: setup });
      if (url.endsWith("/fee-structures")) return Promise.resolve({ data: [{
        feeStructureId: "hidden-structure-id", className: "Class 5", academicYearName: "2026–27",
        feePolicyName: "Standard fee policy", versionNo: 1, status: "DRAFT", totalAmount: 1000, installmentCount: 1,
      }] });
      if (url.endsWith("/approval-readiness")) return Promise.resolve({ data: { canSubmit: false } });
      return Promise.resolve({ data: [] });
    });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await user.click(await screen.findByRole("button", { name: "Submit" }));
    expect(await screen.findByText(/Fees need a second person to approve/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open Users" })).toHaveAttribute("href", "/admin/users");
    expect(mocks.post).not.toHaveBeenCalledWith(expect.stringContaining("/submit"), undefined);
  });

  it("submits when the approver has not signed in yet and says they must sign in", async () => {
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/fee-setup/institutions")) return Promise.resolve({ data: [institution] });
      if (url.endsWith("/fee-setup/options")) return Promise.resolve({ data: setup });
      if (url.endsWith("/fee-structures")) return Promise.resolve({ data: [{
        feeStructureId: "hidden-structure-id", className: "Class 5", academicYearName: "2026–27",
        feePolicyName: "Standard fee policy", versionNo: 1, status: "DRAFT", totalAmount: 1000, installmentCount: 1,
      }] });
      if (url.endsWith("/approval-readiness")) return Promise.resolve({ data: {
        canSubmit: true, approverPendingSignIn: true,
        message: "Your Principal has not signed in yet. They must sign in once before they can approve.",
      } });
      return Promise.resolve({ data: [] });
    });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await user.click(await screen.findByRole("button", { name: "Submit" }));
    expect(await screen.findByText(/must sign in once before they can approve/)).toBeInTheDocument();
    expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-structures/hidden-structure-id/submit");
  });

  it("shows a clear error for a negative amount", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    await screen.findByRole("option", { name: "Class 5" });
    await user.type(screen.getAllByLabelText("Amount")[0], "-500");
    expect(screen.getByText("Amount must be more than zero.")).toBeInTheDocument();
    expect(screen.queryByText("Installments must add up to the total.")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save draft structure" })).toBeDisabled();
  });

  it("creates a standard fee policy in one click when the institution has none", async () => {
    const user = userEvent.setup();
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/fee-setup/institutions")) return Promise.resolve({ data: [institution] });
      if (url.endsWith("/fee-setup/options")) return Promise.resolve({ data: { ...setup, feePolicies: [] } });
      if (url.endsWith("/fee-structures")) return Promise.resolve({ data: [] });
      return Promise.resolve({ data: [] });
    });
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openTab(user, "Fee policy");
    await user.click(await screen.findByRole("button", { name: "Create the standard policy" }));
    expect(mocks.post).toHaveBeenCalledWith("/tenants/tenant-123/fee-policies/standard", {
      institutionId: "internal-school-id", effectiveFrom: null,
    });
    expect(await screen.findByText(/Standard fee policy created with Tuition, Development, Library and Examination/)).toBeInTheDocument();
  });

  it("offers programme, program-year and semester choices for colleges instead of a school class", async () => {
    const college = { institutionId: "internal-college-id", name: "North College", institutionType: "COLLEGE" };
    const collegeSetup = {
      institution: { name: "North College", institutionType: "COLLEGE" },
      academicYears: [{ id: "year-id", name: "2026–27" }],
      programs: [{ id: "program-id", name: "BSc Computer Science" }],
      programYears: [{ id: "program-year-id", programId: "program-id", name: "Year 1" }],
      semesters: [{ id: "semester-id", programId: "program-id", programYearName: "Year 1", name: "Semester 1" }],
      feeHeads: [{ id: "head-id", name: "Tuition" }],
      feePolicies: [{ id: "policy-id", name: "Standard fee policy", versionNo: 1 }],
    };
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/fee-setup/institutions")) return Promise.resolve({ data: [college] });
      if (url.endsWith("/fee-setup/options")) return Promise.resolve({ data: collegeSetup });
      if (url.endsWith("/fee-structures")) return Promise.resolve({ data: [] });
      return Promise.resolve({ data: [] });
    });
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    expect(await screen.findByRole("option", { name: "BSc Computer Science" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Year 1" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Year 1 · Semester 1" })).toBeInTheDocument();
    expect(screen.queryByLabelText("Class")).not.toBeInTheDocument();
  });


  it("lets the admin edit a fee policy's head ranges by name", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openTab(user, "Fee policy");
    await screen.findByRole("option", { name: "Standard fee policy · v1" });
    expect(await screen.findAllByText("Tuition")).not.toHaveLength(0);
    const maximum = screen.getByLabelText("Maximum amount");
    await user.clear(maximum);
    await user.type(maximum, "50000");
    await user.click(screen.getByRole("button", { name: "Save policy changes" }));
    expect(mocks.put).toHaveBeenCalledWith("/tenants/tenant-123/fee-policies/internal-policy-id",
      expect.objectContaining({ headRules: [{
        feeHeadId: "internal-head-id", minAmount: 0, maxAmount: 50000, prorationMode: "FULL",
      }] }));
  });


  it("shows each fee head's allowed range and blocks an amount outside it, in plain words", async () => {
    const user = userEvent.setup();
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/fee-setup/institutions")) return Promise.resolve({ data: [institution] });
      if (url.endsWith("/fee-setup/options")) return Promise.resolve({ data: { ...setup,
        feeHeadRules: [{ ...setup.feeHeadRules[0], minAmount: 10000, maxAmount: 50000 }] } });
      return Promise.resolve({ data: [] });
    });
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    await openNew(user);
    await user.selectOptions(await screen.findByLabelText(/^Fee head/), "internal-head-id");
    expect(screen.getByText(/Allowed: .*10,000.* to .*50,000/)).toBeInTheDocument();
    await user.type(screen.getAllByLabelText("Amount")[0], "500");
    expect(screen.getByText(/Outside the policy range: .*10,000.* to .*50,000/)).toBeInTheDocument();
    expect(screen.getByText(/Some amounts are outside the policy range/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save draft structure" })).toBeDisabled();
  });

  it("keeps who-handles-fees and reports out of the way on their own tabs", async () => {
    const user = userEvent.setup();
    render(<MemoryRouter><FeeStructureManagementPage /></MemoryRouter>);
    expect(await screen.findByText("No fee structures yet")).toBeInTheDocument();
    expect(screen.queryByText("Collection and dues reports")).not.toBeInTheDocument();
    await openTab(user, "Reports");
    expect(await screen.findByText("Collection and dues reports")).toBeInTheDocument();
  });
});
