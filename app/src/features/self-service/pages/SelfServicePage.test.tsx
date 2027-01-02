import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi, beforeEach } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer from "../../../store/slices/tenantPermissionsSlice";
import { selfServiceApi } from "../api/selfServiceApi";
import { notificationsApi } from "../../notifications/api/notificationsApi";
import SelfServicePage from "./SelfServicePage";

vi.mock("../../notifications/api/notificationsApi", () => ({
  notificationsApi: {
    list: vi.fn(),
    summary: vi.fn(),
    pendingApprovalCount: vi.fn(),
    markRead: vi.fn(),
    markAllRead: vi.fn(),
  },
}));

vi.mock("../api/selfServiceApi", () => ({
  selfServiceApi: {
    getNotifications: vi.fn(),
    getLeaveBalances: vi.fn(),
    getStaffLeaveTypes: vi.fn(),
    submitLeaveRequest: vi.fn(),
    getLeaveRequests: vi.fn(),
    cancelLeaveRequest: vi.fn(),
    getNotices: vi.fn(),
  },
}));

function renderWithStore(ui: React.ReactElement, path = "/self-service") {
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
  });
  store.dispatch(
    setUser({
      id: "user-1",
      displayName: "Prof. Turing",
      roleCode: "PROFESSOR",
      roleName: "Professor",
      tenantId: "tenant-1",
      userType: "STAFF",
      platformRole: null,
      photoUrl: null,
      mustChangePassword: false,
    })
  );
  return render(<Provider store={store}><MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter></Provider>);
}

