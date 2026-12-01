import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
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
    render(<FeeStructureManagementPage />);
    expect(await screen.findByRole("option", { name: "Green Valley School · School" })).toBeInTheDocument();
    expect(await screen.findByRole("option", { name: "Class 5" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "2026–27" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Standard fee policy · v1" })).toBeInTheDocument();
    expect(screen.queryByText(/internal-(school|year|class|head|policy)-id/)).not.toBeInTheDocument();
    expect(screen.queryByText(/JSON|feeHeadId|installmentNo/)).not.toBeInTheDocument();
  });

  it("shows the required installment total message and prevents an invalid draft", async () => {
    const user = userEvent.setup();
    render(<FeeStructureManagementPage />);
    await screen.findByRole("option", { name: "Class 5" });
    await user.selectOptions(screen.getByLabelText("Academic year"), "internal-year-id");
    await user.selectOptions(screen.getByLabelText("Class"), "internal-class-id");
    await user.selectOptions(screen.getByLabelText("Fee policy"), "internal-policy-id");
    await user.selectOptions(screen.getByLabelText("Fee head"), "internal-head-id");
    await user.type(screen.getAllByLabelText("Amount")[0], "1000");
    await user.type(screen.getByLabelText("Due date"), "2026-06-01");
    await user.type(screen.getAllByLabelText("Amount")[1], "900");
    expect(screen.getByText("Installments must add up to the total.")).toBeInTheDocument();
    expect(screen.getByText("Running total")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Save draft structure" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Installments must add up to the total.");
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
    render(<FeeStructureManagementPage />);
    await user.click(await screen.findByRole("button", { name: "Submit" }));
    expect(await screen.findByText(/Fees need a second person to approve/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open Users" })).toHaveAttribute("href", "/tenants/users");
    expect(mocks.post).not.toHaveBeenCalledWith(expect.stringContaining("/submit"), undefined);
  });

  it("creates a standard fee policy in one click when the institution has none", async () => {
    const user = userEvent.setup();
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/fee-setup/institutions")) return Promise.resolve({ data: [institution] });
      if (url.endsWith("/fee-setup/options")) return Promise.resolve({ data: { ...setup, feePolicies: [] } });
      if (url.endsWith("/fee-structures")) return Promise.resolve({ data: [] });
      return Promise.resolve({ data: [] });
    });
    render(<FeeStructureManagementPage />);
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
    render(<FeeStructureManagementPage />);
    expect(await screen.findByRole("option", { name: "BSc Computer Science" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Year 1" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Year 1 · Semester 1" })).toBeInTheDocument();
    expect(screen.queryByLabelText("Class")).not.toBeInTheDocument();
  });


  it("lets the admin edit a fee policy's head ranges by name", async () => {
    const user = userEvent.setup();
    render(<FeeStructureManagementPage />);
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

});
