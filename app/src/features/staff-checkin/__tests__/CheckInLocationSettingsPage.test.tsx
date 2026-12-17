import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { staffCheckInApi, type LocationConfigResponse } from "../api/staffCheckInApi";
import { validateLocationForm, type LocationFormValues } from "../lib/checkInPresentation";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { id: "principal-1", tenantId: "tenant-1" } } }),
}));

vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({ useActiveInstitutionId: () => "inst-1" }));

vi.mock("../api/staffCheckInApi", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../api/staffCheckInApi")>()),
  staffCheckInApi: {
    getLocationConfig: vi.fn(),
    saveLocationConfig: vi.fn(),
  },
}));

vi.mock("../lib/mapProvider", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../lib/mapProvider")>()),
  searchPlaces: vi.fn(),
  describePoint: vi.fn(),
}));

// Leaflet needs a real browser layout; the map is replaced by a button that "clicks" a fixed spot.
vi.mock("../components/LocationMap", () => ({
  LocationMap: ({ onPick, latitude, longitude }: { onPick: (lat: number, lng: number) => void; latitude: number | null; longitude: number | null }) => (
    <button type="button" onClick={() => onPick(12.9716, 77.5946)}>Click the map (pin at {String(latitude)},{String(longitude)})</button>
  ),
}));

import { describePoint, searchPlaces } from "../lib/mapProvider";
import CheckInLocationSettingsPage from "../pages/CheckInLocationSettingsPage";

const VALID: LocationFormValues = {
  latitude: "12.9716",
  longitude: "77.5946",
  radiusMeters: "200",
  gpsAccuracyThresholdMeters: "50",
  timezone: "Asia/Kolkata",
  retentionDays: "180",
  approverForPrincipalRole: "",
  addressText: "",
};

const SAVED: LocationConfigResponse = {
  institutionAttendanceLocationId: "loc-1",
  institutionId: "inst-1",
  latitude: 12.9716,
  longitude: 77.5946,
  radiusMeters: 200,
  gpsAccuracyThresholdMeters: 50,
  timezone: "Asia/Kolkata",
  retentionDays: 180,
  approverForPrincipalRole: "MANAGEMENT",
  rowVersion: 3,
  blockedReviewCount: 0,
};

function axiosError(status: number, data: Record<string, unknown>) {
  return Object.assign(new Error("Request failed"), { isAxiosError: true, response: { status, data } });
}

describe("validateLocationForm (matches AttendanceLocationConfigService limits)", () => {
  it("accepts the maximum radius and accuracy and rejects one more", () => {
    expect(validateLocationForm({ ...VALID, radiusMeters: "5000", gpsAccuracyThresholdMeters: "1000" })).toEqual({});
    const errors = validateLocationForm({ ...VALID, radiusMeters: "5001", gpsAccuracyThresholdMeters: "1001" });
    expect(errors.radiusMeters).toMatch(/1 to 5000/);
    expect(errors.gpsAccuracyThresholdMeters).toMatch(/1 to 1000/);
  });

  it("rejects zero, negatives, decimals, bad coordinates, unknown time zones and empty retention", () => {
    const errors = validateLocationForm({
      ...VALID, latitude: "91", longitude: "-181", radiusMeters: "0", gpsAccuracyThresholdMeters: "12.5",
      timezone: "Mars/Olympus", retentionDays: "",
    });
    expect(Object.keys(errors).sort()).toEqual(
      ["gpsAccuracyThresholdMeters", "latitude", "longitude", "radiusMeters", "retentionDays", "timezone"],
    );
  });
});

