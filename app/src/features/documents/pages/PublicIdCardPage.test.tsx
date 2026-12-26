import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { documentsApi } from "../api/documentsApi";
import PublicIdCardPage from "./PublicIdCardPage";

vi.mock("../api/documentsApi", () => ({ documentsApi: { verifyIdCard: vi.fn() } }));
const card = { valid: true, verificationStatus: "VALID", cardholderName: "Asha Rao", institutionName: "Vidya Mandir", cardNumber: "EDU-1", issueDate: "2026-12-01", expiryDate: null };
const open = (address = "/verify/id-card?code=abc") => render(<MemoryRouter initialEntries={[address]}><PublicIdCardPage /></MemoryRouter>);

describe("PublicIdCardPage", () => {
  beforeEach(() => { vi.mocked(documentsApi.verifyIdCard).mockReset(); });

  it("says that a good card is valid and whose it is", async () => {
    vi.mocked(documentsApi.verifyIdCard).mockResolvedValue(card);
    open();
    expect(await screen.findByRole("heading", { name: "This card is valid" })).toBeInTheDocument();
    expect(screen.getByText("Asha Rao")).toBeInTheDocument();
    expect(documentsApi.verifyIdCard).toHaveBeenCalledWith("abc");
  });

  it.each([["REVOKED", /cancelled this card/], ["EXPIRED", /past its last date/], ["SOMETHING", /stopped this card/]])("says why a %s card is not valid", async (verificationStatus, reason) => {
    vi.mocked(documentsApi.verifyIdCard).mockResolvedValue({ ...card, valid: false, verificationStatus });
    open();
    expect(await screen.findByRole("heading", { name: "This card is not valid" })).toBeInTheDocument();
    expect(screen.getByText(reason)).toBeInTheDocument();
  });

  it("calls a card unknown only when the server says so", async () => {
    vi.mocked(documentsApi.verifyIdCard).mockRejectedValue({ response: { status: 404 } });
    open();
    expect(await screen.findByText("Card not found")).toBeInTheDocument();
  });

  it("does not blame the card for a bad connection, and tries again", async () => {
    vi.mocked(documentsApi.verifyIdCard).mockRejectedValueOnce(new Error("offline")).mockResolvedValueOnce(card);
    open();
    expect(await screen.findByText(/does not mean the card is false/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText("This card is valid")).toBeInTheDocument();
  });

  it("asks to scan when there is no code", () => {
    open("/verify/id-card");
    expect(screen.getByText(/Scan the QR code/)).toBeInTheDocument();
    expect(documentsApi.verifyIdCard).not.toHaveBeenCalled();
  });
});
