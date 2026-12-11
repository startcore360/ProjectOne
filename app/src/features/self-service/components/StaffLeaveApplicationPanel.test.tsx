import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import StaffLeaveApplicationPanel from "./StaffLeaveApplicationPanel";
import { selfServiceApi } from "../api/selfServiceApi";

vi.mock("../api/selfServiceApi", () => ({
  selfServiceApi: {
    getStaffLeaveTypes: vi.fn(),
    uploadLeaveDocument: vi.fn(),
    submitLeaveRequest: vi.fn(),
  },
}));

describe("StaffLeaveApplicationPanel supporting documents", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(selfServiceApi.getStaffLeaveTypes).mockResolvedValue([{
      leaveTypeId: "leave-type-1", institutionId: "institution-1",
      leaveCode: "SICK", leaveName: "Sick leave", tracksBalance: true, isLossOfPay: false,
    }]);
    vi.mocked(selfServiceApi.submitLeaveRequest).mockResolvedValue();
  });

  async function fillRequest() {
    await screen.findByLabelText(/Leave type/);
    fireEvent.change(screen.getByLabelText(/Start date/), { target: { value: "2026-12-01" } });
    fireEvent.change(screen.getByLabelText(/End date/), { target: { value: "2026-12-03" } });
    fireEvent.change(screen.getByLabelText(/Reason/), { target: { value: "Rest and recovery" } });
  }

  it("uploads through the scan flow and submits the resulting documentFileId", async () => {
    vi.mocked(selfServiceApi.uploadLeaveDocument).mockResolvedValue({
      fileId: "file-1", originalFilename: "medical-note.pdf", scanStatus: "PENDING", status: "ACTIVE",
    });
    const onSubmitted = vi.fn();
    render(<StaffLeaveApplicationPanel tenantId="tenant-1" onSubmitted={onSubmitted} />);
    await fillRequest();
    const file = new File(["evidence"], "medical-note.pdf", { type: "application/pdf" });
    fireEvent.change(screen.getByLabelText(/Supporting document/), { target: { files: [file] } });
    fireEvent.click(screen.getByRole("button", { name: "Submit leave request" }));

    await waitFor(() => expect(selfServiceApi.uploadLeaveDocument).toHaveBeenCalledWith("tenant-1", "institution-1", file));
    await waitFor(() => expect(selfServiceApi.submitLeaveRequest).toHaveBeenCalledWith("tenant-1",
      expect.objectContaining({ documentFileId: "file-1" })));
    expect((await screen.findAllByText(/awaiting security scanning/i)).length).toBeGreaterThan(0);
    expect(onSubmitted).toHaveBeenCalledOnce();
  });

  it("does not submit a document quarantined by the scanner", async () => {
    vi.mocked(selfServiceApi.uploadLeaveDocument).mockResolvedValue({
      fileId: "file-2", originalFilename: "unsafe.pdf", scanStatus: "INFECTED", status: "QUARANTINED",
    });
    render(<StaffLeaveApplicationPanel tenantId="tenant-1" onSubmitted={vi.fn()} />);
    await fillRequest();
    const file = new File(["unsafe"], "unsafe.pdf", { type: "application/pdf" });
    fireEvent.change(screen.getByLabelText(/Supporting document/), { target: { files: [file] } });
    fireEvent.click(screen.getByRole("button", { name: "Submit leave request" }));

    expect(await screen.findByText(/did not pass security checks/i)).toBeInTheDocument();
    expect(selfServiceApi.submitLeaveRequest).not.toHaveBeenCalled();
  });

  it("submits without an attachment when policy does not require one", async () => {
    render(<StaffLeaveApplicationPanel tenantId="tenant-1" onSubmitted={vi.fn()} />);
    await fillRequest();
    fireEvent.click(screen.getByRole("button", { name: "Submit leave request" }));
    await waitFor(() => expect(selfServiceApi.submitLeaveRequest).toHaveBeenCalledWith("tenant-1",
      expect.not.objectContaining({ documentFileId: expect.anything() })));
    expect(selfServiceApi.uploadLeaveDocument).not.toHaveBeenCalled();
  });
});
