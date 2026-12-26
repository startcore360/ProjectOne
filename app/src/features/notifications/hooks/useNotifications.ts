import { useCallback, useEffect, useSyncExternalStore } from "react";
import { notificationsApi, type BellNotification } from "../api/notificationsApi";
import { LIVE_EVENT_NAME, type LiveEnvelope } from "../../live/liveSocket";
import { store, type RootState } from "../../../store";
import {
  clearNotifications,
  initialNotificationsState,
  setApprovalCountFailed,
  markAllNotificationsReadLocally,
  markNotificationReadLocally,
  setNotificationItems,
  setNotificationsError,
  setNotificationsLoading,
  setPendingApprovalCount,
  setUnreadCount,
} from "../../../store/slices/notificationsSlice";

/** D1 NFR: in-app notifications arrive within 1 minute, so the bell refreshes at least that often. */
export const NOTIFICATION_REFRESH_MS = 60_000;

export type NotificationsState = {
  items: BellNotification[];
  loading: boolean;
  error: string | null;
  /** True once the server sends a read state; false means "no unread count yet". */
  hasReadState: boolean;
  unreadCount: number;
  pendingApprovalCount: number;
  approvalCountStatus: "loading" | "ready" | "error";
  refresh: () => Promise<void>;
  markRead: (notificationId: string) => Promise<void>;
  markAllRead: () => Promise<void>;
};

// Selectors for narrow consumption
export const selectNotifications = (state: RootState) =>
  state.notifications ?? initialNotificationsState;
export const selectPendingApprovalCount = (state: RootState) =>
  state.notifications?.pendingApprovalCount ?? 0;
export const selectUnreadCount = (state: RootState) =>
  state.notifications?.unreadCount ?? 0;
export const selectNotificationItems = (state: RootState) =>
  state.notifications?.items ?? [];

// Shared controller ensuring exactly ONE timer, ONE focus listener, ONE live listener, and deduplicated in-flight fetches
let activeTenantId: string | null = null;
let timerId: ReturnType<typeof setInterval> | null = null;
let subscriberCount = 0;
let refreshInFlight: Promise<void> | null = null;
let globalFocusListener: (() => void) | null = null;
let globalLiveListener: ((raw: Event) => void) | null = null;
// Marking as read lowers the count on screen at once. A read of the server that overlaps with it may still carry the
// old count, so that read is thrown away and done again; otherwise the number would jump back up.
let readChanges = 0;
let readsBeingSaved = 0;
let refreshAfterSave = false;
let heldUnreadCount: number | null = null;

export async function refreshNotifications(tenantId: string | null | undefined): Promise<void> {
  if (!tenantId) return;
  if (refreshInFlight) return refreshInFlight;

  refreshInFlight = (async () => {
    store.dispatch(setNotificationsLoading(true));
    try {
      for (;;) {
        const changesAtStart = readChanges;
        const [listResult, summaryResult] = await Promise.allSettled([
          notificationsApi.list(tenantId),
          notificationsApi.summary(tenantId),
        ]);
        if (readsBeingSaved > 0) {
          refreshAfterSave = true;
          break;
        }
        if (changesAtStart !== readChanges) continue;
        if (listResult.status === "fulfilled") {
          store.dispatch(setNotificationItems(listResult.value));
        } else {
          store.dispatch(setNotificationsError("Could not load notifications."));
        }
        if (summaryResult.status === "fulfilled") {
          store.dispatch(setUnreadCount(summaryResult.value.unreadCount));
        }
        break;
      }
      // Approval inbox is an independent source: its failure must not suppress notifications.
      try {
        const approvalCount = await notificationsApi.pendingApprovalCount(tenantId);
        if (Number.isFinite(approvalCount) && approvalCount >= 0) {
          store.dispatch(setPendingApprovalCount(approvalCount));
        }
      } catch {
        // Keep the last known approval count; the next poll/focus refresh retries it.
        store.dispatch(setApprovalCountFailed());
      }
    } catch {
      store.dispatch(setNotificationsError("Could not load notifications."));
    } finally {
      store.dispatch(setNotificationsLoading(false));
      refreshInFlight = null;
    }
  })();

  return refreshInFlight;
}

