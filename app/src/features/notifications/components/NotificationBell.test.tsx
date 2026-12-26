import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter, useLocation } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer from "../../../store/slices/tenantPermissionsSlice";
import { notificationsApi, type BellNotification } from "../api/notificationsApi";
import { NotificationBell } from "./NotificationBell";
import { timeAgo } from "../utils/timeAgo";

vi.mock("../api/notificationsApi", () => ({
  notificationsApi: { list: vi.fn(), summary: vi.fn(), pendingApprovalCount: vi.fn(), markRead: vi.fn(), markAllRead: vi.fn() },
}));

function Where() {
  const { pathname, search } = useLocation();
  return <span data-testid="where">{pathname + search}</span>;
}

function stubAlerts(permission: string, requestPermission = vi.fn()) {
  const created: { onclick?: () => void }[] = [];
  class FakeAlert {
    static permission = permission;
    static requestPermission = requestPermission;
    onclick?: () => void;
    close = vi.fn();
    constructor() { created.push(this); }
  }
  vi.stubGlobal("Notification", FakeAlert);
  return created;
}

function renderBell(tenantId: string | null = "tenant-1") {
  const store = configureStore({ reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer } });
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
        {tenantId && <Where />}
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
    localStorage.clear();
    vi.mocked(notificationsApi.list).mockResolvedValue([]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 0 });
    vi.mocked(notificationsApi.pendingApprovalCount).mockResolvedValue(0);
  });

  afterEach(() => vi.unstubAllGlobals());

  it("shows a waiting-for-approval row and links approval notifications to the inbox", async () => {
    vi.mocked(notificationsApi.pendingApprovalCount).mockResolvedValue(2);
    vi.mocked(notificationsApi.list).mockResolvedValue([
      base({ notificationId: "ap", title: "Waiting for your approval: salary change", entityType: "APPROVAL_REQUEST", entityId: "r1", readAt: "2026-11-01T00:00:00Z" }),
    ]);
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: /Notifications/ }));
    expect(await screen.findByText("2 items need your decision. Open the approval inbox to review.")).toBeInTheDocument();
    const link = screen.getByRole("link", { name: "Waiting for your approval: salary change" });
    expect(link).toHaveAttribute("href", "/approvals?request=r1");
  });

  it("links every kind of notification to its own screen", async () => {
    vi.mocked(notificationsApi.list).mockResolvedValue([
      base({ notificationId: "g", title: "New grievance received", entityType: "GRIEVANCE_CASE", entityId: "c1" }),
      base({ notificationId: "nn", title: "Sports day", entityType: "NOTICE_BULLETIN", entityId: "n9" }),
    ]);
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: /Notifications/ }));
    expect(await screen.findByRole("link", { name: "New grievance received" })).toHaveAttribute("href", "/governance?tab=grievances&case=c1");
    expect(screen.getByRole("link", { name: "Sports day" })).toHaveAttribute("href", "/notices?notice=n9");
  });

  it("opens the item and lowers the count when a notification is clicked", async () => {
    vi.mocked(notificationsApi.list).mockResolvedValue([base({ entityType: "NOTICE_BULLETIN", entityId: "n9", readAt: null })]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 1 });
    vi.mocked(notificationsApi.markRead).mockResolvedValue();
    renderBell();
    fireEvent.click(await screen.findByRole("button", { name: "Notifications, 1 unread" }));
    fireEvent.click(await screen.findByRole("link", { name: "Timetable published" }));
    expect(screen.getByTestId("where")).toHaveTextContent("/notices?notice=n9");
    expect(notificationsApi.markRead).toHaveBeenCalledWith("tenant-1", "n1");
    expect(await screen.findByRole("button", { name: "Notifications" })).toBeInTheDocument();
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("moves both icons while desktop alerts are off, and leaves one still icon once they are on", async () => {
    const requestPermission = vi.fn().mockImplementation(async () => {
      (window as unknown as { Notification: { permission: string } }).Notification.permission = "granted";
      return "granted";
    });
    stubAlerts("default", requestPermission);
    renderBell();
    const bell = await screen.findByRole("button", { name: "Notifications" });
    expect(bell).toHaveClass("is-calling");
    expect(requestPermission).not.toHaveBeenCalled();
    fireEvent.click(bell);
    expect(await screen.findByText(/Get a pop-up on your desktop/)).toBeInTheDocument();
    const turnOn = screen.getByRole("button", { name: "Turn on desktop alerts" });
    expect(turnOn).toHaveClass("is-calling");
    fireEvent.click(turnOn);
    const turnOff = await screen.findByRole("button", { name: "Turn off desktop alerts" });
    expect(requestPermission).toHaveBeenCalledTimes(1);
    expect(turnOff).not.toHaveClass("is-calling");
    expect(bell).not.toHaveClass("is-calling");
    expect(screen.queryByText(/Get a pop-up on your desktop/)).not.toBeInTheDocument();
    fireEvent.click(turnOff);
    expect(await screen.findByRole("button", { name: "Turn on desktop alerts" })).toHaveClass("is-calling");
  });

  it("stays still when the browser has blocked desktop alerts, and explains on request", async () => {
    stubAlerts("denied");
    renderBell();
    const bell = await screen.findByRole("button", { name: "Notifications" });
    expect(bell).not.toHaveClass("is-calling");
    fireEvent.click(bell);
    expect(screen.queryByText(/Desktop alerts are blocked in your browser/)).not.toBeInTheDocument();
    fireEvent.click(await screen.findByRole("button", { name: /Desktop alerts are blocked/ }));
    expect(screen.getByText(/Desktop alerts are blocked in your browser/)).toBeInTheDocument();
  });

  it("opens the item and marks it read when the desktop alert is clicked", async () => {
    const created = stubAlerts("granted");
    vi.spyOn(document, "hasFocus").mockReturnValue(false);
    vi.spyOn(window, "focus").mockImplementation(() => undefined);
    vi.mocked(notificationsApi.markRead).mockResolvedValue();
    renderBell();
    await screen.findByRole("button", { name: "Notifications" });
    act(() => {
      window.dispatchEvent(new CustomEvent("edu360:live-event", {
        detail: { type: "NOTIFICATION_CREATED", payload: { notificationId: "x1", title: "Leave", triggerCode: "APPROVAL_WAITING", entityType: "APPROVAL_REQUEST", entityId: "r7" } },
      }));
    });
    expect(created).toHaveLength(1);
    act(() => created[0].onclick?.());
    expect(screen.getByTestId("where")).toHaveTextContent("/approvals?request=r7");
    await waitFor(() => expect(notificationsApi.markRead).toHaveBeenCalledWith("tenant-1", "x1"));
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

  it("counts only unread messages in the badge, so an approval is not counted twice, and announces approvals in the panel", async () => {
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 2 });
    vi.mocked(notificationsApi.pendingApprovalCount).mockResolvedValue(3);
    renderBell();
    const bell = await screen.findByRole("button", { name: "Notifications, 2 unread, 3 pending approvals" });
    expect(bell).toHaveTextContent(/^2$/);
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
