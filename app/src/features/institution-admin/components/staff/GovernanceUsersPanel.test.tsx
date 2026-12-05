import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { userManagementService } from "../../../user-management/api/userManagementService";
import { GovernanceUsersPanel } from "./GovernanceUsersPanel";

vi.mock("../../../user-management/api/userManagementService", () => ({
  userManagementService: { listTopUsers: vi.fn() },
}));

const renderPanel = () => render(<GovernanceUsersPanel tenantId="t-1" canAdd onAdd={() => {}} reloadKey={0} />);

describe("GovernanceUsersPanel", () => {
  beforeEach(() => vi.clearAllMocks());

  it("lists governance users with their role and status", async () => {
    vi.mocked(userManagementService.listTopUsers).mockResolvedValue({
      data: [
        { userAccountId: "u1", displayName: "Meera Rao", email: "meera@school.edu", mobile: null, roleCode: "MANAGEMENT", roleName: "Management", status: "ACTIVE" },
        { userAccountId: "u2", displayName: "Dev Shah", email: null, mobile: null, roleCode: "GOVERNING_BODY_APPROVER", roleName: null, status: "PENDING_ACTIVATION" },
      ],
    } as never);
    renderPanel();
    expect(await screen.findByText("Meera Rao")).toBeInTheDocument();
    expect(screen.getByText("Management")).toBeInTheDocument();
    expect(screen.getByText("Governing body approver")).toBeInTheDocument();
    expect(screen.getByText("Not signed in yet")).toBeInTheDocument();
  });

  it("explains when there are none and offers to add one", async () => {
    vi.mocked(userManagementService.listTopUsers).mockResolvedValue({ data: [] } as never);
    renderPanel();
    expect(await screen.findByText("No governance users yet")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Add governance user" })).toBeInTheDocument();
  });

  it("shows a clear message when the role may not see the list", async () => {
    vi.mocked(userManagementService.listTopUsers).mockRejectedValue({ isAxiosError: true, response: { status: 403, data: {} } });
    renderPanel();
    expect(await screen.findByText("Governance users are not available to your role")).toBeInTheDocument();
  });
});
