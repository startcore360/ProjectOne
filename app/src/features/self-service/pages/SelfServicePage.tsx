import { useCallback, useEffect, useState } from "react";
import { Link, useLocation, useSearchParams } from "react-router-dom";
import { humanizeCode } from "../../../components/common/humanize";
import {
  Badge,
  Button,
  ErrorState,
  PageHeader,
  Tabs,
  DataTable,
  MetricCard,
  StatusBadge,
  EmptyState,
  SkeletonCard,
  SkeletonMetricCard,
  SkeletonTable,
  SkeletonText,
  Notice,
  useReasonDialog,
} from "../../../design-system/components";
import { NoStaffProfileNotice } from "../../../components/feedback/NoStaffProfileNotice";
import { isNoStaffProfileError, isSchoolRoleCode } from "../../../components/feedback/noStaffProfile";
import { useAppSelector } from "../../../store/hooks";
import "../selfService.css";
import { useNotifications } from "../../notifications/hooks/useNotifications";
import { routeForNotification } from "../../notifications/utils/notificationRoutes";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import StaffLeaveApplicationPanel from "../components/StaffLeaveApplicationPanel";
import {
  selfServiceApi,
  type LeaveBalanceItem,
  type LeaveRequestItem,
  type NoticeItem,
} from "../api/selfServiceApi";
import { formatDateTime, formatDay, getLocalDateString } from "../../../utils/dateUtils";
import { useFeedback } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { askCancelReason, leaveDates, payrollWarning } from "../../leave/utils/leaveText";

type SelfServiceTab = "notices" | "leaves" | "notifications";

const asTab = (value: string | null): SelfServiceTab | null =>
  value === "notices" || value === "leaves" || value === "notifications" ? value : null;

/** CT-16: names the class or group a notice was written for, so it does not read as a notice to the whole school. */
function noticeAudience(notice: NoticeItem): string {
  if (notice.audienceLabel) return notice.audienceLabel;
  if (notice.audienceKind === "INSTITUTION") return "Everyone";
  return humanizeCode(notice.audienceKind || notice.noticeLevel) || "Campus";
}