describe("CheckInLocationSettingsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(describePoint).mockResolvedValue(null);
    vi.mocked(searchPlaces).mockResolvedValue([]);
  });

  it("starts a new configuration when none exists and blocks out-of-range values before calling the server", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockRejectedValue(axiosError(404, { code: "NOT_FOUND" }));
    render(<CheckInLocationSettingsPage />);
    expect(await screen.findByText(/Check-in is not set up for this institution yet/)).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/^Latitude/), { target: { value: "12.97" } });
    fireEvent.change(screen.getByLabelText(/^Longitude/), { target: { value: "77.59" } });
    fireEvent.change(screen.getByLabelText(/Check-in radius/), { target: { value: "6000" } });
    fireEvent.change(screen.getByLabelText(/Worst allowed location accuracy/), { target: { value: "1500" } });
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    expect(await screen.findByText(/Enter a whole number of metres from 1 to 5000/)).toBeInTheDocument();
    expect(screen.getByText(/Enter a whole number of metres from 1 to 1000/)).toBeInTheDocument();
    expect(staffCheckInApi.saveLocationConfig).not.toHaveBeenCalled();
  });

  it("creates a configuration with no expected version", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockRejectedValue(axiosError(404, { code: "NOT_FOUND" }));
    vi.mocked(staffCheckInApi.saveLocationConfig).mockResolvedValue({ ...SAVED, rowVersion: 1, approverForPrincipalRole: null });
    render(<CheckInLocationSettingsPage />);
    fireEvent.change(await screen.findByLabelText(/^Latitude/), { target: { value: "12.9716" } });
    fireEvent.change(screen.getByLabelText(/^Longitude/), { target: { value: "77.5946" } });
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    await waitFor(() => expect(staffCheckInApi.saveLocationConfig).toHaveBeenCalledWith("tenant-1", "inst-1", {
      latitude: 12.9716, longitude: 77.5946, radiusMeters: 200, gpsAccuracyThresholdMeters: 50,
      timezone: "Asia/Kolkata", retentionDays: 180, approverForPrincipalRole: null, expectedRowVersion: null, addressText: null,
    }));
    expect(await screen.findByText(/Check-in location saved/)).toBeInTheDocument();
  });

  it("sends the loaded row version and asks to reload on VERSION_CONFLICT", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockResolvedValue(SAVED);
    vi.mocked(staffCheckInApi.saveLocationConfig).mockRejectedValue(
      axiosError(409, { code: "VERSION_CONFLICT", message: "The location configuration has changed since it was loaded." }),
    );
    render(<CheckInLocationSettingsPage />);
    fireEvent.change(await screen.findByLabelText(/Check-in radius/), { target: { value: "300" } });
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    expect(await screen.findByText("These settings changed while you were editing.")).toBeInTheDocument();
    expect(vi.mocked(staffCheckInApi.saveLocationConfig).mock.calls[0][2].expectedRowVersion).toBe(3);
    expect(screen.getByRole("button", { name: "Save settings" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Reload settings" }));
    await waitFor(() => expect(staffCheckInApi.getLocationConfig).toHaveBeenCalledTimes(2));
  });

  it("shows the server's validation message", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockResolvedValue(SAVED);
    vi.mocked(staffCheckInApi.saveLocationConfig).mockRejectedValue(
      axiosError(422, { code: "INVALID_APPROVER_ROLE", message: "The Principal's check-in approver must be an existing role above the Principal." }),
    );
    render(<CheckInLocationSettingsPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Save settings" }));
    expect(await screen.findByText(/must be an existing role above the Principal/)).toBeInTheDocument();
  });

  it("warns clearly when no reviewer is set for the Principal, with the number of check-ins waiting", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockResolvedValue({ ...SAVED, approverForPrincipalRole: null, blockedReviewCount: 2 });
    render(<CheckInLocationSettingsPage />);
    expect(await screen.findByText("No one is set to review the Principal's check-ins.")).toBeInTheDocument();
    expect(screen.getByText(/2 check-ins are waiting for a reviewer now/)).toBeInTheDocument();
  });

  it("does not warn once a reviewer is set, and says waiting check-ins go to them on save", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockResolvedValue({ ...SAVED, blockedReviewCount: 1 });
    render(<CheckInLocationSettingsPage />);
    expect(await screen.findByText(/1 check-in is waiting for a reviewer/)).toBeInTheDocument();
    expect(screen.queryByText("No one is set to review the Principal's check-ins.")).not.toBeInTheDocument();
  });

  it("explains that retention deletes photos and keeps attendance records", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockResolvedValue(SAVED);
    render(<CheckInLocationSettingsPage />);
    expect(await screen.findByText(/Photos are deleted automatically this many days after check-in/)).toBeInTheDocument();
  });

  it("shows a permission-denied state on 403", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockRejectedValue(axiosError(403, { code: "FORBIDDEN" }));
    render(<CheckInLocationSettingsPage />);
    expect(await screen.findByText("You can't do this")).toBeInTheDocument();
  });

  it("finds a place by name, puts the pin there, shows its address and saves that address", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockRejectedValue(axiosError(404, { code: "NOT_FOUND" }));
    vi.mocked(searchPlaces).mockResolvedValue([{ label: "Sunrise School, Indiranagar, Bengaluru, Karnataka, India", latitude: 12.9784, longitude: 77.6408 }]);
    vi.mocked(staffCheckInApi.saveLocationConfig).mockResolvedValue({ ...SAVED, rowVersion: 1, latitude: 12.9784, longitude: 77.6408 });
    render(<CheckInLocationSettingsPage />);
    fireEvent.change(await screen.findByLabelText(/Search school name or address/), { target: { value: "Sunrise School Indiranagar" } });
    fireEvent.click(screen.getByRole("button", { name: "Search" }));
    fireEvent.click(await screen.findByRole("button", { name: /Sunrise School, Indiranagar/ }));
    expect(screen.getByLabelText(/Place name or address/)).toHaveValue("Sunrise School, Indiranagar, Bengaluru, Karnataka, India");
    expect(screen.getByLabelText(/^Latitude/)).toHaveValue("12.978400");
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    await waitFor(() => expect(staffCheckInApi.saveLocationConfig).toHaveBeenCalled());
    const request = vi.mocked(staffCheckInApi.saveLocationConfig).mock.calls[0][2];
    expect(request.addressText).toBe("Sunrise School, Indiranagar, Bengaluru, Karnataka, India");
    expect(request.latitude).toBe(12.9784);
  });

  it("looks up the address of a spot picked on the map", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockRejectedValue(axiosError(404, { code: "NOT_FOUND" }));
    vi.mocked(describePoint).mockResolvedValue("MG Road, Bengaluru, Karnataka, India");
    render(<CheckInLocationSettingsPage />);
    fireEvent.click(await screen.findByRole("button", { name: /Click the map/ }));
    await waitFor(() => expect(screen.getByLabelText(/Place name or address/)).toHaveValue("MG Road, Bengaluru, Karnataka, India"));
    expect(describePoint).toHaveBeenCalledWith(12.9716, 77.5946, expect.anything());
    expect(screen.getByLabelText(/^Latitude/)).toHaveValue("12.971600");
  });

  it("says so when the place search finds nothing or fails, and the map still works", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockRejectedValue(axiosError(404, { code: "NOT_FOUND" }));
    render(<CheckInLocationSettingsPage />);
    fireEvent.change(await screen.findByLabelText(/Search school name or address/), { target: { value: "zzzz nowhere" } });
    fireEvent.click(screen.getByRole("button", { name: "Search" }));
    expect(await screen.findByText(/No place matched/)).toBeInTheDocument();
    vi.mocked(searchPlaces).mockRejectedValue(new Error("offline"));
    fireEvent.click(screen.getByRole("button", { name: "Search" }));
    expect(await screen.findByText(/place search is not available right now/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Click the map/ })).toBeInTheDocument();
  });

  it("looks up a name for a saved location that only has numbers", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockResolvedValue({ ...SAVED, addressText: null });
    vi.mocked(describePoint).mockResolvedValue("Brigade Road, Bengaluru, India");
    render(<CheckInLocationSettingsPage />);
    await waitFor(() => expect(screen.getByLabelText(/Place name or address/)).toHaveValue("Brigade Road, Bengaluru, India"));
  });

  it("shows the saved address without asking the map service again", async () => {
    vi.mocked(staffCheckInApi.getLocationConfig).mockResolvedValue({ ...SAVED, addressText: "Saved School, Pune" });
    render(<CheckInLocationSettingsPage />);
    expect(await screen.findByLabelText(/Place name or address/)).toHaveValue("Saved School, Pune");
    expect(describePoint).not.toHaveBeenCalled();
  });
});