/** Saves a read change and keeps the count steady while it is on its way. */
async function saveReadChange(tenantId: string, save: () => Promise<void>, failure: string): Promise<void> {
  readChanges++;
  readsBeingSaved++;
  let failed = false;
  try {
    await save();
  } catch {
    failed = true;
  } finally {
    readChanges++;
    readsBeingSaved--;
  }
  if (activeTenantId !== tenantId) return;
  if (failed) {
    store.dispatch(setNotificationsError(failure));
    heldUnreadCount = null;
    refreshAfterSave = true;
  }
  if (readsBeingSaved > 0) return;
  if (heldUnreadCount !== null) store.dispatch(setUnreadCount(heldUnreadCount));
  heldUnreadCount = null;
  if (refreshAfterSave) {
    refreshAfterSave = false;
    // One that is still running notices the change and reads again by itself.
    await refreshNotifications(tenantId);
  }
}

function setupSharedController(tenantId: string) {
  if (timerId !== null) {
    clearInterval(timerId);
    timerId = null;
  }
  if (globalFocusListener) {
    window.removeEventListener("focus", globalFocusListener);
    globalFocusListener = null;
  }
  if (globalLiveListener) {
    window.removeEventListener(LIVE_EVENT_NAME, globalLiveListener);
    globalLiveListener = null;
  }

  activeTenantId = tenantId;
  void refreshNotifications(tenantId);

  timerId = setInterval(() => {
    void refreshNotifications(tenantId);
  }, NOTIFICATION_REFRESH_MS);

  globalFocusListener = () => {
    void refreshNotifications(tenantId);
  };
  window.addEventListener("focus", globalFocusListener);

  globalLiveListener = (raw: Event) => {
    const event = (raw as CustomEvent<LiveEnvelope>).detail;
    if (!event) return;
    if (event.type === "NOTIFICATION_CREATED") {
      void refreshNotifications(tenantId);
    } else if (event.type === "APPROVAL_COUNT") {
      const value = event.payload?.pendingCount;
      if (typeof value === "number" && Number.isFinite(value) && value >= 0) {
        store.dispatch(setPendingApprovalCount(value));
      }
    } else if (event.type === "UNREAD_COUNT") {
      const value = event.payload?.unreadCount;
      if (typeof value === "number" && Number.isFinite(value) && value >= 0) {
        if (readsBeingSaved > 0) heldUnreadCount = value;
        else store.dispatch(setUnreadCount(value));
      }
    }
  };
  window.addEventListener(LIVE_EVENT_NAME, globalLiveListener);
}

function cleanupSharedController() {
  if (timerId !== null) {
    clearInterval(timerId);
    timerId = null;
  }
  if (globalFocusListener) {
    window.removeEventListener("focus", globalFocusListener);
    globalFocusListener = null;
  }
  if (globalLiveListener) {
    window.removeEventListener(LIVE_EVENT_NAME, globalLiveListener);
    globalLiveListener = null;
  }
  activeTenantId = null;
  refreshInFlight = null;
  refreshAfterSave = false;
  heldUnreadCount = null;
  store.dispatch(clearNotifications());
}

export function useNotifications(tenantId: string | null | undefined): NotificationsState {
  const state = useSyncExternalStore(
    store.subscribe,
    () => store.getState().notifications ?? initialNotificationsState,
    () => initialNotificationsState,
  );

  useEffect(() => {
    if (!tenantId) return undefined;

    subscriberCount++;
    if (activeTenantId !== tenantId) {
      setupSharedController(tenantId);
    }

    return () => {
      subscriberCount--;
      if (subscriberCount <= 0) {
        subscriberCount = 0;
        cleanupSharedController();
      }
    };
  }, [tenantId]);

  const refresh = useCallback(async () => {
    if (!tenantId) return;
    await refreshNotifications(tenantId);
  }, [tenantId]);

  const markRead = useCallback(
    async (notificationId: string) => {
      if (!tenantId) return;
      const now = new Date().toISOString();
      store.dispatch(markNotificationReadLocally({ notificationId, readAt: now }));
      await saveReadChange(
        tenantId,
        () => notificationsApi.markRead(tenantId, notificationId),
        "Could not mark the notification as read.",
      );
    },
    [tenantId],
  );

  const markAllRead = useCallback(async () => {
    if (!tenantId) return;
    const now = new Date().toISOString();
    store.dispatch(markAllNotificationsReadLocally({ readAt: now }));
    await saveReadChange(
      tenantId,
      () => notificationsApi.markAllRead(tenantId),
      "Could not mark all notifications as read.",
    );
  }, [tenantId]);

  return {
    items: state.items,
    loading: state.loading,
    error: state.error,
    hasReadState: state.hasReadState,
    unreadCount: state.unreadCount,
    pendingApprovalCount: state.pendingApprovalCount,
    approvalCountStatus: state.approvalCountStatus,
    refresh,
    markRead,
    markAllRead,
  };
}
