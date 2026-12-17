import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../../services/axios";
import { StaffPersonalDetailsPanel, type StaffPersonalDetails } from "./StaffPersonalDetailsPanel";

vi.mock("../../../../services/axios", () => ({ default: { get: vi.fn(), put: vi.fn() } }));

const details: StaffPersonalDetails = {
  dateOfBirth: "1988-04-21", gender: "FEMALE", bloodGroup: "O+", fatherOrSpouseName: "Ravi Rao",
  maritalStatus: "MARRIED", nationality: "Indian", personalEmail: null, personalMobile: null,
  addressLine1: "12 MG Road", addressLine2: null, city: "Bengaluru", stateRegion: "Karnataka", postalCode: "560001",
  countryCode: "IN", nationalIdLast4: "1234", emergencyContactName: "Ravi Rao",
  emergencyContactRelationship: "Spouse", emergencyContactMobile: "+919876511111", allergies: null,
  medicalNote: null, version: 3,
};

describe("StaffPersonalDetailsPanel", () => {
  beforeEach(() => {
    // Without this the previous test's save is still counted on api.put.
    vi.clearAllMocks();
    vi.mocked(api.get).mockResolvedValue({ data: details });
    vi.mocked(api.put).mockResolvedValue({ data: { ...details, city: "Mysuru", version: 4 } });
  });

  it("shows the details, with the ID masked", async () => {
    render(<StaffPersonalDetailsPanel tenantId="t1" staffId="s1" />);
    expect(await screen.findByText("Female")).toBeInTheDocument();
    expect(screen.getByText("•••• 1234")).toBeInTheDocument();
    expect(screen.getByText("12 MG Road, Bengaluru, Karnataka, 560001, IN")).toBeInTheDocument();
  });

  it("asks before saving, then saves everything with the version check", async () => {
    render(<StaffPersonalDetailsPanel tenantId="t1" staffId="s1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Edit personal details" }));
    fireEvent.change(await screen.findByLabelText("City"), { target: { value: "Mysuru" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    const dialog = await screen.findByRole("dialog", { name: "Save these changes?" });
    expect(within(dialog).getByText("You changed: City.")).toBeInTheDocument();
    expect(api.put).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole("button", { name: "Save changes" }));
    await waitFor(() =>
      expect(api.put).toHaveBeenCalledWith(
        "/tenants/t1/staff/s1/personal-details",
        expect.objectContaining({ city: "Mysuru", emergencyContactMobile: "+919876511111" }),
        { headers: { "If-Match": '"3"' } },
      ),
    );
  });

  it("refuses a full ID number", async () => {
    render(<StaffPersonalDetailsPanel tenantId="t1" staffId="s1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Edit personal details" }));
    fireEvent.change(await screen.findByLabelText(/ID \(last 4 only\)/), { target: { value: "12-4" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("Enter only the last 4 letters or digits of the ID.")).toBeInTheDocument();
    expect(api.put).not.toHaveBeenCalled();
  });
});
