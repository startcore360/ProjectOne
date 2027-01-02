import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { FeeHandoverPanel } from "./FeeHandoverPanel";
import api from "../../../services/axios";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));

const group = (over: Record<string, unknown> = {}) => ({
  group: "fees", label: "Fees and collection", ownerMustStepIn: false, stepInUntil: null, roles: [], ...over,
});
const accountant = (mode: "SHARED" | "HANDED_OVER") => ({ roleDefinitionId: "r1", roleName: "School Accountant", people: 1, mode });

describe("FeeHandoverPanel", () => {
  beforeEach(() => vi.clearAllMocks());

  it("tells a new admin that they handle fees themselves", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [group()] });
    render(<FeeHandoverPanel tenantId="t1" />);
    expect(await screen.findByText(/Right now/i)).toBeInTheDocument();
    expect(screen.getByText(/step in or take them back/i)).toBeInTheDocument();
  });

  it("hands fees to the accountant", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [group({ roles: [accountant("SHARED")] })] });
    vi.mocked(api.post).mockResolvedValue({ data: group({ ownerMustStepIn: true, roles: [accountant("HANDED_OVER")] }) });
    render(<FeeHandoverPanel tenantId="t1" />);
    fireEvent.click(await screen.findByRole("button", { name: /Hand fees to School Accountant/i }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/tenants/t1/handovers/fees", { roleDefinitionId: "r1", mode: "HANDED_OVER" }));
    expect(await screen.findByText(/Fees are with your accountant/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Take back" })).toBeInTheDocument();
  });

  it("asks for a reason before stepping in", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [group({ ownerMustStepIn: true, roles: [accountant("HANDED_OVER")] })] });
    vi.mocked(api.post).mockResolvedValue({ data: { expiresAt: "2026-11-29T10:30:00Z" } });
    render(<FeeHandoverPanel tenantId="t1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Step in" }));
    const submit = screen.getAllByRole("button", { name: "Step in" }).at(-1)!;
    expect(submit).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/Why are you stepping in/i), { target: { value: "Accountant is on leave" } });
    fireEvent.click(submit);
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/tenants/t1/handovers/step-ins", { group: "fees", reason: "Accountant is on leave" }));
  });

  it("shows nothing to someone who is not the admin", async () => {
    vi.mocked(api.get).mockRejectedValue({ response: { status: 403 } });
    const { container } = render(<FeeHandoverPanel tenantId="t1" />);
    await waitFor(() => expect(api.get).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });
});
