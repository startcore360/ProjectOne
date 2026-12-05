import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { clearInstitutionsCache } from "../../../../hooks";
import { institutionService } from "../../../institution-admin/api/institutionService";
import { userManagementService } from "../../api/userManagementService";
import { StudentFamilyImportModal } from "./StudentFamilyImportModal";

vi.mock("../../../institution-admin/api/institutionService", () => ({
  institutionService: { listInstitutions: vi.fn() },
}));
vi.mock("../../api/userManagementService", () => ({
  userManagementService: {
    getStudentFamilyTemplate: vi.fn(),
    createUserImport: vi.fn(),
    listImportErrors: vi.fn(),
    startImport: vi.fn(),
  },
}));

describe("StudentFamilyImportModal", () => {
  afterEach(() => vi.clearAllMocks());
  beforeEach(() => {
    clearInstitutionsCache();
    Object.defineProperty(URL, "createObjectURL", { configurable: true, value: vi.fn(() => "blob:student-template") });
    Object.defineProperty(URL, "revokeObjectURL", { configurable: true, value: vi.fn() });
  });

  it("selects the institution-specific template endpoint for a college", async () => {
    vi.mocked(institutionService.listInstitutions).mockResolvedValueOnce({
      items: [{ institutionId: "college-1", institutionName: "North College", institutionType: "COLLEGE" }],
    } as never);
    vi.mocked(userManagementService.getStudentFamilyTemplate).mockResolvedValueOnce({
      data: { filename: "college.csv", csvTemplate: "studentName,programName,programYear,semester,sectionName" },
    } as never);
    render(<StudentFamilyImportModal tenantId="tenant-1" isOpen onClose={vi.fn()} onImportComplete={vi.fn()} />);

    await waitFor(() => expect(screen.getByLabelText("School or College (Required)")).toBeInTheDocument());
    fireEvent.change(screen.getByLabelText("School or College (Required)"), { target: { value: "college-1" } });
    expect(screen.getByText(/College template selected automatically/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Download CSV" }));

    await waitFor(() => expect(userManagementService.getStudentFamilyTemplate).toHaveBeenCalledWith("tenant-1", "college-1"));
  });

  it("keeps pre-validation disabled until an institution is chosen", async () => {
    vi.mocked(institutionService.listInstitutions).mockResolvedValueOnce({ items: [] } as never);
    render(<StudentFamilyImportModal tenantId="tenant-1" isOpen onClose={vi.fn()} onImportComplete={vi.fn()} />);
    fireEvent.change(screen.getByLabelText("Or paste CSV text"), { target: { value: "studentName\nA Student" } });
    const submit = await screen.findByRole("button", { name: "Check the rows" });
    expect(submit).toBeDisabled();
    fireEvent.click(submit);
    expect(userManagementService.createUserImport).not.toHaveBeenCalled();
  });
});
