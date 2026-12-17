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

  it("guides the user when they type the short certificate number instead of the code", async () => {
    renderPage();
    fireEvent.change(screen.getByLabelText(/Verification code/), { target: { value: "EDU/2026/0012" } });
    fireEvent.click(screen.getByRole("button", { name: /Verify certificate/ }));
    expect(await screen.findByText(/looks like the certificate number/i)).toBeInTheDocument();
    expect(documentsApi.verifyCertificate).not.toHaveBeenCalled();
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
    fireEvent.change(screen.getByLabelText(/Verification code/), { target: { value: LONG_CODE } });
    fireEvent.click(screen.getByRole("button", { name: /Verify certificate/ }));
    await waitFor(() => expect(documentsApi.verifyCertificate).toHaveBeenCalledWith(LONG_CODE));
    expect(await screen.findByText("Asha Rao")).toBeInTheDocument();
  });
});
