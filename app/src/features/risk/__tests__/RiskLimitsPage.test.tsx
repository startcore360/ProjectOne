import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import RiskLimitsPage from "../pages/RiskLimitsPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), put: vi.fn() }));
vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, put: mocks.put } }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (pick: (state: unknown) => unknown) => pick({ auth: { user: { id: "me", tenantId: "t1" } } }),
}));
vi.mock("../../institution-admin/components/InstitutionPicker", async () => {
  const { useEffect } = await import("react");
  return {
    InstitutionPicker: ({ onChange }: { onChange: (id: string) => void }) => {
      useEffect(() => onChange("i1"), [onChange]);
      return null;
    },
  };
});
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useInstitutions: () => ({ institutions: [], loading: false, error: null, reload: vi.fn() }),
}));

const limits = { warningPercent: 75, criticalPercent: 65, absentDays: 3, missedAssignments: 2 };
const httpError = (status: number, data: object = {}) =>
  Object.assign(new Error("x"), { isAxiosError: true, response: { status, data } });
const type = (label: RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const save = () => fireEvent.click(screen.getByRole("button", { name: "Save limits" }));

describe("RiskLimitsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.get.mockResolvedValue({ data: limits });
  });

  it("shows the current limits and saves a change", async () => {
    mocks.put.mockResolvedValue({ data: { ...limits, warningPercent: 80 } });
    render(<RiskLimitsPage />);
    expect(await screen.findByLabelText(/^Warning below/)).toHaveValue(75);
    expect(screen.getByRole("button", { name: "Save limits" })).toBeDisabled();
    type(/^Warning below/, "80");
    save();
    await waitFor(() =>
      expect(mocks.put).toHaveBeenCalledWith(
        "/api/tenants/t1/risk/limits",
        { ...limits, warningPercent: 80 },
        { params: { institutionId: "i1" } },
      ),
    );
    await waitFor(() => expect(screen.getByLabelText(/^Warning below/)).toHaveValue(80));
  });

  it("stops wrong numbers before they are sent", async () => {
    render(<RiskLimitsPage />);
    await screen.findByLabelText(/^Warning below/);
    type(/^Critical below/, "75");
    save();
    expect(await screen.findByText("Critical must be lower than Warning.")).toBeInTheDocument();
    type(/^Critical below/, "60");
    expect(screen.queryByText("Critical must be lower than Warning.")).not.toBeInTheDocument();
    type(/^Absent days/, "3.5");
    save();
    expect(await screen.findByText("Enter a whole number from 1 to 30.")).toBeInTheDocument();
    expect(mocks.put).not.toHaveBeenCalled();
  });

  it("puts the server's answer under the right field", async () => {
    mocks.put.mockRejectedValue(
      httpError(422, { error: "VALIDATION_FAILED", message: "Bad", fieldErrors: { absentDays: "Too many days." } }),
    );
    render(<RiskLimitsPage />);
    await screen.findByLabelText(/^Warning below/);
    type(/^Absent days/, "9");
    save();
    expect(await screen.findByText("Too many days.")).toBeInTheDocument();
  });

  it("offers Try again when the limits cannot be loaded", async () => {
    mocks.get.mockRejectedValueOnce(httpError(500));
    render(<RiskLimitsPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByLabelText(/^Warning below/)).toHaveValue(75);
  });
});
