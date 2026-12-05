import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { StudentImportModal } from "./StudentImportModal";
import { userManagementService } from "../../user-management/api/userManagementService";
import { institutionService } from "../../institution-admin/api/institutionService";

vi.mock("../../user-management/api/userManagementService", () => ({
  userManagementService: {
    getImportTemplate: vi.fn(),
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
  render(
    <MemoryRouter>
      <StudentImportModal
        tenantId="t1"
        isOpen
        onClose={vi.fn()}
        onImportComplete={onImportComplete}
      />
    </MemoryRouter>,
  );
  return { onImportComplete };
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
  });

  it("preselects the only institution so the owner is not asked", async () => {
    renderModal();
    await waitFor(() =>
      expect((screen.getByLabelText("School or college") as HTMLSelectElement).value).toBe(
        "inst-1",
      ),
    );
  });

  it("downloads the names-based template, not the id-based one", async () => {
    vi.mocked(userManagementService.getImportTemplate).mockResolvedValue({
      data: { csvTemplate: "studentName\n" },
    } as never);
    URL.createObjectURL = vi.fn(() => "blob:x");
    URL.revokeObjectURL = vi.fn();
    renderModal();
    fireEvent.click(screen.getByRole("button", { name: /Download template/i }));
    await waitFor(() =>
      expect(userManagementService.getImportTemplate).toHaveBeenCalledWith(
        "t1",
        "STUDENT_FAMILIES",
      ),
    );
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
          rowData: "{}",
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
});
