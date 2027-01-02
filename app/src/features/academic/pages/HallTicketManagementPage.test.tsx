import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import HallTicketManagementPage from "./HallTicketManagementPage";
import api from "../../../services/axios";

const confirm = vi.hoisted(() => vi.fn(() => Promise.resolve(true)));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (fn: (s: unknown) => unknown) => fn({ auth: { user: { tenantId: "t-1" } } }),
}));
vi.mock("../../../hooks", async (orig) => ({
  ...(await orig<typeof import("../../../hooks")>()),
  useInstitutions: () => ({
    institutions: [{ institutionId: "inst-1", institutionName: "North" }],
  }),
  useConfirm: () => ({ confirm, dialog: null }),
}));

describe("Generating hall tickets again", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url.endsWith("/cycles")) {
        return {
          data: [
            {
              exam_cycle_id: "cy-1",
              cycle_name: "Mid",
              cycle_type: "INTERNAL",
              start_date: "2027-01-01",
            },
          ],
        };
      }
      if (url.endsWith("/hall-ticket-checks")) {
        return { data: { attendance_check_enabled: true, fee_check_enabled: true } };
      }
      return { data: [] };
    });
    vi.mocked(api.post).mockResolvedValue({
      data: { issued: 0, withheld: 1, released: 2, stillWithheld: 3 },
    });
  });

  it("says withheld tickets are checked again and reports how many were released", async () => {
    render(<HallTicketManagementPage />);
    fireEvent.change(screen.getByLabelText(/School or college/), { target: { value: "inst-1" } });
    await screen.findByRole("option", { name: /Mid/ });
    fireEvent.change(screen.getByLabelText(/Exam cycle/), { target: { value: "cy-1" } });
    fireEvent.click(screen.getByRole("button", { name: "Generate hall tickets" }));
    await waitFor(() =>
      expect(
        screen.getByText(
          "Generation complete. New tickets: 0 issued, 1 withheld. Earlier withheld tickets: 2 released, 3 still withheld.",
        ),
      ).toBeTruthy(),
    );
    expect(confirm).toHaveBeenCalledWith(
      expect.objectContaining({
        message: expect.stringContaining("Withheld tickets are checked again"),
      }),
    );
  });
});
