import { memo, useCallback, useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Link, useNavigate } from "react-router-dom";
import { Icon } from "../../../components/ui/Icon";
import { Button, EmptyState, ErrorState, SkeletonText } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useNotifications } from "../hooks/useNotifications";
import { timeAgo } from "../utils/timeAgo";
import { LIVE_EVENT_NAME, type LiveEnvelope } from "../../live/liveSocket";
import {
  desktopAlertState,
  disableDesktopAlerts,
  enableDesktopAlerts,
  showDesktopAlert,
  type DesktopAlertState,
  type LiveNotificationPayload,
} from "../utils/desktopAlerts";
import { ALL_NOTIFICATIONS_PATH, routeForNotification, type NotificationTarget } from "../utils/notificationRoutes";

const MAX_VISIBLE = 10;
const FOCUSABLE_SELECTOR = 'a[href], button:not([disabled]), [tabindex]:not([tabindex="-1"])';

/**
 * Header bell for tenant users (staff, students, parents). app-console users have no
 * tenant notifications and never see it. The server owns the data and the read state; this
 * component only shows what `GET /me/notifications` returns.
 *
 * Layout follows the app's own overlay pattern (D10 openMore): on phones the list opens as a
 * bottom sheet over a dimmed backdrop; on larger screens it is a panel under the top bar with
 * a transparent backdrop that closes it. It is rendered in a portal so no parent can clip it.
 */
