/**
 * Desktop (browser) alerts for new in-app notifications.
 *
 * The server already pushes `NOTIFICATION_CREATED` over the live socket. When the tab is in the background we also
 * show a desktop alert, so a person sees it without watching the app. The browser only allows this after the person
 * says yes, so we ask from a button the person presses, never on page load.
 *
 * The alert shows only the title and the short body the server wrote (the server keeps private details out of it).
 * This works while the app is open in a tab; it is not push for a closed app (that needs a background worker).
 */

const ENABLED_KEY = "edu360:desktop-alerts";

export type DesktopAlertState = "unsupported" | "blocked" | "ask" | "off" | "on";

export function desktopAlertsSupported(): boolean {
  // Phones refuse alerts made by a page (they need a background worker), so never offer a switch that does nothing.
  return typeof window !== "undefined" && "Notification" in window && !/Android|iPhone|iPad|iPod|Mobile/i.test(navigator.userAgent);
}

/** What the bell should offer: ask (permission not decided), on, off (allowed but switched off), blocked, unsupported. */
export function desktopAlertState(): DesktopAlertState {
  if (!desktopAlertsSupported()) return "unsupported";
  if (Notification.permission === "denied") return "blocked";
  if (Notification.permission === "default") return "ask";
  return localStorage.getItem(ENABLED_KEY) === "off" ? "off" : "on";
}

/** Asks the browser for permission. Call this only from a click. Returns the resulting state. */
export async function enableDesktopAlerts(): Promise<DesktopAlertState> {
  if (!desktopAlertsSupported()) return "unsupported";
  if (Notification.permission === "default") {
    try {
      await Notification.requestPermission();
    } catch {
      // Older browsers use a callback; treat a failure as "not allowed".
    }
  }
  if (Notification.permission === "granted") localStorage.setItem(ENABLED_KEY, "on");
  return desktopAlertState();
}

export function disableDesktopAlerts(): DesktopAlertState {
  localStorage.setItem(ENABLED_KEY, "off");
  return desktopAlertState();
}

export type LiveNotificationPayload = {
  notificationId?: string;
  title?: string;
  body?: string;
  triggerCode?: string;
  priorityClass?: string;
  entityType?: string;
  entityId?: string;
};

/**
 * Shows a desktop alert for a live notification when the person is not looking at the app.
 * {@code onOpen} runs when the person clicks it. Returns true when an alert was shown. Never throws: a failing alert must not affect the page.
 */
export function showDesktopAlert(
  payload: LiveNotificationPayload | undefined,
  onOpen: () => void,
): boolean {
  try {
    if (desktopAlertState() !== "on" || !payload?.title) return false;
    const looking = document.visibilityState === "visible" && document.hasFocus();
    if (looking) return false;
    const alert = new Notification(payload.title, {
      body: payload.body || undefined,
      // One alert per notification: a repeat of the same one replaces it instead of stacking.
      tag: payload.notificationId,
      requireInteraction: payload.priorityClass === "EMERGENCY" || payload.priorityClass === "SECURITY",
    });
    alert.onclick = () => {
      window.focus();
      onOpen();
      alert.close();
    };
    return true;
  } catch {
    return false;
  }
}
