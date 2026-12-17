import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } } }),
}));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn().mockResolvedValue({ data: [] }), post: vi.fn() },
}));

import MeritListGenerationPage from "../pages/MeritListGenerationPage";

describe("MeritListGenerationPage", () => {
  it("renders merit generation controls and an empty state", () => {
    render(<MeritListGenerationPage />);
    expect(
      screen.getByRole("heading", { name: "Merit lists and seat allocation" }),
    ).toBeInTheDocument();
    expect(screen.getByLabelText(/Admission cycle/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Generate merit list" })).toBeDisabled();
  });

  const cycle = { id: "cycle-1", cycle_name: "Cycle 1", status: "OPEN" };
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.get).mockResolvedValue({ data: [] } as never);
  });
  async function pickCycle() {
    await waitFor(() => expect(document.querySelectorAll("#merit-cycle option").length).toBe(2));
    fireEvent.change(screen.getByLabelText(/Admission cycle/), { target: { value: "cycle-1" } });
  }

  it("loads and displays the ordered merit ranking", async () => {
    vi.mocked(api.get).mockImplementation(async (url) => {
      const path = String(url);
      if (path.endsWith("/admissions/cycles")) return { data: [cycle] } as never;
      if (path.endsWith("/items")) {
        return {
          data: [
            {
              id: "item-1",
              application_id: "app-1",
              application_number: "ADM-001",
              applicant_name: "Asha Rao",
              merit_rank: 1,
              computed_score: 96.5,
              allocated_quota: "GENERAL",
              seat_status: "OFFERED",
            },
          ],
        } as never;
      }
      if (path.endsWith("/merit-lists")) {
        return {
          data: [
            {
              id: "list-1",
              status: "PROVISIONAL",
              round_number: 1,
              generated_at: "2026-11-23T00:00:00Z",
            },
          ],
        } as never;
      }
      return { data: [] } as never;
    });
    render(<MeritListGenerationPage />);
    await pickCycle();
    // The lists and seats load by themselves once a cycle is chosen (UX-12); no button press is needed.
    expect(await screen.findByText(/Round 1/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "View ranking" }));
    expect(await screen.findByText("Asha Rao")).toBeInTheDocument();
    expect(screen.getByText("#1")).toBeInTheDocument();
    expect(screen.getByText("96.5")).toBeInTheDocument();
  });

  it("loads seat offers and converts an accepted, fee-confirmed applicant", async () => {
    vi.mocked(api.get).mockImplementation(
      async (url) =>
        ({
          data: String(url).endsWith("/admissions/cycles")
            ? [cycle]
            : String(url).includes("seat-allotments")
              ? [
                  {
                    id: "seat-1",
                    application_id: "app-1",
                    application_number: "ADM-001",
                    applicant_name: "Asha Rao",
                    quota_code: "GENERAL",
                    status: "ACCEPTED",
                    admission_fee_status: "CONFIRMED",
                    student_profile_id: null,
                  },
                ]
              : [
                  {
                    id: "merit-1",
                    status: "APPROVED",
                    round_number: 1,
                    generated_at: "2026-11-23T00:00:00Z",
                  },
                ],
        }) as never,
    );
    vi.mocked(api.post).mockResolvedValue({ data: { studentCode: "STU-2026-001" } } as never);

    render(<MeritListGenerationPage />);
    await pickCycle();
    // The lists and seats load by themselves once a cycle is chosen (UX-12); no button press is needed.

    expect(await screen.findByText("ADM-001 · Asha Rao")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Convert to student" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Convert to student" }));
    await waitFor(() =>
      expect(screen.getByText("Student record created: STU-2026-001")).toBeInTheDocument(),
    );
    expect(api.post).toHaveBeenCalledWith(
      "/tenants/tenant-1/admissions/applications/app-1/conversion",
    );
  });
});
