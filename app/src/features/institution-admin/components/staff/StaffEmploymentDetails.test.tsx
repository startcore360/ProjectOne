import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { StaffEmploymentDetails } from "./StaffEmploymentDetails";
import type { StaffProfile } from "../../api/staffService";

const staff: StaffProfile = {
  id: "staff-1",
  userAccountId: "user-1",
  staffCode: "STF-001",
  fullName: "Asha Rao",
  employmentStatus: "ACTIVE",
  employmentType: "PART_TIME",
  qualification: "MSc Mathematics",
  experienceYears: 8.5,
  version: 1,
};

describe("StaffEmploymentDetails", () => {
  it("clearly asks the Admin to set a missing staff category", () => {
    render(<StaffEmploymentDetails staff={staff} />);
    expect(screen.getByText("Set the staff category first")).toBeInTheDocument();
  });

  it("shows the explicit staff leave category saved on the profile", () => {
    render(<StaffEmploymentDetails staff={{ ...staff, staffCategory: "NON_TEACHING" }} />);
    expect(screen.getByText("Non Teaching")).toBeInTheDocument();
  });

  it("shows the persisted employment fields on staff details", () => {
    render(<StaffEmploymentDetails staff={staff} />);
    expect(screen.getByText("Part Time")).toBeInTheDocument();
    expect(screen.getByText("MSc Mathematics")).toBeInTheDocument();
    expect(screen.getByText("8.5")).toBeInTheDocument();
  });
});
