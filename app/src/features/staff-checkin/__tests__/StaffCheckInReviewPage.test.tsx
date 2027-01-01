import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { staffCheckInApi, type CheckInInboxItem, type CheckInReviewedItem } from "../api/staffCheckInApi";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { id: "reviewer-1", tenantId: "tenant-1" } } }),
}));

vi.mock("../api/staffCheckInApi", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../api/staffCheckInApi")>()),
  staffCheckInApi: {
    listPendingReviews: vi.fn(),
    listReviewed: vi.fn(),
    approve: vi.fn(),
    reject: vi.fn(),
    downloadSelfie: vi.fn(),
  },
}));

import StaffCheckInReviewPage from "../pages/StaffCheckInReviewPage";

function item(overrides: Partial<CheckInInboxItem> = {}): CheckInInboxItem {
  return {
    staffAttendanceCheckinId: "checkin-1",
    approvalRequestId: "approval-1",
    staffUserId: "00000000-0000-0000-0000-0000staff001",
    institutionId: "inst-1",
    capturedAt: "2026-12-01T03:30:00Z",
    distanceFromInstitutionM: 35,
    gpsAccuracyMeters: 18,
    livenessConfidence: 0.41,
    status: "PROVISIONAL",
    photoFileId: "file-1",
    deviceType: "ANDROID",
    staffDisplayName: "Asha Rao",
    staffCode: "EMP-104",
    designation: "Assistant Professor",
    departmentName: "Physics",
    attendanceDate: "2026-12-01",
    latitude: 12.9716,
    longitude: 77.5946,
    ...overrides,
  };
}

function reviewedItem(overrides: Partial<CheckInReviewedItem> = {}): CheckInReviewedItem {
  return {
    staffAttendanceCheckinId: "checkin-9",
    approvalRequestId: "approval-9",
    staffUserId: "00000000-0000-0000-0000-0000staff009",
    institutionId: "inst-1",
    capturedAt: "2026-11-28T03:30:00Z",
    attendanceDate: "2026-11-28",
    distanceFromInstitutionM: 20,
    gpsAccuracyMeters: 10,
    livenessConfidence: 0.3,
    status: "REJECTED",
    photoFileId: "file-9",
    photoPurged: false,
    deviceType: "IOS",
    staffDisplayName: "Ravi Kumar",
    staffCode: "EMP-200",
    designation: "Lab Assistant",
    departmentName: "Chemistry",
    reviewedAt: "2026-11-29T05:00:00Z",
    reviewedByUserId: "reviewer-1",
    reviewedByDisplayName: "Dr Mehta",
    reviewedByMe: true,
    reviewNote: "Photo of a screen",
    decidedAfterDayEnd: true,
    ...overrides,
  };
}

function axiosError(status: number, data: Record<string, unknown>) {
  return Object.assign(new Error("Request failed"), { isAxiosError: true, response: { status, data } });
}

const decided = {
  staffAttendanceCheckinId: "checkin-1", institutionId: "inst-1", capturedAt: "2026-12-01T03:30:00Z",
  distanceFromInstitutionM: 35, gpsAccuracyMeters: 18, livenessConfidence: 0.41, approvalRequestId: "approval-1",
  reviewedAt: "2026-12-01T04:00:00Z", reviewNote: null, attendanceDate: "2026-12-01", today: true, photoPurged: false,
};

