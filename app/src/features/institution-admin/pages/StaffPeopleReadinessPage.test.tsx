import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { StaffPeopleReadinessPage } from "./StaffPeopleReadinessPage";
import { staffReadinessService } from "../api/staffReadinessService";

vi.mock("../api/staffReadinessService", () => ({ staffReadinessService: { get: vi.fn() } }));

describe("StaffPeopleReadinessPage", () => {
  beforeEach(() => vi.clearAllMocks());
  it("shows readiness counts and an actionable gap route", async () => {
    vi.mocked(staffReadinessService.get).mockResolvedValue({
      data: {
        staffCount: 12,
        onboardingPending: 3,
        gapCount: 1,
        gaps: [
          {
            code: "NO_PRINCIPAL",
            message: "This institution has no active Principal.",
            route: "/admin/staff",
          },
        ],
      },
    } as never);
    render(
      <MemoryRouter>
        <StaffPeopleReadinessPage
          tenantId="tenant"
          institutionId="institution"
          institutionType="SCHOOL"
        />
      </MemoryRouter>,
    );
    expect(
      await screen.findByText("This institution has no active Principal."),
    ).toBeInTheDocument();
    expect(screen.getByText("12")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Fix this gap" })).toHaveAttribute(
      "href",
      "/admin/staff",
    );
  });
  it("shows a success state when no gaps remain", async () => {
    vi.mocked(staffReadinessService.get).mockResolvedValue({
      data: { staffCount: 8, onboardingPending: 0, gapCount: 0, gaps: [] },
    } as never);
    render(
      <MemoryRouter>
        <StaffPeopleReadinessPage
          tenantId="tenant"
          institutionId="institution"
          institutionType="COLLEGE"
        />
      </MemoryRouter>,
    );
    expect(await screen.findByText(/No People readiness gaps were found/)).toBeInTheDocument();
  });
});
