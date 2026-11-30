import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { StudentDashboard } from "./StudentDashboard";

describe("StudentDashboard", () => {
  it("does not display unscoped notices, staff leave balances, fee amounts or unpublished results", () => {
    render(<StudentDashboard name="Asha" tenantId="tenant-1" />);

    expect(screen.getByText("Class notices are not connected yet")).toBeInTheDocument();
    expect(screen.getByText("Your results will appear here")).toBeInTheDocument();
    expect(screen.queryByText("Leave balance")).not.toBeInTheDocument();
    expect(screen.queryByText("Fee status")).not.toBeInTheDocument();
    expect(screen.queryByText("Campus Holiday")).not.toBeInTheDocument();
  });

  it("leaves the future learning engagement slot empty for C19", () => {
    render(<StudentDashboard name="Asha" tenantId="tenant-1" />);
    expect(document.querySelector('[data-feature-slot="C19"]')).toBeInTheDocument();
    expect(screen.queryByText(/streak/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/badge/i)).not.toBeInTheDocument();
  });
  it("uses Program and Semester wording for a college student", () => {
    render(<StudentDashboard name="Asha" roleCode="STUDENT_COLLEGE" />);
    expect(screen.getByText(/PUBLISHED TO YOUR PROGRAM AND SEMESTER/i)).toBeInTheDocument();
    expect(screen.getByText(/your Program and Semester/i)).toBeInTheDocument();
    expect(screen.queryByText(/Class and Section/i)).not.toBeInTheDocument();
  });

});