describe("StaffCheckInReviewPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(staffCheckInApi.listPendingReviews).mockResolvedValue([item()]);
    vi.mocked(staffCheckInApi.listReviewed).mockResolvedValue({ items: [reviewedItem()], nextBefore: null });
    vi.mocked(staffCheckInApi.downloadSelfie).mockResolvedValue(new Blob(["x"], { type: "image/jpeg" }));
    URL.createObjectURL = vi.fn(() => "blob:selfie");
    URL.revokeObjectURL = vi.fn();
  });

  it("shows the staff details, the selfie, GPS, time and device - no 'not available' placeholders", async () => {
    render(<StaffCheckInReviewPage />);
    expect(await screen.findByRole("img", { name: "Check-in selfie" })).toHaveAttribute("src", "blob:selfie");
    expect(staffCheckInApi.downloadSelfie).toHaveBeenCalledWith("tenant-1", "file-1");
    expect(screen.getAllByText("Asha Rao").length).toBeGreaterThan(0);
    expect(screen.getAllByText("EMP-104").length).toBeGreaterThan(0);
    expect(screen.getByText("Physics")).toBeInTheDocument();
    expect(screen.getByText("Assistant Professor")).toBeInTheDocument();
    expect(screen.getByText("ANDROID")).toBeInTheDocument();
    expect(screen.getByText("12.971600, 77.594600")).toBeInTheDocument();
    expect(screen.queryByText(/not available in this view/)).not.toBeInTheDocument();
    expect(screen.queryByText(/Staff reference/)).not.toBeInTheDocument();
  });

  it("shows GPS, distance, accuracy and the live-camera score without claiming identity verification", async () => {
    render(<StaffCheckInReviewPage />);
    expect(await screen.findByText("Live photo score (0 to 1)")).toBeInTheDocument();
    expect(screen.getByText("0.41")).toBeInTheDocument();
    expect(screen.getAllByText("35 m").length).toBeGreaterThan(0);
    expect(screen.getByText(/does not confirm who the person is/)).toBeInTheDocument();
    expect(screen.queryByText(/face verified|identity confirmed|identity verified/i)).not.toBeInTheDocument();
  });

  it("explains when the server refuses the photo", async () => {
    vi.mocked(staffCheckInApi.downloadSelfie).mockRejectedValue(axiosError(403, { code: "FORBIDDEN" }));
    render(<StaffCheckInReviewPage />);
    expect(await screen.findByText("You don't have access to this photo.")).toBeInTheDocument();
  });

  it("requires a reason to reject and does not call the server without one", async () => {
    render(<StaffCheckInReviewPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Reject" }));
    expect(await screen.findByText(/Enter a reason to reject this check-in/)).toBeInTheDocument();
    expect(staffCheckInApi.reject).not.toHaveBeenCalled();
  });

  it("rejects with the reason, then the Reviewed tab reloads from the server", async () => {
    vi.mocked(staffCheckInApi.reject).mockResolvedValue({ ...decided, status: "REJECTED", reviewNote: "Not on campus" });
    render(<StaffCheckInReviewPage />);
    fireEvent.change(await screen.findByLabelText(/Reason or remark/), { target: { value: "  Not on campus " } });
    vi.mocked(staffCheckInApi.listPendingReviews).mockResolvedValue([]);
    fireEvent.click(screen.getByRole("button", { name: "Reject" }));
    await waitFor(() => expect(staffCheckInApi.reject).toHaveBeenCalledWith("tenant-1", "checkin-1", "Not on campus"));
    expect(await screen.findByText(/will see your reason/)).toBeInTheDocument();
    vi.mocked(staffCheckInApi.listReviewed).mockResolvedValue({
      items: [reviewedItem({ staffAttendanceCheckinId: "checkin-1", staffDisplayName: "Asha Rao", reviewNote: "Not on campus", decidedAfterDayEnd: false })],
      nextBefore: null,
    });
    fireEvent.click(screen.getByRole("button", { name: /^Reviewed/ }));
    expect(await screen.findByText("Reason: Not on campus")).toBeInTheDocument();
    expect(staffCheckInApi.listReviewed).toHaveBeenCalledWith("tenant-1", undefined);
  });

  it("lists previously reviewed check-ins from the server, read-only, with older pages", async () => {
    vi.mocked(staffCheckInApi.listReviewed)
      .mockResolvedValueOnce({ items: [reviewedItem()], nextBefore: "2026-11-29T05:00:00Z" })
      .mockResolvedValueOnce({ items: [reviewedItem({ staffAttendanceCheckinId: "checkin-8", staffDisplayName: "Old One", status: "PRESENT", reviewNote: null })], nextBefore: null });
    render(<StaffCheckInReviewPage />);
    fireEvent.click(await screen.findByRole("button", { name: /^Reviewed/ }));
    const detail = await screen.findByTestId("reviewed-detail");
    expect(detail).toHaveTextContent("Rejected by You");
    expect(detail).toHaveTextContent("decided after its day ended");
    expect(detail).toHaveTextContent("Photo of a screen");
    expect(screen.queryByRole("button", { name: "Approve" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Reject" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Show older" }));
    expect(await screen.findByText("Old One")).toBeInTheDocument();
    expect(staffCheckInApi.listReviewed).toHaveBeenLastCalledWith("tenant-1", "2026-11-29T05:00:00Z");
    expect(screen.queryByRole("button", { name: "Show older" })).not.toBeInTheDocument();
  });

  it("says when a reviewed check-in's photo was deleted by retention", async () => {
    vi.mocked(staffCheckInApi.listReviewed).mockResolvedValue({
      items: [reviewedItem({ photoFileId: null, photoPurged: true })], nextBefore: null,
    });
    render(<StaffCheckInReviewPage />);
    fireEvent.click(await screen.findByRole("button", { name: /^Reviewed/ }));
    expect(await screen.findByText(/deleted after the retention period/)).toBeInTheDocument();
    expect(staffCheckInApi.downloadSelfie).not.toHaveBeenCalledWith("tenant-1", "file-9");
  });

  it("shows an empty and a denied state for the Reviewed tab", async () => {
    vi.mocked(staffCheckInApi.listReviewed).mockResolvedValueOnce({ items: [], nextBefore: null });
    const { unmount } = render(<StaffCheckInReviewPage />);
    fireEvent.click(await screen.findByRole("button", { name: /^Reviewed/ }));
    expect(await screen.findByText("No reviewed check-ins yet")).toBeInTheDocument();
    unmount();
    vi.mocked(staffCheckInApi.listReviewed).mockRejectedValueOnce(axiosError(403, { code: "FORBIDDEN" }));
    render(<StaffCheckInReviewPage />);
    fireEvent.click(await screen.findByRole("button", { name: /^Reviewed/ }));
    expect(await screen.findByText("You can't do this")).toBeInTheDocument();
  });

  it("approves without a remark", async () => {
    vi.mocked(staffCheckInApi.approve).mockResolvedValue({ ...decided, status: "PRESENT" });
    render(<StaffCheckInReviewPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Approve" }));
    expect(staffCheckInApi.approve).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("button", { name: "Approve check-in" }));
    await waitFor(() => expect(staffCheckInApi.approve).toHaveBeenCalledWith("tenant-1", "checkin-1", ""));
    expect(await screen.findByText(/is now marked present/)).toBeInTheDocument();
  });

  it("lists CHECK_IN_ONLY items as their own state that a higher authority can still decide", async () => {
    vi.mocked(staffCheckInApi.listPendingReviews).mockResolvedValue([item({ status: "CHECK_IN_ONLY" })]);
    vi.mocked(staffCheckInApi.reject).mockResolvedValue({ ...decided, status: "REJECTED", reviewNote: "Absent" });
    render(<StaffCheckInReviewPage />);
    expect((await screen.findAllByText("Check-in only")).length).toBeGreaterThan(0);
    expect(screen.getByText(/not counted as present or absent/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Approve" })).toBeEnabled();
    fireEvent.change(screen.getByLabelText(/Reason or remark/), { target: { value: "Absent" } });
    fireEvent.click(screen.getByRole("button", { name: "Reject" }));
    await waitFor(() => expect(staffCheckInApi.reject).toHaveBeenCalledWith("tenant-1", "checkin-1", "Absent"));
  });

  it("shows the server's message when a decision is refused", async () => {
    vi.mocked(staffCheckInApi.approve).mockRejectedValue(
      axiosError(422, { code: "CHECKIN_NOT_REVIEWABLE", message: "Only a provisional or check-in-only record can be reviewed." }),
    );
    render(<StaffCheckInReviewPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Approve" }));
    fireEvent.click(await screen.findByRole("button", { name: "Approve check-in" }));
    expect(await screen.findByText(/Only a provisional or check-in-only record can be reviewed/)).toBeInTheDocument();
  });

  it("shows an empty state when nothing is waiting", async () => {
    vi.mocked(staffCheckInApi.listPendingReviews).mockResolvedValue([]);
    render(<StaffCheckInReviewPage />);
    expect(await screen.findByText("You're all caught up")).toBeInTheDocument();
  });

  it("shows a permission-denied state on 403", async () => {
    vi.mocked(staffCheckInApi.listPendingReviews).mockRejectedValue(axiosError(403, { code: "FORBIDDEN" }));
    render(<StaffCheckInReviewPage />);
    expect(await screen.findByText("You can't do this")).toBeInTheDocument();
  });
});
