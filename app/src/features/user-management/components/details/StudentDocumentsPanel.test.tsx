import { render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { studentOnboardingService } from "../../api/studentOnboardingService";
import { StudentDocumentsPanel } from "./StudentDocumentsPanel";

vi.mock("../../api/studentOnboardingService", () => ({
  studentOnboardingService: {
    listDocuments: vi.fn(),
    uploadDocument: vi.fn(),
    markSeenInPerson: vi.fn(),
    verify: vi.fn(),
    reject: vi.fn(),
  },
}));

describe("StudentDocumentsPanel", () => {
  afterEach(() => vi.clearAllMocks());

  it("shows the pending count and scanner wait message without enabling verification", async () => {
    vi.mocked(studentOnboardingService.listDocuments).mockResolvedValue({
      data: [{
        id: "doc-1", documentTypeId: "type-1", documentTypeName: "Birth certificate", required: true,
        fileId: "file-1", status: "SUBMITTED", rejectionReason: null, scanStatus: "PENDING",
        seenInPerson: false, seenByName: null, seenAt: null, verifiedAt: null,
      }],
    } as never);
    render(<StudentDocumentsPanel tenantId="tenant-1" studentId="student-1" />);

    await waitFor(() => expect(screen.getByText("1 pending")).toBeInTheDocument());
    expect(screen.getByText(/The file is waiting for a security check/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Verify" })).toBeDisabled();
  });

  it("renders a clear empty state when there are no checklist rows", async () => {
    vi.mocked(studentOnboardingService.listDocuments).mockResolvedValue({ data: [] } as never);
    render(<StudentDocumentsPanel tenantId="tenant-1" studentId="student-1" />);
    expect(await screen.findByText(/No document checklist items are configured/i)).toBeInTheDocument();
  });
});