export const NotificationBell = memo(function NotificationBell() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId ?? null);
  const { items, loading, error, hasReadState, unreadCount, pendingApprovalCount, markRead, markAllRead, refresh } = useNotifications(tenantId);
  const userType = useAppSelector((s) => s.auth.user?.userType ?? null);
  const { canAny, permissions } = useTenantAccess();
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const [alertState, setAlertState] = useState<DesktopAlertState>(() => desktopAlertState());
  const [showBlockedHelp, setShowBlockedHelp] = useState(false);
  const buttonRef = useRef<HTMLButtonElement>(null);
  const panelRef = useRef<HTMLElement>(null);
  const panelId = useId();

  const close = useCallback(() => {
    setOpen(false);
    buttonRef.current?.focus();
  }, []);

  // Until the permissions have loaded, send the person to the page itself; its own gate decides.
  const pathFor = (target: NotificationTarget) =>
    routeForNotification(target, { userType, canAny: permissions ? canAny : undefined });

  // Read by the alert when it is clicked, which can be long after it was shown.
  const openFromAlert = useRef<(payload: LiveNotificationPayload) => void>(() => undefined);
  useEffect(() => {
    openFromAlert.current = (payload) => {
      setOpen(false);
      if (payload.notificationId) void markRead(payload.notificationId);
      navigate(pathFor(payload));
    };
  });

  // A new notification arrives over the live socket: show a desktop alert when the tab is in the background.
  useEffect(() => {
    if (!tenantId) return undefined;
    const onLive = (raw: Event) => {
      const event = (raw as CustomEvent<LiveEnvelope>).detail;
      if (event?.type !== "NOTIFICATION_CREATED") return;
      const payload = event.payload as LiveNotificationPayload | undefined;
      showDesktopAlert(payload, () => { if (payload) openFromAlert.current(payload); });
    };
    window.addEventListener(LIVE_EVENT_NAME, onLive);
    return () => window.removeEventListener(LIVE_EVENT_NAME, onLive);
  }, [tenantId]);

  // The person can also allow or block alerts in the browser settings, or switch them in another tab.
  useEffect(() => {
    const sync = () => setAlertState(desktopAlertState());
    window.addEventListener("focus", sync);
    window.addEventListener("storage", sync);
    return () => {
      window.removeEventListener("focus", sync);
      window.removeEventListener("storage", sync);
    };
  }, []);

  const turnOnAlerts = useCallback(async () => setAlertState(await enableDesktopAlerts()), []);
  const turnOffAlerts = useCallback(() => setAlertState(disableDesktopAlerts()), []);

  useEffect(() => {
    if (!open) return undefined;
    panelRef.current?.focus();
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        close();
        return;
      }
      if (event.key !== "Tab" || !panelRef.current) return;
      const focusable = Array.from(panelRef.current.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR));
      if (focusable.length === 0) {
        event.preventDefault();
        panelRef.current.focus();
        return;
      }
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      const activeIndex = focusable.indexOf(document.activeElement as HTMLElement);
      if (event.shiftKey && activeIndex <= 0) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && (activeIndex === -1 || activeIndex === focusable.length - 1)) {
        event.preventDefault();
        first.focus();
      }
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open, close]);

  if (!tenantId) return null;

  const hasUnread = hasReadState && unreadCount > 0;
  const labelParts = [hasUnread ? `${unreadCount} unread` : null, pendingApprovalCount > 0 ? `${pendingApprovalCount} pending approvals` : null].filter(Boolean);
  const label = labelParts.length ? `Notifications, ${labelParts.join(", ")}` : "Notifications";
  // D9: the badge is the unread count. Each approval also sends a message, so adding approvals would count them twice.
  const badgeCount = hasUnread ? unreadCount : 0;
  const alertsOff = alertState === "ask" || alertState === "off";
  const visible = items.slice(0, MAX_VISIBLE);

  return (
    <>
      <Button
        ref={buttonRef}
        type="button"
        variant="tertiary"
        className={"app-icon-button notif-bell__button" + (alertsOff && !open ? " is-calling" : "")}
        aria-label={label}
        title={alertsOff ? "Desktop alerts are off. Open to turn them on." : undefined}
        aria-haspopup="dialog"
        aria-expanded={open}
        aria-controls={open ? panelId : undefined}
        onClick={() => { if (!open) void refresh(); setOpen((v) => !v); }}
      >
        <Icon name="bell" size={20} strokeWidth={1.75} />
        {badgeCount > 0 && <span className="notif-bell__badge" aria-hidden="true">{badgeCount > 99 ? "99+" : badgeCount}</span>}
      </Button>
      {open && createPortal(
        <div className="notif-bell__backdrop" role="presentation" onMouseDown={(e) => { if (e.target === e.currentTarget) close(); }}>
          <section id={panelId} ref={panelRef} tabIndex={-1} className="notif-bell__panel" role="dialog" aria-modal="true" aria-label="Notifications">
            <span className="notif-bell__grip" aria-hidden="true" />
            <header className="notif-bell__head">
              <div><h2>Notifications</h2>{pendingApprovalCount > 0 && <p className="notif-bell__state" role="status">{pendingApprovalCount} approval{pendingApprovalCount === 1 ? "" : "s"} awaiting your decision</p>}</div>
              <div className="notif-bell__head-actions">
                {hasUnread && <Button type="button" variant="tertiary" size="sm" className="notif-bell__link" onClick={() => void markAllRead()}>Mark all read</Button>}
                {alertState !== "unsupported" && (
                  <Button
                    type="button"
                    variant="tertiary"
                    size="sm"
                    className={"app-icon-button notif-bell__button notif-bell__alert-switch" + (alertsOff ? " is-calling" : "")}
                    aria-label={alertState === "on" ? "Turn off desktop alerts" : alertsOff ? "Turn on desktop alerts" : "Desktop alerts are blocked. Show how to allow them"}
                    aria-expanded={alertState === "blocked" ? showBlockedHelp : undefined}
                    title={alertState === "on" ? "Desktop alerts are on" : alertsOff ? "Desktop alerts are off" : "Desktop alerts are blocked"}
                    onClick={() => {
                      if (alertState === "on") turnOffAlerts();
                      else if (alertsOff) void turnOnAlerts();
                      else setShowBlockedHelp((shown) => !shown);
                    }}
                  >
                    <Icon name={alertState === "on" ? "bell" : "bell-off"} size={18} strokeWidth={1.75} />
                  </Button>
                )}
                <Button type="button" variant="tertiary" size="sm" className="app-icon-button notif-bell__close" onClick={close} aria-label="Close notifications">
                  <Icon name="x" size={16} />
                </Button>
              </div>
            </header>
            <div className="notif-bell__body">
              {alertsOff && (
                <div className="notif-bell__alerts">
                  <span>Get a pop-up on your desktop when something new needs you.</span>
                  <Button type="button" variant="secondary" size="sm" onClick={() => void turnOnAlerts()}>Turn on</Button>
                </div>
              )}
              {alertState === "blocked" && showBlockedHelp && (
                <div className="notif-bell__alerts" role="status">
                  <span>Desktop alerts are blocked in your browser. Allow notifications for this site in the browser settings, then reload.</span>
                </div>
              )}
              {pendingApprovalCount > 0 && (
                <Link to="/approvals" className="notif-bell__item is-unread" onClick={() => setOpen(false)}>
                  <div className="notif-bell__text">
                    <strong>Waiting for your approval</strong>
                    <span>{pendingApprovalCount} item{pendingApprovalCount === 1 ? "" : "s"} need{pendingApprovalCount === 1 ? "s" : ""} your decision. Open the approval inbox to review.</span>
                  </div>
                </Link>
              )}
              {error && (
                <ErrorState
                  title="Notifications are unavailable"
                  message={`${error} The notification service may be temporarily unavailable. Refresh and try again. If the problem continues, contact your institution administrator or EDU 360 support.`}
                  action={<Button type="button" variant="secondary" onClick={() => void refresh()}>Retry</Button>}
                />
              )}
              {loading && items.length === 0 && (
                <div className="notif-bell__list" role="status" aria-busy="true" aria-label="Loading notifications">
                  <span className="sr-only">Loading notifications...</span>
                  {Array.from({ length: 3 }, (_, index) => (
                    <div className="notif-bell__item" aria-hidden="true" key={index}>
                      <div className="notif-bell__text">
                        <SkeletonText height="1rem" width="65%" />
                        <SkeletonText height="0.875rem" width="90%" />
                        <SkeletonText height="0.75rem" width="30%" />
                      </div>
                    </div>
                  ))}
                </div>
              )}
              {!loading && !error && items.length === 0 && (
                <EmptyState
                  title="No notifications yet"
                  description="There are no new notifications for your account. Refresh to check again. If you expected an important update, contact your institution administrator or EDU 360 support."
                  action={<Button type="button" variant="secondary" onClick={() => void refresh()}>Refresh notifications</Button>}
                />
              )}
              {visible.length > 0 && (
                <ul className="notif-bell__list">
                  {visible.map((n) => {
                    const unread = hasReadState && (n.readAt === null || n.readAt === undefined);
                    const priority = n.priorityClass !== "NORMAL";
                    return (
                      <li key={n.notificationId} className={"notif-bell__item" + (unread ? " is-unread" : "") + " notif-row"}>
                        <div className="notif-bell__text">
                          <Link to={pathFor(n)} className="notif-row__open" onClick={() => { setOpen(false); if (unread) void markRead(n.notificationId); }}><strong>{n.title}</strong></Link>
                          {n.body && <span>{n.body}</span>}
                          <small>
                            {priority && <span className="notif-bell__tag">{n.priorityClass.toLowerCase()}</span>}
                            {timeAgo(n.createdAt)}
                          </small>
                        </div>
                        {unread && (
                          <Button type="button" variant="tertiary" size="sm" className="notif-bell__link" aria-label={`Mark "${n.title}" as read`} onClick={() => void markRead(n.notificationId)}>
                            Mark read
                          </Button>
                        )}
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
            <footer className="notif-bell__foot">
              <Link to={ALL_NOTIFICATIONS_PATH} onClick={() => setOpen(false)}>View all in Self-service</Link>
            </footer>
          </section>
        </div>,
        document.body,
      )}
    </>
  );
});
