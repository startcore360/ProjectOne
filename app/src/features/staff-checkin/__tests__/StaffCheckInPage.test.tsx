import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { staffCheckInApi, type CheckInConsentResponse, type CheckInStatusResponse } from "../api/staffCheckInApi";
import { CaptureError, captureFrames, getPosition, openCamera } from "../lib/deviceCapture";
import { CONSENT_TEXT_VERSION } from "../lib/checkInPresentation";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { id: "user-1", tenantId: "tenant-1" } } }),
}));

vi.mock("../api/staffCheckInApi", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../api/staffCheckInApi")>()),
  staffCheckInApi: {
    listOwn: vi.fn(),
    uploadSelfie: vi.fn(),
    submit: vi.fn(),
    getConsent: vi.fn(),
    recordConsent: vi.fn(),
  },
}));

vi.mock("../lib/deviceCapture", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../lib/deviceCapture")>()),
  openCamera: vi.fn(),
  getPosition: vi.fn(),
  captureFrames: vi.fn(),
  stopStream: vi.fn(),
  detectDeviceType: () => "WEB",
}));

vi.mock("../../../services/axios", () => ({ default: { post: vi.fn() } }));

import api from "../../../services/axios";
import StaffCheckInPage from "../pages/StaffCheckInPage";

function consent(overrides: Partial<CheckInConsentResponse> = {}): CheckInConsentResponse {
  return {
    consentTextVersion: CONSENT_TEXT_VERSION,
    consented: true,
    consentedAt: "2026-11-30T04:00:00Z",
    institutionId: "inst-1",
    retentionDays: 90,
    timezone: "Asia/Kolkata",
    localDate: "2026-12-01",
    ...overrides,
  };
}

function record(overrides: Partial<CheckInStatusResponse> = {}): CheckInStatusResponse {
  return {
    staffAttendanceCheckinId: "checkin-1",
    institutionId: "inst-1",
    capturedAt: new Date().toISOString(),
    distanceFromInstitutionM: 42,
    gpsAccuracyMeters: 12,
    livenessConfidence: 0.9,
    status: "PRESENT",
    approvalRequestId: null,
    reviewedAt: null,
    reviewNote: null,
    attendanceDate: "2026-12-01",
    today: true,
    photoPurged: false,
    ...overrides,
  };
}

function axiosError(status: number, data: Record<string, unknown>) {
  return Object.assign(new Error("Request failed"), { isAxiosError: true, response: { status, data } });
}

const fakeStream = { getTracks: () => [] } as unknown as MediaStream;

async function startCamera() {
  fireEvent.click(await screen.findByRole("button", { name: "Start camera" }));
}