export default function SelfServicePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const userType = useAppSelector((state) => state.auth.user?.userType);
  const roleCode = useAppSelector((state) => state.auth.user?.roleCode);

  const { canAny, permissions } = useTenantAccess();
  const toast = useFeedback();
  const { ask, dialog: reasonDialog } = useReasonDialog();

  // The notification bell links here with ?tab=notifications.
  const linkedTab = asTab(useSearchParams()[0].get("tab"));
  const { key: locationKey } = useLocation();
  const [activeTab, setActiveTab] = useState<SelfServiceTab>(linkedTab ?? "notices");
  const [loadedTabs, setLoadedTabs] = useState<Set<string>>(new Set(["notices", linkedTab ?? "notices"]));
  const openTab = useCallback((tab: SelfServiceTab) => {
    setActiveTab(tab);
    // Keep the same Set when the tab was already opened, so switching back does not reload it.
    setLoadedTabs((prev) => (prev.has(tab) ? prev : new Set(prev).add(tab)));
  }, []);
  useEffect(() => {
    if (linkedTab) openTab(linkedTab);
  }, [linkedTab, locationKey, openTab]);

  // Each section loads and fails independently so the other tabs remain usable
  // when a single API call returns an error (e.g. leave-balances 403).
  const [notices, setNotices] = useState<NoticeItem[]>([]);
  const [noticesLoading, setNoticesLoading] = useState(true);
  const [noticesError, setNoticesError] = useState<string | null>(null);

  const [balances, setBalances] = useState<LeaveBalanceItem[]>([]);
  const [requests, setRequests] = useState<LeaveRequestItem[]>([]);
  const [typeNames, setTypeNames] = useState<Record<string, string>>({});
  // Once shown, the leave form stays on screen while the lists reload, so its messages are not lost.
  const [leavesShown, setLeavesShown] = useState(false);
  const [leavesLoading, setLeavesLoading] = useState(true);
  const [leavesError, setLeavesError] = useState<string | null>(null);
  const [leavesNoProfile, setLeavesNoProfile] = useState(false);
  const [cancelling, setCancelling] = useState("");
  const [cancelError, setCancelError] = useState("");
  const [cancelWarning, setCancelWarning] = useState("");

  const {
    items: notifications,
    loading: notificationsLoading,
    error: notificationsError,
    refresh: refreshNotifications,
    markRead,
  } = useNotifications(tenantId);

  const MISSING_CTX = "Your account is not linked to an institution. Ask your administrator.";

  const loadNotices = useCallback(async () => {
    if (!tenantId) { setNoticesError(MISSING_CTX); setNoticesLoading(false); return; }
    setNoticesLoading(true);
    setNoticesError(null);
    try {
      setNotices(await selfServiceApi.getNotices(tenantId));
    } catch {
      setNoticesError("Campus notices could not be loaded. Please try again.");
    } finally {
      setNoticesLoading(false);
    }
  }, [tenantId]);

  const loadLeaves = useCallback(async () => {
    if (!tenantId) { setLeavesError(MISSING_CTX); setLeavesLoading(false); return; }
    setLeavesLoading(true);
    setLeavesError(null);
    setLeavesNoProfile(false);
    try {
      // Only for the names on the balance cards; the year is shown if this cannot be read.
      if (userType === "STAFF") {
        void Promise.resolve(selfServiceApi.getStaffLeaveTypes(tenantId))
          .then((types) => setTypeNames(Object.fromEntries((types ?? []).map((type) => [type.leaveTypeId, type.leaveName]))))
          .catch(() => undefined);
      }
      const [balsResult, reqsResult] = await Promise.allSettled([
        selfServiceApi.getLeaveBalances(tenantId),
        selfServiceApi.getLeaveRequests(tenantId),
      ]);
      if (balsResult.status === "fulfilled") {
        setBalances(balsResult.value);
      } else {
        setBalances([]);
      }
      if (reqsResult.status === "fulfilled") {
        setRequests(reqsResult.value);
      } else {
        setRequests([]);
      }
      const rejected = [balsResult, reqsResult].filter((r): r is PromiseRejectedResult => r.status === "rejected");
      if (rejected.some((r) => isNoStaffProfileError(r.reason))) {
        // No staff profile yet: show a friendly info message, not a red error.
        setLeavesNoProfile(true);
      } else if (rejected.length > 0) {
        setLeavesError("Leave records could not be loaded. Please try again.");
      }
    } catch {
      setLeavesError("Leave records could not be loaded. Please try again.");
    } finally {
      setLeavesLoading(false);
      setLeavesShown(true);
    }
  }, [tenantId, userType]);

  const mayCancelLeave = userType === "STAFF" && (!permissions || canAny(["LEAVE_CANCEL_OWN"]));
  const today = getLocalDateString();
  const canCancel = (request: LeaveRequestItem) =>
    ["PENDING", "BLOCKED", "APPROVED"].includes(request.status) && request.startDate > today;

  async function cancelLeave(request: LeaveRequestItem) {
    const reason = await askCancelReason(
      ask,
      request.status === "APPROVED"
        ? `Your approved leave for ${leaveDates(request.startDate, request.endDate)} will be cancelled and its days go back to your balance.`
        : `Your request for ${leaveDates(request.startDate, request.endDate)} will be withdrawn and nobody will decide on it.`,
    );
    if (!reason) return;
    setCancelError("");
    setCancelWarning("");
    setCancelling(request.leaveRequestId);
    try {
      const result = await selfServiceApi.cancelLeaveRequest(tenantId, request.leaveRequestId, reason);
      toast.success("Your leave was cancelled.");
      setCancelWarning(payrollWarning(result?.payrollMonthsToCheck));
    } catch (cause) {
      setCancelError(getApiErrorMessage(cause));
    } finally {
      setCancelling("");
      await loadLeaves(); // also after an error: the request may have been decided in the meantime
    }
  }

  // Load notices on mount (default tab). Load other tabs only on first activation.
  useEffect(() => { void loadNotices(); }, [loadNotices]);
  useEffect(() => { if (loadedTabs.has("leaves")) void loadLeaves(); }, [loadLeaves, loadedTabs]);

  const tabItems = [
    { id: "notices", label: `Campus notices (${notices.length})` },
    { id: "leaves", label: "Leave balances and history" },
    { id: "notifications", label: `Notifications (${notifications.length})` },
  ];

  return (
    <div className="app-page">
      <PageHeader
        title="Self-service"
        description="Read institution notices, apply for leave, check your leave balance and see your notifications."
      />

      {/* tabRole="tab" (default) gives correct tablist/tab/tabpanel semantics and aria-controls */}
      <Tabs
        items={tabItems}
        activeId={activeTab}
        onChange={(id) => openTab(id as SelfServiceTab)}
      />

      {/* Each panel has id="panel-{id}" and role="tabpanel" matching the Tabs component's
          aria-controls="panel-{id}" output so screen readers announce the relationship. */}

      <div
        id="panel-notices"
        role="tabpanel"
        aria-labelledby="tab-notices"
        hidden={activeTab !== "notices"}
        className="app-stack"
      >
        {noticesLoading && notices.length === 0 && (
          <div className="app-stack" role="status" aria-busy="true" aria-label="Loading notices">
            <span className="sr-only">Loading notices...</span>
            {Array.from({ length: 3 }, (_, index) => <SkeletonCard key={index} />)}
          </div>
        )}
        {noticesError && !noticesLoading && (
          <ErrorState
            message={noticesError}
            action={<Button variant="secondary" onClick={() => void loadNotices()}>Try again</Button>}
          />
        )}
        {(!noticesLoading || notices.length > 0) && !noticesError && (
          notices.length === 0 ? (
            <EmptyState
              title="No notices yet"
              description="Check back later for announcements from your institution."
            />
          ) : (
            notices.map((n) => (
              <div key={n.noticeId} className="app-card app-card--notice">
                <div className="app-card__header">
                  <h3 className="app-card__title">{n.title}</h3>
                  <div className="app-card__badges">
                    <Badge tone="info">{humanizeCode(n.noticeKind) || "General"}</Badge>
                    {n.noticeLevel === "URGENT" && <Badge tone="danger">Urgent</Badge>}
                    {(n.noticeLevel !== "URGENT" || n.audienceKind) && <Badge tone="neutral">{noticeAudience(n)}</Badge>}
                  </div>
                </div>
                <p className="app-card__body">{n.body}</p>
                {n.requiresAcknowledgment && !n.acknowledged && n.institutionId && (
                  <Button variant="secondary" onClick={async () => { try { await selfServiceApi.acknowledgeNotice(tenantId, n.institutionId!, n.noticeId); await loadNotices(); } catch { setNoticesError("Your acknowledgement could not be saved. Please try again."); } }}>Acknowledge</Button>
                )}
                <div className="app-card__meta">
                  Posted by: {n.authoredActiveRole === "NOTICE_BULLETIN" ? "Your institution" : humanizeCode(n.authoredActiveRole)} • {n.publishedAt ? formatDay(n.publishedAt) : "Just now"}
                </div>
              </div>
            ))
          )
        )}
      </div>

      <div
        id="panel-leaves"
        role="tabpanel"
        aria-labelledby="tab-leaves"
        hidden={activeTab !== "leaves"}
        className="app-stack"
      >
        {leavesLoading && !leavesShown && balances.length === 0 && requests.length === 0 && (
          <div className="app-stack" role="status" aria-busy="true" aria-label="Loading leave information">
            <span className="sr-only">Loading leave information...</span>
            <div className="kpi-grid" aria-hidden="true">
              {Array.from({ length: 3 }, (_, index) => <SkeletonMetricCard key={index} />)}
            </div>
            <SkeletonTable columns={4} rows={4} />
          </div>
        )}
        {leavesError && !leavesLoading && (
          <ErrorState
            message={leavesError}
            action={<Button variant="secondary" onClick={() => void loadLeaves()}>Try again</Button>}
          />
        )}
        {leavesNoProfile && !leavesLoading && (
          <NoStaffProfileNotice school={isSchoolRoleCode(roleCode)} feature="Leave balances and requests" />
        )}
        {(!leavesLoading || leavesShown || balances.length > 0 || requests.length > 0) && !leavesError && !leavesNoProfile && (
          <>
            {userType === "STAFF" && (
              <StaffLeaveApplicationPanel tenantId={tenantId} onSubmitted={() => void loadLeaves()} />
            )}
            <div>
              <h3 className="app-section-title">Leave balances</h3>
              <div className="kpi-grid">
                {balances.length === 0 ? (
                  <EmptyState
                    title="No leave balance yet"
                    description="No leave days have been given to your account yet."
                  />
                ) : (
                  balances.map((b) => (
                    <MetricCard
                      key={b.leaveBalanceId}
                      label={typeNames[b.leaveTypeId] ? `${typeNames[b.leaveTypeId]} · ${b.leaveYear}` : `Year ${b.leaveYear}`}
                      value={b.remainingDays}
                      unit="days left"
                      context={`Credited: ${b.creditedDays} • Used: ${b.usedDays}`}
                      mark="clock"
                    />
                  ))
                )}
              </div>
            </div>
            <div>
              <h3 className="app-section-title">Leave requests</h3>
              {mayCancelLeave && requests.length > 0 && (
                <p className="app-note">You can cancel a leave before it starts. After that, ask the person who gave the last approval.</p>
              )}
              {cancelError && <Notice tone="danger" inline>{cancelError}</Notice>}
              {cancelWarning && <Notice tone="warning" inline>{cancelWarning}</Notice>}
              <DataTable
                headers={["Dates", "Days", "Reason", "Status", ...(mayCancelLeave ? ["Actions"] : [])]}
                empty={requests.length === 0}
                emptyMessage="No leave requests yet."
              >
                {requests.map((r) => (
                  <tr key={r.leaveRequestId}>
                    <td className="ss-nowrap">{leaveDates(r.startDate, r.endDate)}</td>
                    <td>
                      {r.unit === "HALF_DAY" ? "Half day" : `${r.daysCounted} ${r.daysCounted === 1 ? "day" : "days"}`}
                      {r.lossOfPayDays && r.lossOfPayDays > 0 ? ` (${r.lossOfPayDays} unpaid, no balance left)` : ""}
                    </td>
                    <td>{r.reason}</td>
                    <td>
                      <StatusBadge status={r.status} />
                      {r.status === "REJECTED" && r.rejectionRemark && <p className="app-note">Reason: {r.rejectionRemark}</p>}
                    </td>
                    {mayCancelLeave && (
                      <td>
                        {canCancel(r) ? (
                          <Button
                            size="sm"
                            variant="secondary"
                            busy={cancelling === r.leaveRequestId}
                            disabled={Boolean(cancelling)}
                            aria-label={`Cancel leave for ${leaveDates(r.startDate, r.endDate)}`}
                            onClick={() => void cancelLeave(r)}
                          >
                            Cancel leave
                          </Button>
                        ) : "—"}
                      </td>
                    )}
                  </tr>
                ))}
              </DataTable>
            </div>
          </>
        )}
      </div>

      <div
        id="panel-notifications"
        role="tabpanel"
        aria-labelledby="tab-notifications"
        hidden={activeTab !== "notifications"}
        className="app-stack--sm"
      >
        {notificationsLoading && notifications.length === 0 && (
          <div className="app-stack--sm" role="status" aria-busy="true" aria-label="Loading notifications">
            <span className="sr-only">Loading notifications...</span>
            {Array.from({ length: 3 }, (_, index) => (
              <SkeletonCard key={index}>
                <SkeletonText height="1rem" width="60%" />
                <SkeletonText lines={2} height="0.875rem" />
              </SkeletonCard>
            ))}
          </div>
        )}
        {notificationsError && !notificationsLoading && (
          <ErrorState
            message={notificationsError}
            action={<Button variant="secondary" onClick={() => void refreshNotifications()}>Try again</Button>}
          />
        )}
        {(!notificationsLoading || notifications.length > 0) && !notificationsError && (
          notifications.length === 0 ? (
            <EmptyState
              title="No notifications"
              description="You are all caught up."
            />
          ) : (
            notifications.map((n) => {
              const unread = n.readAt === null || n.readAt === undefined;
              return (
                <div
                  key={n.notificationId}
                  className={"app-card app-card--notification notif-row" + (unread ? " is-unread" : "")}
                >
                  <div className="app-card__content">
                    <div className="app-card__title">
                      <Link
                        to={routeForNotification(n, { userType, canAny: permissions ? canAny : undefined })}
                        className="notif-row__open"
                        onClick={() => { if (unread) void markRead(n.notificationId); }}
                      >
                        {n.title}
                      </Link>
                      {unread && (
                        <span className="ss-unread">Unread</span>
                      )}
                    </div>
                    {n.body && <div className="app-card__body">{n.body}</div>}
                    <div className="app-card__meta">
                      {formatDateTime(n.createdAt)}
                      {unread && (
                        <button
                          type="button"
                          className="notif-bell__link ss-mark-read"
                          onClick={() => void markRead(n.notificationId)}
                        >
                          Mark read
                        </button>
                      )}
                    </div>
                  </div>
                  <Badge tone={n.priorityClass === "EMERGENCY" ? "danger" : "neutral"}>
                    {humanizeCode(n.priorityClass) || "Normal"}
                  </Badge>
                </div>
              );
            })
          )
        )}
      </div>
      {reasonDialog}
    </div>
  );
}
