import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { institutionService } from "../../api/institutionService";
import { StaffIdFormatModal } from "./StaffIdFormatModal";

vi.mock("../../api/institutionService", () => ({
  institutionService: { getStaffIdFormat: vi.fn(), setStaffIdFormat: vi.fn() },
}));

const renderModal = (onSaved = vi.fn()) =>
  render(
    <StaffIdFormatModal tenantId="t1" institutionId="i1" institutionCode="ABC" institutionName="ABC School"
      isOpen onClose={() => {}} onSaved={onSaved} />,
  );

describe("StaffIdFormatModal", () => {
  beforeEach(() => vi.clearAllMocks());

  it("loads the current style and tells the admin when it is locked", async () => {
    vi.mocked(institutionService.getStaffIdFormat).mockResolvedValue({
      studentIdFormat: "{INST}-{YYYY}-{SEQ:4}", staffIdFormat: "{INST}-ST-{YY}-{SEQ:4}",
      studentFormatLocked: false, staffFormatLocked: true,
    });
    renderModal();
    expect(await screen.findByText(/Locked: the first Staff ID has already been made/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save style" })).toBeDisabled();
  });

  it("shows the server's reason under the field when the style is refused", async () => {
    vi.mocked(institutionService.getStaffIdFormat).mockResolvedValue({
      studentIdFormat: "x", staffIdFormat: null, studentFormatLocked: false, staffFormatLocked: false,
    });
    vi.mocked(institutionService.setStaffIdFormat).mockRejectedValue({
      isAxiosError: true,
      response: { status: 422, data: { code: "VALIDATION_FAILED", message: "Staff ID style must contain the short code or fixed text." } },
    });
    renderModal();
    await screen.findByText(/If you choose nothing/);
    fireEvent.click(screen.getByRole("button", { name: "Save style" }));
    await waitFor(() => expect(institutionService.setStaffIdFormat).toHaveBeenCalled());
    expect(await screen.findByText(/must contain the short code or fixed text/)).toBeInTheDocument();
  });
});
