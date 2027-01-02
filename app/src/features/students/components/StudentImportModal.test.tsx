import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { StudentImportModal } from "./StudentImportModal";
import { userManagementService } from "../../user-management/api/userManagementService";
import { institutionService } from "../../institution-admin/api/institutionService";

vi.mock("../../user-management/api/userManagementService", () => ({
  userManagementService: {
    getImportTemplate: vi.fn(),
    getStudentFamilyTemplate: vi.fn(),
    getStudentFamilyTemplateXlsx: vi.fn(),
    checkStudentFamilyFile: vi.fn(),
    createUserImport: vi.fn(),
    listImportErrors: vi.fn(),
    startImport: vi.fn(),
  },
}));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: { listInstitutions: vi.fn() },
}));

const job = (over: Record<string, unknown> = {}) => ({
  importJobId: "job-1",
  status: "VALIDATED",
  importKind: "STUDENT_FAMILIES",
  totalRows: 2,
  validRows: 2,
  errorRows: 0,
  importMode: "CLEAN_ONLY",
  createdAt: "2026-11-29T00:00:00Z",
  ...over,
});

function renderModal() {
  const onImportComplete = vi.fn();
  const onClose = vi.fn();
  render(
    <MemoryRouter>
      <StudentImportModal
        tenantId="t1"
        isOpen
        onClose={onClose}
        onImportComplete={onImportComplete}
      />
    </MemoryRouter>,
  );
  return { onImportComplete, onClose };
}

async function paste(text: string) {
  fireEvent.click(screen.getByText(/No file\? Paste the rows instead/i));
  fireEvent.change(await screen.findByLabelText("CSV text"), { target: { value: text } });
}

