import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import PublicCertificateVerificationPage from "./PublicCertificateVerificationPage";
import { documentsApi } from "../api/documentsApi";

vi.mock("../api/documentsApi", () => ({
  documentsApi: { verifyCertificate: vi.fn() },
}));

const LONG_CODE = "a".repeat(40);

function renderPage() {
  render(
    <MemoryRouter>
      <PublicCertificateVerificationPage />
    </MemoryRouter>,
  );
}

describe("PublicCertificateVerificationPage (CI-026)", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("sends the printed certificate number to the server (CI-026, decided 22 Dec)", async () => {
    vi.mocked(documentsApi.verifyCertificate).mockResolvedValue({
      status: "VALID",
      studentName: "Aarav",
      programName: "Grade 1",
      certificateType: "Bonafide certificate",
      issuedAt: "2026-12-15T10:00:00Z",
      institutionName: "Claude Institution",
    } as never);
    renderPage();
    fireEvent.change(screen.getByLabelText(/Certificate number or verification code/), {
      target: { value: " CERT-2026-12-15-3E41223B " },
    });
    fireEvent.click(screen.getByRole("button", { name: /Verify certificate/ }));
    await waitFor(() => expect(documentsApi.verifyCertificate).toHaveBeenCalledWith("CERT-2026-12-15-3E41223B"));
    expect(await screen.findByText("Valid")).toBeInTheDocument();
  });

  it("verifies when a full-length code is entered", async () => {
    vi.mocked(documentsApi.verifyCertificate).mockResolvedValue({
      status: "VALID",
      studentName: "Asha Rao",
      programName: "Grade 10",
      certificateType: "Transfer certificate",
      issuedAt: "2026-12-01T10:00:00Z",
      institutionName: "Claude School",
    } as never);
    renderPage();
    fireEvent.change(screen.getByLabelText(/Certificate number or verification code/), { target: { value: LONG_CODE } });
    fireEvent.click(screen.getByRole("button", { name: /Verify certificate/ }));
    await waitFor(() => expect(documentsApi.verifyCertificate).toHaveBeenCalledWith(LONG_CODE));
    expect(await screen.findByText("Asha Rao")).toBeInTheDocument();
  });
});