describe("SelfServicePage (Story #7: SELF_SERVICE_VIEW)", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(selfServiceApi.getNotices).mockResolvedValue([
      {
        noticeId: "not-1",
        noticeLevel: "UNIVERSITY",
        noticeKind: "GENERAL",
        title: "Campus Holiday Announcement",
        body: "Campus is closed tomorrow.",
        authoredActiveRole: "REGISTRAR",
        publishedAt: "2026-11-07T00:00:00Z",
      },
    ]);
    vi.mocked(selfServiceApi.getStaffLeaveTypes).mockResolvedValue([{
      leaveTypeId: "lt-1", institutionId: "inst-1", leaveCode: "CASUAL",
      leaveName: "Casual leave", tracksBalance: true, isLossOfPay: false,
    }]);
    vi.mocked(selfServiceApi.submitLeaveRequest).mockResolvedValue(undefined);
    vi.mocked(selfServiceApi.getLeaveBalances).mockResolvedValue([
      {
        leaveBalanceId: "bal-1",
        leaveTypeId: "lt-1",
        leaveYear: 2026,
        creditedDays: 20,
        usedDays: 5,
        remainingDays: 15,
      },
    ]);
    vi.mocked(selfServiceApi.getLeaveRequests).mockResolvedValue([
      {
        leaveRequestId: "req-1",
        leaveTypeId: "lt-1",
        unit: "DAYS",
        startDate: "2026-11-10",
        endDate: "2026-11-12",
        reason: "Academic symposium",
        daysCounted: 2,
        processCode: "STAFF_CASUAL_LEAVE",
        status: "APPROVED",
        createdAt: "2026-11-05T00:00:00Z",
      },
    ]);
    vi.mocked(selfServiceApi.getNotifications).mockResolvedValue([
      {
        notificationId: "notif-1",
        triggerCode: "LEAVE_APPROVED",
        title: "Leave approved",
        body: "Your symposium leave was approved.",
        priorityClass: "NORMAL",
        createdAt: "2026-11-06T00:00:00Z",
        readAt: null,
      },
    ]);
    vi.mocked(notificationsApi.list).mockResolvedValue([
      {
        notificationId: "notif-1",
        triggerCode: "LEAVE_APPROVED",
        title: "Leave approved",
        body: "Your symposium leave was approved.",
        priorityClass: "NORMAL",
        createdAt: "2026-11-06T00:00:00Z",
        readAt: null,
      },
    ]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 1 });
    vi.mocked(notificationsApi.pendingApprovalCount).mockResolvedValue(0);
  });

  it("loads and displays published campus notices on initial view", async () => {
    renderWithStore(<SelfServicePage />);

    await waitFor(() => {
      expect(screen.getByText("Campus Holiday Announcement")).toBeInTheDocument();
      expect(screen.getByText("Campus is closed tomorrow.")).toBeInTheDocument();
      expect(screen.getByText(/Posted by: Registrar/i)).toBeInTheDocument();
    });
  });

  it("CT-16: badges say who each notice was written for", async () => {
    const base = { noticeKind: "GENERAL", body: "Text.", authoredActiveRole: "REGISTRAR", publishedAt: "2026-11-07T00:00:00Z" };
    vi.mocked(selfServiceApi.getNotices).mockResolvedValue([
      { ...base, noticeId: "a", title: "For a section", noticeLevel: "INSTITUTION", audienceKind: "SECTION", audienceLabel: "Grade 2 B" },
      { ...base, noticeId: "b", title: "For all", noticeLevel: "INSTITUTION", audienceKind: "INSTITUTION" },
      { ...base, noticeId: "c", title: "Rain warning", noticeLevel: "URGENT", audienceKind: "INSTITUTION" },
      { ...base, noticeId: "d", title: "Old urgent", noticeLevel: "URGENT" },
    ]);
    renderWithStore(<SelfServicePage />);
    const card = async (title: string) =>
      (await screen.findByRole("heading", { name: title })).parentElement as HTMLElement;
    expect(within(await card("For a section")).getByText("Grade 2 B")).toBeInTheDocument();
    expect(within(await card("For all")).getByText("Everyone")).toBeInTheDocument();
    const rain = within(await card("Rain warning"));
    expect(rain.getByText("Urgent")).toBeInTheDocument();
    expect(rain.getByText("Everyone")).toBeInTheDocument();
    const old = within(await card("Old urgent"));
    expect(old.getByText("Urgent")).toBeInTheDocument();
    expect(old.queryByText("Campus")).not.toBeInTheDocument();
  });

  it("opens the notifications tab from the bell link, and a click on one marks it read", async () => {
    renderWithStore(<SelfServicePage />, "/self-service?tab=notifications");
    expect(screen.getByRole("tab", { name: /^Notifications/ })).toHaveAttribute("aria-selected", "true");
    fireEvent.click(await screen.findByRole("link", { name: "Leave approved" }));
    await waitFor(() => expect(notificationsApi.markRead).toHaveBeenCalledWith("tenant-1", "notif-1"));
  });

  it("N5: names the leave type on each balance card", async () => {
    renderWithStore(<SelfServicePage />, "/self-service?tab=leaves");
    expect(await screen.findByText("Casual leave · 2026")).toBeInTheDocument();
  });

  it("switches to leaves tab and displays balances and requests", async () => {
    renderWithStore(<SelfServicePage />);

    await waitFor(() => {
      expect(screen.getByText("Campus Holiday Announcement")).toBeInTheDocument();
    });

    const leavesTab = screen.getByRole("tab", { name: /Leave balances and history/i });
    fireEvent.click(leavesTab);

    await waitFor(() => {
      expect(screen.getByText("15")).toBeInTheDocument();
      expect(screen.getByText(/days left/i)).toBeInTheDocument();
      expect(screen.getByText("Academic symposium")).toBeInTheDocument();
      expect(screen.getByText("Approved")).toBeInTheDocument();
    });
  });

  it("allows staff to submit a leave request and refreshes the history", async () => {
    renderWithStore(<SelfServicePage />);
    await waitFor(() => expect(screen.getByText("Campus Holiday Announcement")).toBeInTheDocument());
    fireEvent.click(screen.getByRole("tab", { name: /Leave balances and history/i }));
    await waitFor(() => expect(screen.getByRole("heading", { name: "Apply for leave" })).toBeInTheDocument());

    fireEvent.change(await screen.findByLabelText(/Leave type/), { target: { value: "lt-1" } });
    fireEvent.change(screen.getByLabelText(/Start date/), { target: { value: "2026-12-10" } });
    fireEvent.change(screen.getByLabelText(/End date/), { target: { value: "2026-12-10" } });
    fireEvent.change(screen.getByLabelText(/^Reason/), { target: { value: "Personal appointment" } });
    fireEvent.click(screen.getByRole("button", { name: "Submit leave request" }));

    await waitFor(() => {
      expect(selfServiceApi.submitLeaveRequest).toHaveBeenCalledWith("tenant-1", expect.objectContaining({
        leaveTypeId: "lt-1", startDate: "2026-12-10", endDate: "2026-12-10",
        unit: "FULL_DAY", reason: "Personal appointment",
      }));
      expect(screen.getByText(/Your leave request was submitted/)).toBeInTheDocument();
    });
  });

  it("switches to notifications tab and displays alerts", async () => {
    renderWithStore(<SelfServicePage />);

    await waitFor(() => {
      expect(screen.getByText("Campus Holiday Announcement")).toBeInTheDocument();
    });

    // Notifications load only when their tab is first opened, so the count shows after the click.
    const notifsTab = screen.getByRole("tab", { name: /Notifications/i });
    fireEvent.click(notifsTab);

    await waitFor(() => {
      expect(screen.getByText("Leave approved")).toBeInTheDocument();
      expect(screen.getByText("Your symposium leave was approved.")).toBeInTheDocument();
    });
    expect(screen.getByRole("tab", { name: /Notifications \(1\)/i })).toBeInTheDocument();
  });

  describe("cancelling my own leave", () => {
    const request = (id: string, status: string, startDate: string) => ({
      leaveRequestId: id, leaveTypeId: "lt-1", unit: "FULL_DAY", startDate, endDate: startDate, reason: `Reason ${id}`,
      daysCounted: 1, processCode: "NON_TEACHING_LEAVE_COLLEGE", status, createdAt: "2026-11-05T00:00:00Z",
    });
    const cancelButtons = () => screen.queryAllByRole("button", { name: /^Cancel leave for/ });

    it("offers Cancel only for waiting or approved leave that has not started", async () => {
      vi.mocked(selfServiceApi.getLeaveRequests).mockResolvedValue([
        request("waiting", "PENDING", "2099-03-02"), request("approved", "APPROVED", "2099-03-03"),
        request("started", "APPROVED", "2020-03-03"), request("rejected", "REJECTED", "2099-03-04"),
      ]);
      renderWithStore(<SelfServicePage />, "/self-service?tab=leaves");
      expect(await screen.findByText("Reason started")).toBeInTheDocument();
      expect(cancelButtons()).toHaveLength(2);
      expect(screen.getByText(/ask the person who gave the last approval/)).toBeInTheDocument();
    });

    it("sends the reason, reads the list again and names the payroll to check", async () => {
      vi.mocked(selfServiceApi.getLeaveRequests)
        .mockResolvedValueOnce([request("l-1", "APPROVED", "2099-03-03")])
        .mockResolvedValue([request("l-1", "CANCELLED", "2099-03-03")]);
      vi.mocked(selfServiceApi.cancelLeaveRequest).mockResolvedValue({ payrollMonthsToCheck: ["March 2099"] });
      renderWithStore(<SelfServicePage />, "/self-service?tab=leaves");
      await screen.findByText("Reason l-1");
      fireEvent.click(cancelButtons()[0]);
      const dialog = await screen.findByRole("dialog");
      expect(within(dialog).getByText(/days go back to your balance/)).toBeInTheDocument();
      expect(within(dialog).getByRole("button", { name: "Cancel leave" })).toBeDisabled();
      fireEvent.change(within(dialog).getByLabelText(/Reason for cancelling/), { target: { value: "Trip was moved" } });
      fireEvent.click(within(dialog).getByRole("button", { name: "Cancel leave" }));
      await waitFor(() => expect(selfServiceApi.cancelLeaveRequest).toHaveBeenCalledWith("tenant-1", "l-1", "Trip was moved"));
      expect(await screen.findByText(/payroll for March 2099 was already prepared/)).toBeInTheDocument();
      await waitFor(() => expect(cancelButtons()).toHaveLength(0));
    });

    it("shows the server's reason when the leave cannot be cancelled", async () => {
      vi.mocked(selfServiceApi.getLeaveRequests).mockResolvedValue([request("l-1", "APPROVED", "2099-03-03")]);
      vi.mocked(selfServiceApi.cancelLeaveRequest).mockRejectedValue({ isAxiosError: true, response: { status: 409, data: { error: "The payroll of that month is already approved." } } });
      renderWithStore(<SelfServicePage />, "/self-service?tab=leaves");
      await screen.findByText("Reason l-1");
      fireEvent.click(cancelButtons()[0]);
      const dialog = await screen.findByRole("dialog");
      fireEvent.change(within(dialog).getByLabelText(/Reason for cancelling/), { target: { value: "Trip was moved" } });
      fireEvent.click(within(dialog).getByRole("button", { name: "Cancel leave" }));
      expect(await screen.findByText("The payroll of that month is already approved.")).toBeInTheDocument();
    });
  });

  it("isolates API errors: campus notices still render even when leave records fail", async () => {
    vi.mocked(selfServiceApi.getLeaveBalances).mockRejectedValue(new Error("500 Server Error"));
    renderWithStore(<SelfServicePage />);

    await waitFor(() => {
      expect(screen.getByText("Campus Holiday Announcement")).toBeInTheDocument();
      expect(screen.getByText("Campus is closed tomorrow.")).toBeInTheDocument();
    });

    const leavesTab = screen.getByRole("tab", { name: /Leave balances and history/i });
    fireEvent.click(leavesTab);

    await waitFor(() => {
      expect(screen.getByText("Leave records could not be loaded. Please try again.")).toBeInTheDocument();
      expect(screen.getByRole("button", { name: /Try again/i })).toBeInTheDocument();
    });
  });
});
