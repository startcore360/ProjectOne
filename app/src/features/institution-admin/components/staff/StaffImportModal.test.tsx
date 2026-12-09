import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { staffImportService } from "../../api/staffImportService";
import { StaffImportModal } from "./StaffImportModal";

vi.mock("../../api/staffImportService", () => ({
  staffImportService: {
    template: vi.fn(),
    templateXlsx: vi.fn(),
    checkFile: vi.fn(),
    check: vi.fn(),
    start: vi.fn(),
    errors: vi.fn(),
    signInSheet: vi.fn(),
  },
}));

describe("StaffImportModal", () => {
  beforeEach(() => {
    vi.mocked(staffImportService.template).mockResolvedValue({
      data: {
        columns: [
          { header: "role", required: true, note: "Only one Principal per school.", choices: ["Teacher"] },
        ],
      },
    } as never);
  });

  it("explains every column in the window, from the server's template", async () => {
    render(
      <StaffImportModal tenantId="tenant" institutionId="institution" isOpen onClose={() => {}} onComplete={() => {}} />,
    );
    fireEvent.click(screen.getByText("What to put in each column"));
    expect(await screen.findByText("Only one Principal per school.")).toBeInTheDocument();
    expect(staffImportService.template).toHaveBeenCalledWith("tenant", "institution");
  });

  it("shows the institution CSV workflow and the required staff fields", () => {
    render(
      <StaffImportModal
        tenantId="tenant"
        institutionId="institution"
        isOpen
        onClose={() => {}}
        onComplete={() => {}}
      />,
    );
    expect(screen.getByText(/An Excel file with every detail/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Check staff file" })).toBeInTheDocument();
    expect(screen.getByText(/emergency contact/)).toBeInTheDocument();
    expect(screen.getByText(/Salary and bank are added on each staff page/)).toBeInTheDocument();
  });

  it("sends an Excel file to the server as it is", async () => {
    const checkFile = vi.mocked(staffImportService.checkFile).mockResolvedValue({
      data: { importJobId: "job", status: "VALIDATED", totalRows: 1, validRows: 1, errorRows: 0 },
    } as never);
    const check = vi.mocked(staffImportService.check);
    render(
      <StaffImportModal tenantId="tenant" institutionId="institution" isOpen onClose={() => {}} onComplete={() => {}} />,
    );
    const file = new File(["PK"], "staff.xlsx", {
      type: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    });
    fireEvent.change(document.querySelector('input[type="file"]') as HTMLInputElement, { target: { files: [file] } });
    expect(await screen.findByText("Ready to check: staff.xlsx")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Check staff file" }));
    await waitFor(() => expect(checkFile).toHaveBeenCalledWith("tenant", "institution", file));
    expect(check).not.toHaveBeenCalled();
  });

  it("after Add, says nobody was added and lists why each row was refused", async () => {
    vi.mocked(staffImportService.checkFile).mockResolvedValue({
      data: { importJobId: "job", status: "VALIDATED", totalRows: 2, validRows: 1, errorRows: 1 },
    } as never);
    vi.mocked(staffImportService.start).mockResolvedValue({
      data: { importJobId: "job", status: "COMPLETED", totalRows: 2, validRows: 0, errorRows: 2 },
    } as never);
    const errors = vi
      .mocked(staffImportService.errors)
      .mockResolvedValueOnce({
        data: [{ id: "e1", rowNumber: 3, fieldName: "classes", errorMessage: "Use Class/Section." }],
      } as never)
      .mockResolvedValueOnce({
        data: [
          { id: "e1", rowNumber: 3, fieldName: "classes", errorMessage: "Use Class/Section." },
          { id: "e2", rowNumber: 2, fieldName: "row", errorMessage: "The joining date cannot be in the future.", rowData: '{"fullName":"Asha Rao"}' },
        ],
      } as never);
    render(
      <StaffImportModal tenantId="tenant" institutionId="institution" isOpen onClose={() => {}} onComplete={() => {}} />,
    );
    const file = new File(["PK"], "staff.xlsx");
    fireEvent.change(document.querySelector('input[type="file"]') as HTMLInputElement, { target: { files: [file] } });
    await screen.findByText("Ready to check: staff.xlsx");
    fireEvent.click(screen.getByRole("button", { name: "Check staff file" }));
    fireEvent.click(await screen.findByRole("button", { name: "Add 1 staff" }));
    expect(await screen.findByText(/No staff were added/)).toBeInTheDocument();
    expect(await screen.findByText("The joining date cannot be in the future.")).toBeInTheDocument();
    expect(screen.getByText("Asha Rao")).toBeInTheDocument();
    expect(errors).toHaveBeenCalledTimes(2);
  });
});
