import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import { notificationsApi, type BellNotification } from "../api/notificationsApi";
import { NotificationBell } from "./NotificationBell";
import { timeAgo } from "../utils/timeAgo";

vi.mock("../api/notificationsApi", () => ({
  notificationsApi: { list: vi.fn(), summary: vi.fn(), pendingApprovalCount: vi.fn(), markRead: vi.fn(), markAllRead: vi.fn() },
}));

function renderBell(tenantId: string | null = "tenant-1") {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(
    setUser({
      id: "u1",
      displayName: "Riya Teacher",
      tenantId,
      userType: "STAFF",
      platformRole: null,
      roleCode: "PROFESSOR",
      roleName: "Professor",
      photoUrl: null,
      mustChangePassword: false,
    }),
  );
  return render(
    <Provider store={store}>
      <MemoryRouter>
        <NotificationBell />
      </MemoryRouter>
    </Provider>,
  );
}

const base = (over: Partial<BellNotification>): BellNotification => ({
  notificationId: "n1",
  triggerCode: "TIMETABLE_PUBLISHED",
  title: "Timetable published",
  body: "Week 12 is live",
  priorityClass: "NORMAL",
  createdAt: new Date().toISOString(),
  ...over,
});

describe("NotificationBell", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    vi.mocked(notificationsApi.list).mockResolvedValue([]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 0 });
    vi.mocked(notificationsApi.pendingApprovalCount).mockResolvedValue(0);
  });

  it("shows a waiting-for-approval row and links approval notifications to the inbox", async () => {
    vi.mocked(notificationsApi.pendingApprovalCount).mockResolvedValue(2);
    vi.mocked(notificationsApi.list).mockResolvedValue([
      base({ notificationId: "ap", title: "Waiting for your approval: salary change", entityType: "APPROVAL_REQUEST", entityId: "r1", readAt: "2026-11-01T00:00:00Z" }),
    ]);
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: /Notifications/ }));
    expect(await screen.findByText("2 items need your decision. Open the approval inbox to review.")).toBeInTheDocument();
    const link = screen.getByRole("link", { name: "Waiting for your approval: salary change" });
    expect(link).toHaveAttribute("href", "/approvals");
  });

  it("links every kind of notification to its own screen", async () => {
    vi.mocked(notificationsApi.list).mockResolvedValue([
      base({ notificationId: "g", title: "New grievance received", entityType: "GRIEVANCE_CASE", entityId: "c1" }),
      base({ notificationId: "nn", title: "Sports day", entityType: "NOTICE_BULLETIN", entityId: "n9" }),
    ]);
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: /Notifications/ }));
    expect(await screen.findByRole("link", { name: "New grievance received" })).toHaveAttribute("href", "/governance/grievances");
    expect(screen.getByRole("link", { name: "Sports day" })).toHaveAttribute("href", "/notices");
  });

  it("asks for desktop alerts only from a button and turns them on when allowed", async () => {
    const requestPermission = vi.fn().mockImplementation(async () => {
      (window as unknown as { Notification: { permission: string } }).Notification.permission = "granted";
      return "granted";
    });
    vi.stubGlobal("Notification", Object.assign(vi.fn(), { permission: "default", requestPermission }));
    localStorage.clear();
    renderBell();
    expect(requestPermission).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("button", { name: /Notifications/ }));
    fireEvent.click(await screen.findByRole("button", { name: "Turn on desktop alerts" }));
    await waitFor(() => expect(requestPermission).toHaveBeenCalledTimes(1));
    expect(await screen.findByText("Desktop alerts are on.")).toBeInTheDocument();
    vi.unstubAllGlobals();
  });

  it("explains when the browser has blocked desktop alerts", async () => {
    vi.stubGlobal("Notification", Object.assign(vi.fn(), { permission: "denied", requestPermission: vi.fn() }));
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: /Notifications/ }));
    expect(await screen.findByText(/Desktop alerts are blocked in your browser/)).toBeInTheDocument();
    vi.unstubAllGlobals();
  });

  it("shows an unread count and lists notifications when the server sends a read state", async () => {
    vi.mocked(notificationsApi.list).mockResolvedValue([
      base({ notificationId: "a", readAt: null }),
      base({ notificationId: "b", title: "Absence alert", readAt: null }),
      base({ notificationId: "c", title: "Old one", readAt: "2026-11-01T00:00:00Z" }),
    ]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 2 });
    renderBell();
    const button = await screen.findByRole("button", { name: "Notifications, 2 unread" });
    fireEvent.click(button);
    expect(await screen.findByText("Absence alert")).toBeInTheDocument();
    expect(screen.getByText("Old one")).toBeInTheDocument();
    expect(screen.getAllByRole("button", { name: /Mark ".*" as read/ })).toHaveLength(2);
  });

  it("includes pending approvals in the bell badge and announces them in the panel", async () => {
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 2 });
    vi.mocked(notificationsApi.pendingApprovalCount).mockResolvedValue(3);
    renderBell();
    const bell = await screen.findByRole("button", { name: "Notifications, 2 unread, 3 pending approvals" });
    expect(bell).toHaveTextContent("5");
    fireEvent.click(bell);
    expect(await screen.findByRole("status")).toHaveTextContent("3 approvals awaiting your decision");
  });

  it("marks one notification as read and lowers the count", async () => {
    vi.mocked(notificationsApi.list).mockResolvedValue([base({ readAt: null })]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 1 });
    vi.mocked(notificationsApi.markRead).mockResolvedValue();
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: "Notifications, 1 unread" }));
    fireEvent.click(await screen.findByRole("button", { name: 'Mark "Timetable published" as read' }));
    await waitFor(() => expect(notificationsApi.markRead).toHaveBeenCalledWith("tenant-1", "n1"));
    expect(await screen.findByRole("button", { name: "Notifications" })).toBeInTheDocument();
  });

  it("marks everything read", async () => {
    vi.mocked(notificationsApi.list).mockResolvedValue([base({ readAt: null }), base({ notificationId: "b", readAt: null })]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 2 });
    vi.mocked(notificationsApi.markAllRead).mockResolvedValue();
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: "Notifications, 2 unread" }));
    fireEvent.click(await screen.findByRole("button", { name: "Mark all read" }));
    await waitFor(() => expect(notificationsApi.markAllRead).toHaveBeenCalledWith("tenant-1"));
  });

  it("shows no count and no mark-read controls while the server has no read state", async () => {
    vi.mocked(notificationsApi.list).mockResolvedValue([base({})]);
    vi.mocked(notificationsApi.summary).mockRejectedValue(new Error("404"));
    renderBell();
    const button = await screen.findByRole("button", { name: "Notifications" });
    fireEvent.click(button);
    expect(await screen.findByText("Timetable published")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Mark/ })).not.toBeInTheDocument();
  });

  it("shows the empty state", async () => {
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: "Notifications" }));
    expect(await screen.findByRole("heading", { name: "No notifications yet" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Refresh notifications" })).toBeInTheDocument();
  });

  it("shows an error state when loading fails", async () => {
    vi.mocked(notificationsApi.list).mockRejectedValue(new Error("boom"));
    vi.mocked(notificationsApi.summary).mockRejectedValue(new Error("boom"));
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: "Notifications" }));
    expect(await screen.findByRole("heading", { name: "Notifications are unavailable" })).toBeInTheDocument();
    expect(screen.getByRole("alert")).toHaveTextContent("Could not load notifications.");
    expect(screen.getByRole("button", { name: "Retry" })).toBeInTheDocument();
  });

  it("closes on the backdrop and the close button, and returns focus to the bell", async () => {
    renderBell();
    const bell = await screen.findByRole("button", { name: "Notifications" });
    fireEvent.click(bell);
    fireEvent.click(await screen.findByRole("button", { name: "Close notifications" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(bell).toHaveFocus();
    fireEvent.click(bell);
    const dialog = await screen.findByRole("dialog", { name: "Notifications" });
    fireEvent.mouseDown(dialog.parentElement as HTMLElement);
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("closes on Escape", async () => {
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: "Notifications" }));
    expect(await screen.findByRole("dialog", { name: "Notifications" })).toBeInTheDocument();
    fireEvent.keyDown(document, { key: "Escape" });
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("renders nothing for a user without a tenant", () => {
    const { container } = renderBell(null);
    expect(container).toBeEmptyDOMElement();
    expect(notificationsApi.list).not.toHaveBeenCalled();
  });

  it("formats relative times safely", () => {
    const now = Date.parse("2026-11-11T12:00:00Z");
    expect(timeAgo("2026-11-11T11:59:50Z", now)).toBe("now");
    expect(timeAgo("2026-11-11T11:55:00Z", now)).toBe("5m");
    expect(timeAgo("2026-11-11T09:00:00Z", now)).toBe("3h");
    expect(timeAgo("2026-11-09T12:00:00Z", now)).toBe("2d");
    expect(timeAgo("not-a-date", now)).toBe("");
  });
});