describe("StudentImportModal", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({
      items: [
        { institutionId: "inst-1", institutionName: "Northbridge School", institutionCode: "NB" },
      ],
    } as never);
    vi.mocked(userManagementService.getStudentFamilyTemplate).mockResolvedValue({
      data: {
        csvTemplate: "studentName\n",
        columns: [
          { header: "studentName", required: true, note: "The student's full name.", choices: [] },
          {
            header: "gender",
            required: false,
            note: "Female, Male, Non binary or Undisclosed.",
            choices: ["Female", "Male"],
          },
        ],
      },
    } as never);
  });

  it("preselects the only institution so the owner is not asked", async () => {
    renderModal();
    await waitFor(() =>
      expect((screen.getByLabelText("School or college") as HTMLSelectElement).value).toBe(
        "inst-1",
      ),
    );
  });

  it("downloads the Excel template made for the chosen school", async () => {
    vi.mocked(userManagementService.getStudentFamilyTemplateXlsx).mockResolvedValue({
      data: new Blob(["PK"]),
    } as never);
    URL.createObjectURL = vi.fn(() => "blob:x");
    URL.revokeObjectURL = vi.fn();
    renderModal();
    const download = screen.getByRole("button", { name: /Download template/i });
    await waitFor(() => expect(download).toBeEnabled());
    fireEvent.click(download);
    await waitFor(() =>
      expect(userManagementService.getStudentFamilyTemplateXlsx).toHaveBeenCalledWith("t1", "inst-1"),
    );
  });

  it("explains every column in the window, from the server's template", async () => {
    renderModal();
    fireEvent.click(screen.getByText("What to put in each column"));
    expect(await screen.findByText("The student's full name.")).toBeInTheDocument();
    expect(screen.getByText("Choose from: Female, Male")).toBeInTheDocument();
    expect(screen.getByText("Required")).toBeInTheDocument();
  });

  it("sends an Excel file to the server as it is", async () => {
    vi.mocked(userManagementService.checkStudentFamilyFile).mockResolvedValue({ data: job() } as never);
    renderModal();
    await waitFor(() =>
      expect((screen.getByLabelText("School or college") as HTMLSelectElement).value).toBe(
        "inst-1",
      ),
    );
    const file = new File(["PK"], "students.xlsx", {
      type: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    });
    fireEvent.change(document.querySelector('input[type="file"]') as HTMLInputElement, {
      target: { files: [file] },
    });
    expect(await screen.findByText("Ready to check: students.xlsx")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Check my file/i }));
    await waitFor(() =>
      expect(userManagementService.checkStudentFamilyFile).toHaveBeenCalledWith("t1", "inst-1", file),
    );
    expect(userManagementService.createUserImport).not.toHaveBeenCalled();
  });

  it("checks the file, then adds every student when all rows are clean", async () => {
    vi.mocked(userManagementService.createUserImport).mockResolvedValue({ data: job() } as never);
    vi.mocked(userManagementService.startImport).mockResolvedValue({
      data: job({ status: "COMPLETED", validRows: 2 }),
    } as never);
    const { onImportComplete } = renderModal();
    await waitFor(() =>
      expect((screen.getByLabelText("School or college") as HTMLSelectElement).value).toBe(
        "inst-1",
      ),
    );
    await paste("studentName\nAsha\nArun\n");
    fireEvent.click(screen.getByRole("button", { name: /Check my file/i }));
    expect(await screen.findByText(/All 2 rows look good/i)).toBeInTheDocument();
    expect(userManagementService.createUserImport).toHaveBeenCalledWith(
      "t1",
      expect.stringContaining("Asha"),
      "inst-1",
      "STUDENT_FAMILIES",
    );
    fireEvent.click(screen.getByRole("button", { name: /Add 2 students/i }));
    expect(
      await screen.findByText(/2 students were added with their guardians/i),
    ).toBeInTheDocument();
    expect(onImportComplete).toHaveBeenCalled();
  });

  it("explains each bad row in plain words and offers to add only the ready rows", async () => {
    vi.mocked(userManagementService.createUserImport).mockResolvedValue({
      data: job({ validRows: 1, errorRows: 1 }),
    } as never);
    vi.mocked(userManagementService.listImportErrors).mockResolvedValue({
      data: [
        {
          id: "e1",
          rowNumber: 3,
          fieldName: "sectionName",
          errorCode: "SECTION_NOT_FOUND",
          errorMessage:
            "Class '9' is not set up yet. Open Setup > Academic structure and add this class.",
          rowData: '{"fullName":"Arun Kumar"}',
        },
      ],
    } as never);
    renderModal();
    await waitFor(() =>
      expect((screen.getByLabelText("School or college") as HTMLSelectElement).value).toBe(
        "inst-1",
      ),
    );
    await paste("studentName\nAsha\nArun\n");
    fireEvent.click(screen.getByRole("button", { name: /Check my file/i }));
    expect(await screen.findByText(/Row 3/)).toBeInTheDocument();
    // Whose row it is, and the column in plain words (not "sectionName").
    expect(screen.getByText("Arun Kumar")).toBeInTheDocument();
    expect(screen.getByText("Class and section")).toBeInTheDocument();
    expect(screen.queryByText("sectionName")).not.toBeInTheDocument();
    expect(screen.getByText(/Open Setup > Academic structure/)).toBeInTheDocument();
    expect(screen.getByText(/contact EDU 360 support/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Add the 1 ready student now/i })).toBeEnabled();
  });

  it("tells the owner nothing was saved and who to contact when the check fails", async () => {
    vi.mocked(userManagementService.createUserImport).mockRejectedValue(new Error("Network Error"));
    renderModal();
    await waitFor(() =>
      expect((screen.getByLabelText("School or college") as HTMLSelectElement).value).toBe(
        "inst-1",
      ),
    );
    await paste("studentName\nAsha\n");
    fireEvent.click(screen.getByRole("button", { name: /Check my file/i }));
    expect(await screen.findByText(/Nothing was added to your school yet/i)).toBeInTheDocument();
    expect(screen.getByText(/contact EDU 360 support from the Support page/i)).toBeInTheDocument();
  });

  it("asks before closing while the sign-in sheet has not been downloaded", async () => {
    vi.mocked(userManagementService.createUserImport).mockResolvedValue({ data: job() } as never);
    vi.mocked(userManagementService.startImport).mockResolvedValue({
      data: job({ status: "COMPLETED", signInSheetAvailable: true }),
    } as never);
    const { onClose } = renderModal();
    await waitFor(() =>
      expect((screen.getByLabelText("School or college") as HTMLSelectElement).value).toBe("inst-1"),
    );
    await paste("studentName\nAsha\n");
    fireEvent.click(screen.getByRole("button", { name: /Check my file/i }));
    fireEvent.click(await screen.findByRole("button", { name: /Add 2 students/i }));
    fireEvent.click(await screen.findByRole("button", { name: "Done" }));
    expect(screen.getByText("Download the sign-in sheet first?")).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Close anyway" }));
    expect(onClose).toHaveBeenCalled();
  });
});
