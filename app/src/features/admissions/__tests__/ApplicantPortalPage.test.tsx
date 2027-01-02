import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { clearInstitutionsCache } from "../../../hooks/useInstitutions";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } } }),
}));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn() },
}));

import ApplicantPortalPage from "../pages/ApplicantPortalPage";

describe("ApplicantPortalPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.get).mockImplementation(
      async (url) =>
        ({
          data: String(url).endsWith("/applications/mine")
            ? [
                {
                  id: "application-1",
                  application_number: "ADM-2026-001",
                  status: "SUBMITTED",
                  verification_status: "PENDING",
                  fee_status: "CONFIRMED",
                  admission_fee_status: "PENDING",
                },
              ]
            : [],
        }) as never,
    );
  });

  it("restores the applicant's latest application and seat status on return", async () => {
    render(<ApplicantPortalPage />);
    expect((await screen.findAllByText(/ADM-2026-001/)).length).toBeGreaterThan(0);
    expect(screen.getByText(/Verification:/)).toHaveTextContent(
      "Verification: Pending · Application fee: Confirmed",
    );
    expect(api.get).toHaveBeenCalledWith("/tenants/tenant-1/admissions/applications/mine");
  });

  it("shows four cards about the application, and four before one exists", async () => {
    const { container, unmount } = render(<ApplicantPortalPage />);
    expect(await screen.findByText("Being checked")).toBeInTheDocument();
    expect(screen.getByText("Paid")).toBeInTheDocument();
    expect(screen.getByText("No offer waiting")).toBeInTheDocument();
    expect(container.querySelectorAll(".kpi")).toHaveLength(4);
    unmount();

    vi.mocked(api.get).mockResolvedValue({ data: [] } as never);
    const empty = render(<ApplicantPortalPage />);
    expect((await screen.findAllByText("Not started")).length).toBe(2);
    expect(empty.container.querySelectorAll(".kpi")).toHaveLength(4);
  });

  it("does not say 'Not started' when the application could not be read, and can try again", async () => {
    vi.mocked(api.get).mockRejectedValue(new Error("down"));
    render(<ApplicantPortalPage />);
    expect(await screen.findAllByText("Could not load this.")).toHaveLength(4);
    expect(screen.queryByText("Not started")).not.toBeInTheDocument();

    vi.mocked(api.get).mockResolvedValue({ data: [] } as never);
    fireEvent.click(screen.getByRole("button", { name: "Try again: My application" }));
    expect((await screen.findAllByText("Not started")).length).toBe(2);
  });

  it("fires blur-triggered format validation when an invalid mobile number is entered and blurred", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [] } as never);
    render(<ApplicantPortalPage />);

    const phoneInput = screen.getByLabelText("Mobile number (Required)");
    fireEvent.change(phoneInput, { target: { value: "12345" } });
    fireEvent.blur(phoneInput);

    await waitFor(() => {
      expect(phoneInput).toHaveAttribute("aria-invalid", "true");
      expect(screen.getByRole("alert")).toHaveTextContent(
        "A mobile number for India has 10 digits, for example 9876543210.",
      );
    });
  });

  it("fires blur-triggered validation for required name and invalid email", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [] } as never);
    render(<ApplicantPortalPage />);

    const nameInput = screen.getByLabelText("Full name (Required)");
    fireEvent.focus(nameInput);
    fireEvent.blur(nameInput);

    await waitFor(() => {
      expect(nameInput).toHaveAttribute("aria-invalid", "true");
      expect(document.getElementById("applicant-name-error")).toHaveTextContent(
        "Full name is required.",
      );
    });

    const emailInput = screen.getByLabelText("Email (Required)");
    fireEvent.change(emailInput, { target: { value: "not-an-email" } });
    fireEvent.blur(emailInput);

    await waitFor(() => {
      expect(emailInput).toHaveAttribute("aria-invalid", "true");
      expect(document.getElementById("applicant-email-error")).toHaveTextContent(
        "Enter a valid email address.",
      );
    });
  });

  const answers = (seats: unknown[], applied = true) => (clearInstitutionsCache(),
    vi.mocked(api.get).mockImplementation(async (url) => {
      const path = String(url);
      if (path.endsWith("/applications/mine") && applied)
        return { data: [{ id: "application-1", application_number: "ADM-2026-001", status: "SUBMITTED", verification_status: "VERIFIED", fee_status: "CONFIRMED", admission_fee_status: "PENDING" }] } as never;
      if (path.endsWith("/seat-allotments")) return { data: seats } as never;
      if (path.endsWith("/institutions"))
        return { data: { items: [{ institutionId: "college-1", institutionName: "Blue College", institutionType: "COLLEGE", institutionCode: "BC" }] } } as never;
      if (path.endsWith("/admissions/cycles"))
        return { data: [{ id: "cycle-1", cycle_name: "Intake", status: "OPEN", start_date: "2027-01-01", end_date: "2027-02-01", application_fee: 500 }] } as never;
      return { data: [] } as never;
    }));

  it("lists the open admissions by itself, with readable dates and fee", async () => {
    answers([], false);
    render(<ApplicantPortalPage />);
    // One institution only, so it is chosen without asking.
    const option = await screen.findByRole("option", { name: /Intake/ }, { timeout: 10000 });
    expect(option).toHaveTextContent("Fee ₹500");
    expect(option).not.toHaveTextContent("2027-02-01");
  });

  it("declines a seat only after the applicant confirms", async () => {
    answers([{ id: "seat-1", status: "OFFERED", quota_code: "GENERAL" }]);
    vi.mocked(api.post).mockResolvedValue({ data: {} } as never);
    render(<ApplicantPortalPage />);
    fireEvent.click(await screen.findByRole("button", { name: /Decline/ }));
    expect(await screen.findByText("Decline this seat?")).toBeInTheDocument();
    expect(api.post).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Yes, decline the seat" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(1));
  });
});