describe("StaffCheckInPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
    vi.mocked(staffCheckInApi.getConsent).mockResolvedValue(consent());
    vi.mocked(staffCheckInApi.listOwn).mockResolvedValue([]);
    vi.mocked(openCamera).mockResolvedValue(fakeStream);
    vi.mocked(getPosition).mockResolvedValue({ latitude: 12.97, longitude: 77.59, accuracyMeters: 14.257, takenAt: Date.now() });
    vi.mocked(captureFrames).mockResolvedValue({ photo: new Blob(["x"], { type: "image/jpeg" }), framesBase64: ["AAA", "BBB", "CCC"] });
    vi.mocked(staffCheckInApi.uploadSelfie).mockResolvedValue({
      fileId: "file-1", contentType: "image/jpeg", sizeBytes: 1, scanStatus: "CLEAN", status: "ACTIVE", createdAt: "",
    });
  });

  it("shows CHECK_IN_ONLY as its own state, never as present or absent, and hides the capture button", async () => {
    vi.mocked(staffCheckInApi.listOwn).mockResolvedValue([record({ status: "CHECK_IN_ONLY" })]);
    render(<StaffCheckInPage />);
    const today = await screen.findByTestId("today-status");
    expect(today).toHaveTextContent("Check-in only");
    expect(today).toHaveTextContent("not counted as present or absent");
    expect(today).not.toHaveTextContent(/^Present$/);
    expect(screen.queryByText("Present")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Start camera" })).not.toBeInTheDocument();
  });

  it("shows each status with its own label and the rejection reason", async () => {
    vi.mocked(staffCheckInApi.listOwn).mockResolvedValue([
      record({ staffAttendanceCheckinId: "a", status: "REJECTED", reviewNote: "Photo is of a screen" }),
      record({ staffAttendanceCheckinId: "b", status: "PRESENT", capturedAt: "2026-11-28T03:30:00Z", today: false }),
      record({ staffAttendanceCheckinId: "c", status: "PROVISIONAL", capturedAt: "2026-11-27T03:30:00Z", today: false }),
    ]);
    render(<StaffCheckInPage />);
    expect(await screen.findByTestId("today-status")).toHaveTextContent("Rejected");
    expect(screen.getAllByText(/Photo is of a screen/).length).toBeGreaterThan(0);
    expect(screen.getByText("Present")).toBeInTheDocument();
    expect(screen.getByText("Awaiting approval")).toBeInTheDocument();
  });

  it("asks for consent from the server, states the real retention, and records it on the server", async () => {
    vi.mocked(staffCheckInApi.getConsent).mockResolvedValue(consent({ consented: false, consentedAt: null }));
    vi.mocked(staffCheckInApi.recordConsent).mockResolvedValue(consent());
    render(<StaffCheckInPage />);
    expect(await screen.findByText("Before your first check-in")).toBeInTheDocument();
    expect(screen.getByText(/not used to recognise your face/)).toBeInTheDocument();
    expect(screen.getByText(/deleted automatically 90 days after you check in/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Start camera" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "I understand, continue" }));
    expect(await screen.findByRole("button", { name: "Start camera" })).toBeInTheDocument();
    expect(staffCheckInApi.recordConsent).toHaveBeenCalledWith("tenant-1", CONSENT_TEXT_VERSION);
    // Nothing about consent is kept in the browser any more.
    expect(window.localStorage.length).toBe(0);
  });

  it("ignores any browser-stored consent: the server's answer decides", async () => {
    window.localStorage.setItem(`edu360.staffCheckinConsent.staff-checkin-consent-v1.user-1`, "2026-01-01T00:00:00Z");
    vi.mocked(staffCheckInApi.getConsent).mockResolvedValue(consent({ consented: false, consentedAt: null }));
    render(<StaffCheckInPage />);
    expect(await screen.findByText("Before your first check-in")).toBeInTheDocument();
  });

  it("keeps the notice and shows the error when recording consent fails", async () => {
    vi.mocked(staffCheckInApi.getConsent).mockResolvedValue(consent({ consented: false }));
    vi.mocked(staffCheckInApi.recordConsent).mockRejectedValue(
      axiosError(422, { code: "CONSENT_VERSION_MISMATCH", message: "The check-in notice has changed." }),
    );
    render(<StaffCheckInPage />);
    fireEvent.click(await screen.findByRole("button", { name: "I understand, continue" }));
    expect(await screen.findByText(/The check-in notice has changed/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Start camera" })).not.toBeInTheDocument();
  });

  it("asks for consent again when the server refuses a check-in for missing consent", async () => {
    vi.mocked(staffCheckInApi.submit).mockRejectedValue(
      axiosError(422, { code: "CHECKIN_CONSENT_REQUIRED", message: "Read and accept the check-in notice before checking in." }),
    );
    render(<StaffCheckInPage />);
    await startCamera();
    const submit = await screen.findByRole("button", { name: "Check in now" });
    await waitFor(() => expect(submit).toBeEnabled());
    vi.mocked(staffCheckInApi.getConsent).mockResolvedValue(consent({ consented: false }));
    fireEvent.click(submit);
    expect(await screen.findByText("Before your first check-in")).toBeInTheDocument();
  });

  it("uses the server's 'today' flag, not the browser clock, to decide today's state", async () => {
    // Captured 'now' by the browser clock but on a different institution-local day: capture is offered.
    vi.mocked(staffCheckInApi.listOwn).mockResolvedValue([record({ today: false, capturedAt: new Date().toISOString() })]);
    render(<StaffCheckInPage />);
    expect(await screen.findByRole("button", { name: "Start camera" })).toBeInTheDocument();
    expect(screen.queryByTestId("today-status")).not.toBeInTheDocument();
  });

  it("shows when a past photo was deleted by retention", async () => {
    vi.mocked(staffCheckInApi.listOwn).mockResolvedValue([record({ today: false, photoPurged: true, capturedAt: "2026-05-01T03:30:00Z" })]);
    render(<StaffCheckInPage />);
    expect(await screen.findByText(/Photo deleted after the retention period/)).toBeInTheDocument();
  });

  it("explains a blocked camera and offers to try again", async () => {
    vi.mocked(openCamera).mockRejectedValue(new CaptureError("camera-denied", "blocked"));
    render(<StaffCheckInPage />);
    await startCamera();
    expect(await screen.findByText(/Camera access is blocked/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
    expect(getPosition).not.toHaveBeenCalled();
  });

  it("explains blocked location and does not allow checking in without it", async () => {
    vi.mocked(getPosition).mockRejectedValue(new CaptureError("location-denied", "blocked"));
    render(<StaffCheckInPage />);
    await startCamera();
    expect(await screen.findByText(/Location access is blocked/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Check in now" })).toBeDisabled();
  });

  it("submits the uploaded selfie, frames, location and device type, then shows the result", async () => {
    vi.mocked(staffCheckInApi.submit).mockResolvedValue(record({ status: "PROVISIONAL" }));
    render(<StaffCheckInPage />);
    await startCamera();
    const submit = await screen.findByRole("button", { name: "Check in now" });
    await waitFor(() => expect(submit).toBeEnabled());
    fireEvent.click(submit);
    expect(await screen.findByTestId("today-status")).toHaveTextContent("Awaiting approval");
    expect(staffCheckInApi.submit).toHaveBeenCalledWith("tenant-1", {
      photoFileId: "file-1",
      latitude: 12.97,
      longitude: 77.59,
      gpsAccuracyMeters: 14.26,
      deviceType: "WEB",
      livenessFrames: ["AAA", "BBB", "CCC"],
    });
  });

  it("shows 'already checked in' on a 409 instead of the capture button", async () => {
    vi.mocked(staffCheckInApi.submit).mockRejectedValue(
      axiosError(409, { code: "DUPLICATE_RESOURCE", message: "You have already checked in today." }),
    );
    render(<StaffCheckInPage />);
    await startCamera();
    const submit = await screen.findByRole("button", { name: "Check in now" });
    await waitFor(() => expect(submit).toBeEnabled());
    fireEvent.click(submit);
    expect(await screen.findByText("You have already checked in today.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Check in now" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Start camera" })).not.toBeInTheDocument();
  });

  it("shows a hard geofence block with the server message and what to do, with no bypass", async () => {
    vi.mocked(staffCheckInApi.submit).mockRejectedValue(
      axiosError(422, { code: "OUTSIDE_GEOFENCE", message: "Check-in location is outside the institution's configured geofence." }),
    );
    render(<StaffCheckInPage />);
    await startCamera();
    const submit = await screen.findByRole("button", { name: "Check in now" });
    await waitFor(() => expect(submit).toBeEnabled());
    fireEvent.click(submit);
    const alert = await screen.findByText(/outside the institution's configured geofence/);
    expect(alert.closest("[role='alert']")).toHaveTextContent(/Move onto the campus/);
    expect(screen.queryByRole("button", { name: /anyway|bypass|override/i })).not.toBeInTheDocument();
  });

  it("shows a GPS accuracy block with a precise-location hint", async () => {
    vi.mocked(staffCheckInApi.submit).mockRejectedValue(
      axiosError(422, { code: "GPS_ACCURACY_TOO_LOW", message: "Reported GPS accuracy is worse than this institution's threshold of 50 m." }),
    );
    render(<StaffCheckInPage />);
    await startCamera();
    const submit = await screen.findByRole("button", { name: "Check in now" });
    await waitFor(() => expect(submit).toBeEnabled());
    fireEvent.click(submit);
    expect(await screen.findByText(/Turn on precise location/)).toBeInTheDocument();
  });

  it("N2: checks out and asks for a correction from the same page", async () => {
    vi.mocked(api.post).mockResolvedValue({ data: { workedMinutes: 480, status: "PRESENT" } } as never);
    render(<StaffCheckInPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Check out" }));
    expect(await screen.findByText(/Worked time: 480 minutes/)).toBeInTheDocument();
    expect(api.post).toHaveBeenCalledWith("/api/tenants/tenant-1/me/attendance-checkouts");
    const send = screen.getByRole("button", { name: "Send correction" });
    expect(send).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/Correct check-in time/), { target: { value: "08:15" } });
    fireEvent.change(screen.getByLabelText(/Reason for correction/), { target: { value: "The network was down at the gate." } });
    fireEvent.click(send);
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(
      "/api/tenants/tenant-1/me/attendance-corrections",
      expect.objectContaining({ institutionId: "inst-1", checkOutAt: null, reason: "The network was down at the gate." }),
    ));
  });

  it("shows a permission-denied state when the server refuses the history", async () => {
    vi.mocked(staffCheckInApi.listOwn).mockRejectedValue(axiosError(403, { code: "FORBIDDEN" }));
    render(<StaffCheckInPage />);
    expect(await screen.findByText("You can't do this")).toBeInTheDocument();
  });
});
