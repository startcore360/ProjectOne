import { act, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { notificationsApi } from "../api/notificationsApi";
import { NOTIFICATION_REFRESH_MS, useNotifications } from "./useNotifications";

vi.mock("../api/notificationsApi", () => ({
  notificationsApi: { list: vi.fn(), summary: vi.fn(), pendingApprovalCount: vi.fn(), markRead: vi.fn(), markAllRead: vi.fn() },
}));

describe("useNotifications polling fallback", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.mocked(notificationsApi.list).mockResolvedValue([]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 0 });
    vi.mocked(notificationsApi.pendingApprovalCount).mockResolvedValue(0);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.resetAllMocks();
  });

  it("refreshes once per 60 seconds when no live event arrives", async () => {
    const { unmount } = renderHook(() => useNotifications("tenant-1"));
    await act(async () => { await Promise.resolve(); });
    expect(notificationsApi.list).toHaveBeenCalledTimes(1);
    expect(notificationsApi.summary).toHaveBeenCalledTimes(1);
    expect(notificationsApi.pendingApprovalCount).toHaveBeenCalledTimes(1);
    expect(NOTIFICATION_REFRESH_MS).toBe(60_000);

    await act(async () => {
      await vi.advanceTimersByTimeAsync(NOTIFICATION_REFRESH_MS);
    });
    expect(notificationsApi.list).toHaveBeenCalledTimes(2);

    await act(async () => {
      await vi.advanceTimersByTimeAsync(NOTIFICATION_REFRESH_MS);
    });
    expect(notificationsApi.list).toHaveBeenCalledTimes(3);
    unmount();
  });

  it("refreshes immediately when the browser tab regains focus", async () => {
    const { unmount } = renderHook(() => useNotifications("tenant-1"));
    await act(async () => { await Promise.resolve(); });
    expect(notificationsApi.list).toHaveBeenCalledTimes(1);

    await act(async () => {
      window.dispatchEvent(new Event("focus"));
      await Promise.resolve();
    });
    expect(notificationsApi.list).toHaveBeenCalledTimes(2);
    unmount();
  });


  it("applies live unread counts and refreshes on new notification events", async () => {
    const { result, unmount } = renderHook(() => useNotifications("tenant-1"));
    await act(async () => { await Promise.resolve(); });
    await act(async () => {
      window.dispatchEvent(new CustomEvent("edu360:live-event", {
        detail: { type: "UNREAD_COUNT", payload: { unreadCount: 7 } },
      }));
    });
    expect(result.current.unreadCount).toBe(7);
    expect(result.current.hasReadState).toBe(true);

    await act(async () => {
      window.dispatchEvent(new CustomEvent("edu360:live-event", {
        detail: { type: "APPROVAL_COUNT", payload: { pendingCount: 4 } },
      }));
    });
    expect(result.current.pendingApprovalCount).toBe(4);
    expect(result.current.approvalCountStatus).toBe("ready");

    await act(async () => {
      window.dispatchEvent(new CustomEvent("edu360:live-event", {
        detail: { type: "NOTIFICATION_CREATED", payload: { notificationId: "new-1" } },
      }));
      await Promise.resolve();
    });
    expect(notificationsApi.list).toHaveBeenCalledTimes(2);
    expect(notificationsApi.summary).toHaveBeenCalledTimes(2);
    expect(notificationsApi.pendingApprovalCount).toHaveBeenCalledTimes(2);
    unmount();
  });

  it("reports a count that was never read as failed, not as 0, and keeps a known count when a later read fails", async () => {
    vi.mocked(notificationsApi.pendingApprovalCount).mockRejectedValue(new Error("down"));
    const { result, unmount } = renderHook(() => useNotifications("tenant-1"));
    await act(async () => { await vi.advanceTimersByTimeAsync(0); });
    expect(result.current.approvalCountStatus).toBe("error");

    vi.mocked(notificationsApi.pendingApprovalCount).mockResolvedValue(3);
    await act(async () => { await result.current.refresh(); });
    expect(result.current).toMatchObject({ approvalCountStatus: "ready", pendingApprovalCount: 3 });

    vi.mocked(notificationsApi.pendingApprovalCount).mockRejectedValue(new Error("down"));
    await act(async () => { await result.current.refresh(); });
    expect(result.current).toMatchObject({ approvalCountStatus: "ready", pendingApprovalCount: 3 });
    unmount();
  });

  it("does not bring the old count back when a refresh overlaps with marking as read", async () => {
    const unread = { notificationId: "n1", triggerCode: "X", title: "T", body: null, priorityClass: "NORMAL", createdAt: "2026-12-01T00:00:00Z", readAt: null };
    vi.mocked(notificationsApi.list).mockResolvedValue([unread]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 1 });
    const { result, unmount } = renderHook(() => useNotifications("tenant-1"));
    await act(async () => { await vi.advanceTimersByTimeAsync(0); });
    expect(result.current.unreadCount).toBe(1);

    // This read starts before the click and comes back after it, still saying 1.
    let answerOldRead!: (value: { unreadCount: number }) => void;
    vi.mocked(notificationsApi.summary).mockReturnValueOnce(new Promise((resolve) => { answerOldRead = resolve; }));
    let refreshing!: Promise<void>;
    act(() => { refreshing = result.current.refresh(); });
    vi.mocked(notificationsApi.markRead).mockResolvedValue();
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 0 });
    vi.mocked(notificationsApi.list).mockResolvedValue([{ ...unread, readAt: "2026-12-01T01:00:00Z" }]);
    await act(async () => { await result.current.markRead("n1"); });
    expect(result.current.unreadCount).toBe(0);
    await act(async () => { answerOldRead({ unreadCount: 1 }); await refreshing; });
    expect(result.current.unreadCount).toBe(0);
    expect(result.current.items[0].readAt).toBeTruthy();
    unmount();
  });

  it("restores the server count when marking as read fails", async () => {
    vi.mocked(notificationsApi.list).mockResolvedValue([{ notificationId: "n1", triggerCode: "X", title: "T", body: null, priorityClass: "NORMAL", createdAt: "2026-12-01T00:00:00Z", readAt: null }]);
    vi.mocked(notificationsApi.summary).mockResolvedValue({ unreadCount: 1 });
    vi.mocked(notificationsApi.markRead).mockRejectedValue(new Error("down"));
    const { result, unmount } = renderHook(() => useNotifications("tenant-1"));
    await act(async () => { await vi.advanceTimersByTimeAsync(0); });
    await act(async () => { await result.current.markRead("n1"); });
    expect(result.current.unreadCount).toBe(1);
    unmount();
  });

  it("does not poll when no tenant is active", async () => {
    const { unmount } = renderHook(() => useNotifications(null));
    await act(async () => {
      await vi.advanceTimersByTimeAsync(3 * NOTIFICATION_REFRESH_MS);
    });
    expect(notificationsApi.list).not.toHaveBeenCalled();
    expect(notificationsApi.pendingApprovalCount).not.toHaveBeenCalled();
    unmount();
  });
});
