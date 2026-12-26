import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { userManagementService } from "../../../user-management/api/userManagementService";
import { GovernanceUsersPanel } from "./GovernanceUsersPanel";

vi.mock("../../../user-management/api/userManagementService", () => ({
  userManagementService: { listTopUsers: vi.fn(), resetPassword: vi.fn(), updateUser: vi.fn(), deactivateUser: vi.fn() },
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
    expect(screen.getByRole("button", { name: "Add governance member" })).toBeInTheDocument();
  });

  it("shows a clear message when the role may not see the list", async () => {
    vi.mocked(userManagementService.listTopUsers).mockRejectedValue({ isAxiosError: true, response: { status: 403, data: {} } });
    renderPanel();
    expect(await screen.findByText("Governance users are not available to your role")).toBeInTheDocument();
  });

  describe("row actions (QA S8)", () => {
    const rows = [
      { userAccountId: "u1", displayName: "Meera Rao", email: "meera@school.edu", mobile: "+919876543210", roleCode: "MANAGEMENT", roleName: "Management", status: "ACTIVE" },
      { userAccountId: "u2", displayName: "Dev Shah", email: "dev@school.edu", mobile: null, roleCode: "GOVERNING_BODY_APPROVER", roleName: null, status: "ACTIVE" },
    ];
    const renderWithActions = (props: { canResetPassword?: boolean; canEditDetails?: boolean } = { canResetPassword: true, canEditDetails: true }) =>
      render(<GovernanceUsersPanel tenantId="t-1" canAdd onAdd={() => {}} reloadKey={0} {...props} />);
    const openRowMenu = async (name: string) => {
      const row = (await screen.findByText(name)).closest("tr") as HTMLElement;
      fireEvent.click(within(row).getByRole("button", { name: /Actions/ }));
    };

    beforeEach(() => {
      vi.mocked(userManagementService.listTopUsers).mockResolvedValue({ data: rows } as never);
    });

    it("resets a Governing body approver's password at tenant scope and shows the temporary password once", async () => {
      vi.mocked(userManagementService.resetPassword).mockResolvedValue({
        data: { actionCode: "USER_PASSWORD_RESET_UNLOCK", reasonCode: "ALLOWED", message: "ok", temporaryPassword: "Temp#Pass-9182" },
      } as never);
      renderWithActions();
      await openRowMenu("Dev Shah");
      fireEvent.click(screen.getByRole("menuitem", { name: "Reset password" }));
      fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Reset password" }));

      await waitFor(() => expect(userManagementService.resetPassword).toHaveBeenCalledWith("t-1", "u2", null));
      expect(await screen.findByDisplayValue("Temp#Pass-9182")).toBeInTheDocument();
    });

    it("TPA-24: the owner deactivates a member after confirming; others see no such option", async () => {
      vi.mocked(userManagementService.deactivateUser).mockResolvedValue({ data: {} } as never);
      const { unmount } = render(<GovernanceUsersPanel tenantId="t-1" canAdd onAdd={() => {}} reloadKey={0} canEditDetails canDeactivate />);
      await openRowMenu("Dev Shah");
      fireEvent.click(screen.getByRole("menuitem", { name: "Deactivate" }));
      const dialog = screen.getByRole("dialog");
      expect(within(dialog).getByText(/cannot be undone/)).toBeInTheDocument();
      expect(userManagementService.deactivateUser).not.toHaveBeenCalled();
      fireEvent.click(within(dialog).getByRole("button", { name: "Deactivate" }));
      await waitFor(() => expect(userManagementService.deactivateUser).toHaveBeenCalledWith("t-1", "u2", null));
      await waitFor(() => expect(userManagementService.listTopUsers).toHaveBeenCalledTimes(2));
      unmount();
      renderWithActions();
      await openRowMenu("Dev Shah");
      expect(screen.queryByRole("menuitem", { name: "Deactivate" })).not.toBeInTheDocument();
    });

    it("shows the permission error when the reset is refused (403)", async () => {
      vi.mocked(userManagementService.resetPassword).mockRejectedValue({
        isAxiosError: true,
        response: { status: 403, data: { status: 403, error: "Insufficient governance authority to modify this account." } },
      });
      renderWithActions();
      await openRowMenu("Meera Rao");
      fireEvent.click(screen.getByRole("menuitem", { name: "Reset password" }));
      fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Reset password" }));

      expect(await screen.findByText(/You do not have permission to perform this action/)).toBeInTheDocument();
      expect(screen.queryByDisplayValue("Temp#Pass-9182")).not.toBeInTheDocument();
    });

    it("edits name and mobile at tenant scope; the email is read-only and never sent", async () => {
      vi.mocked(userManagementService.updateUser).mockResolvedValue({ data: {} } as never);
      renderWithActions();
      await openRowMenu("Meera Rao");
      fireEvent.click(screen.getByRole("menuitem", { name: "Edit details" }));

      const dialog = screen.getByRole("dialog");
      expect(within(dialog).getByLabelText(/Email/)).toHaveAttribute("readonly");
      expect(within(dialog).getByLabelText(/Email/)).toHaveValue("meera@school.edu");
      fireEvent.change(within(dialog).getByLabelText(/Full name/), { target: { value: "Meera R. Rao" } });
      fireEvent.submit(dialog.querySelector("form") as HTMLFormElement);

      await waitFor(() =>
        expect(userManagementService.updateUser).toHaveBeenCalledWith("t-1", "u1", { scopeType: "TENANT" }, {
          displayName: "Meera R. Rao",
          mobile: "+919876543210",
        }),
      );
      const fields = vi.mocked(userManagementService.updateUser).mock.calls[0][3];
      expect(fields).not.toHaveProperty("email");
      await waitFor(() => expect(userManagementService.listTopUsers).toHaveBeenCalledTimes(2));
    });

    it("hides each action the role does not hold", async () => {
      const { unmount } = renderWithActions({ canResetPassword: false, canEditDetails: false });
      await screen.findByText("Meera Rao");
      expect(screen.queryByRole("button", { name: /Actions/ })).not.toBeInTheDocument();
      unmount();

      renderWithActions({ canResetPassword: false, canEditDetails: true });
      await openRowMenu("Meera Rao");
      expect(screen.getByRole("menuitem", { name: "Edit details" })).toBeInTheDocument();
      expect(screen.queryByRole("menuitem", { name: "Reset password" })).not.toBeInTheDocument();
    });
  });
});
