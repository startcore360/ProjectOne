import { useCallback, useEffect, useMemo, useState } from "react";
import { Icon } from "../../../components/ui/Icon";
import {
  Button,
  EmptyState,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  PermissionDeniedState,
  Spinner,
  Tabs,
  TextAreaField,
} from "../../../design-system/components";
import { getPermissionDenialDetails, type PermissionDenialDetails } from "../../../services/apiHelper";
import { useConfirm } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import {
  CHECKIN_LIMITS,
  staffCheckInApi,
  type CheckInInboxItem,
  type CheckInReviewedItem,
} from "../api/staffCheckInApi";
import {
  formatCalendarDate,
  formatCoordinates,
  formatDateTime,
  formatMeters,
  formatScore,
  readServerProblem,
  statusPresentation,
  type ServerProblem,
} from "../lib/checkInPresentation";
import { LoadingBlock } from "../components/LoadingBlock";
import { CheckInStatusBadge } from "../components/CheckInStatusBadge";
import "../StaffCheckIn.css";

type Decision = "APPROVED" | "REJECTED";
type LoadState = "loading" | "ready" | "error" | "denied";

type StaffNamed = { staffUserId: string; staffDisplayName: string | null };

function staffLabel(item: StaffNamed): string {
  return item.staffDisplayName?.trim() || `Staff member …${item.staffUserId.slice(-6)}`;
}

function staffSubtitle(item: { staffCode: string | null; designation: string | null; departmentName: string | null }): string {
  return [item.staffCode, item.designation, item.departmentName].filter((part) => part && part.trim()).join(" · ");
}

const REVIEW_STATUS_NOTE: Record<string, string> = {
  PROVISIONAL: "The automatic live-camera check was not confident, so this check-in needs your decision.",
  CHECK_IN_ONLY: "Nobody reviewed this check-in by the end of its day. It is not counted as present or absent until someone decides it. You can still approve or reject it.",
};

/** Fetches the selfie through the files download endpoint; the server decides who may see it and records the view. */
function SelfiePreview({ tenantId, fileId, purged }: { tenantId: string; fileId: string | null; purged?: boolean }) {
  const [state, setState] = useState<{ url: string | null; error: string; loading: boolean }>({ url: null, error: "", loading: Boolean(fileId) });

  useEffect(() => {
    if (!fileId) return undefined;
    let active = true;
    let objectUrl: string | null = null;
    // Fresh state per photo comes from the caller's key, so no reset here.
    staffCheckInApi.downloadSelfie(tenantId, fileId)
      .then((blob) => {
        if (!active) return;
        objectUrl = URL.createObjectURL(blob);
        setState({ url: objectUrl, error: "", loading: false });
      })
      .catch((error) => {
        if (!active) return;
        const problem = readServerProblem(error);
        setState({
          url: null,
          loading: false,
          error: problem.status === 403 || problem.status === 404
            ? "You don't have access to this photo."
            : problem.code === "FILE_NOT_AVAILABLE"
              ? "This photo is no longer available."
              : "The photo could not be loaded.",
        });
      });
    return () => {
      active = false;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [tenantId, fileId]);

  return (
    <div className="checkin-selfie">
      {!fileId ? (
        <div className="checkin-camera__placeholder">
          <Icon name="user" size={28} />
          <span>{purged ? "The photo was deleted after the retention period." : "No photo is stored for this check-in."}</span>
        </div>
      ) : state.loading ? (
        <Spinner label="Loading photo…" />
      ) : state.url ? (
        <img src={state.url} alt="Check-in selfie" />
      ) : (
        <div className="checkin-camera__placeholder"><Icon name="lock" size={28} /><span>{state.error}</span></div>
      )}
    </div>
  );
}

/** The facts a reviewer compares against the photo; the same for waiting and reviewed items. */
function CheckInFacts({ item }: { item: CheckInInboxItem | CheckInReviewedItem }) {
  const coordinates = "latitude" in item ? formatCoordinates(item.latitude, item.longitude) : null;
  return (
    <dl className="checkin-facts">
      <div><dt>Check-in time</dt><dd>{formatDateTime(item.capturedAt)}</dd></div>
      <div><dt>Attendance day</dt><dd>{formatCalendarDate(item.attendanceDate)}</dd></div>
      <div><dt>Staff code</dt><dd>{item.staffCode?.trim() || "—"}</dd></div>
      <div><dt>Designation</dt><dd>{item.designation?.trim() || "—"}</dd></div>
      <div><dt>Department</dt><dd>{item.departmentName?.trim() || "—"}</dd></div>
      <div><dt>Device</dt><dd>{item.deviceType?.trim() || "Not recorded"}</dd></div>
      {coordinates !== null && <div><dt>GPS position</dt><dd>{coordinates}</dd></div>}
      <div><dt>Distance from campus point</dt><dd>{formatMeters(item.distanceFromInstitutionM)}</dd></div>
      <div><dt>Location accuracy</dt><dd>± {formatMeters(item.gpsAccuracyMeters)}</dd></div>
      <div><dt>Live photo score (0 to 1)</dt><dd>{formatScore(item.livenessConfidence)}</dd></div>
    </dl>
  );
}

export default function StaffCheckInReviewPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const [items, setItems] = useState<CheckInInboxItem[]>([]);
  const [loadState, setLoadState] = useState<LoadState>("loading");
  const [loadError, setLoadError] = useState("");
  const [denial, setDenial] = useState<PermissionDenialDetails | null>(null);
  const [tab, setTab] = useState<"waiting" | "reviewed">("waiting");
  const [selectedId, setSelectedId] = useState("");
  const [remark, setRemark] = useState("");
  const [remarkError, setRemarkError] = useState("");
  const [busy, setBusy] = useState<Decision | null>(null);
  const [problem, setProblem] = useState<ServerProblem | null>(null);
  const [feedback, setFeedback] = useState("");

  const [reviewed, setReviewed] = useState<CheckInReviewedItem[]>([]);
  const [reviewedState, setReviewedState] = useState<LoadState | "idle">("idle");
  const [reviewedError, setReviewedError] = useState("");
  const [reviewedDenial, setReviewedDenial] = useState<PermissionDenialDetails | null>(null);
  const [nextBefore, setNextBefore] = useState<string | null>(null);
  const [loadingMore, setLoadingMore] = useState(false);
  const [selectedReviewedId, setSelectedReviewedId] = useState("");
  const { confirm, dialog: confirmDialog } = useConfirm();

  const load = useCallback(async () => {
    if (!tenantId) {
      setLoadState("error");
      setLoadError("Your account is not linked to an institution. Contact your administrator.");
      return;
    }
    setLoadState("loading");
    setLoadError("");
    try {
      const next = await staffCheckInApi.listPendingReviews(tenantId);
      setItems(next);
      setSelectedId((current) => (next.some((item) => item.staffAttendanceCheckinId === current)
        ? current
        : next[0]?.staffAttendanceCheckinId ?? ""));
      setLoadState("ready");
    } catch (error) {
      const details = getPermissionDenialDetails(error);
      if (details) {
        setDenial(details);
        setLoadState("denied");
      } else {
        setLoadError(readServerProblem(error).message);
        setLoadState("error");
      }
    }
  }, [tenantId]);

  const loadReviewed = useCallback(async (before?: string | null) => {
    if (!tenantId) return;
    if (before) setLoadingMore(true);
    else {
      setReviewedState("loading");
      setReviewedError("");
    }
    try {
      const page = await staffCheckInApi.listReviewed(tenantId, before);
      if (before) {
        setReviewed((current) => [...current, ...page.items]);
      } else {
        setReviewed(page.items);
        setSelectedReviewedId((id) => (page.items.some((item) => item.staffAttendanceCheckinId === id)
          ? id
          : page.items[0]?.staffAttendanceCheckinId ?? ""));
      }
      setNextBefore(page.nextBefore);
      setReviewedState("ready");
    } catch (error) {
      const details = getPermissionDenialDetails(error);
      if (details) {
        setReviewedDenial(details);
        setReviewedState("denied");
      } else if (before) {
        // Keep what is shown; say the older page could not be loaded.
        setReviewedError(readServerProblem(error).message);
      } else {
        setReviewedError(readServerProblem(error).message);
        setReviewedState("error");
      }
    } finally {
      setLoadingMore(false);
    }
  }, [tenantId]);

  useEffect(() => { void load(); }, [load]);

  // The reviewed list is loaded the first time its tab opens, and again after each decision.
  useEffect(() => {
    if (tab === "reviewed" && reviewedState === "idle") void loadReviewed();
  }, [tab, reviewedState, loadReviewed]);

  const selected = useMemo(
    () => items.find((item) => item.staffAttendanceCheckinId === selectedId) ?? null,
    [items, selectedId],
  );
  const selectedReviewed = useMemo(
    () => reviewed.find((item) => item.staffAttendanceCheckinId === selectedReviewedId) ?? null,
    [reviewed, selectedReviewedId],
  );

  const select = (id: string) => {
    setSelectedId(id);
    setRemark("");
    setRemarkError("");
    setProblem(null);
  };

  const decide = async (decision: Decision) => {
    if (!selected || busy) return;
    const text = remark.trim();
    if (decision === "REJECTED" && !text) {
      setRemarkError("Enter a reason to reject this check-in. The staff member will see it.");
      return;
    }
    if (text.length > CHECKIN_LIMITS.maxRemarkLength) {
      setRemarkError(`Keep the reason to ${CHECKIN_LIMITS.maxRemarkLength} characters or fewer.`);
      return;
    }
    // Approval is final, so it is asked once more. Rejecting already needs a typed reason.
    if (decision === "APPROVED" && !(await confirm({
      title: "Approve this check-in?",
      message: `${staffLabel(selected)}, ${formatDateTime(selected.capturedAt)}. This decision is final.`,
      confirmLabel: "Approve check-in",
      confirmTone: "primary",
    }))) return;
    setBusy(decision);
    setProblem(null);
    setFeedback("");
    setRemarkError("");
    try {
      const result = decision === "APPROVED"
        ? await staffCheckInApi.approve(tenantId, selected.staffAttendanceCheckinId, text)
        : await staffCheckInApi.reject(tenantId, selected.staffAttendanceCheckinId, text);
      setFeedback(decision === "APPROVED"
        ? `Approved. ${staffLabel(selected)} is now marked ${statusPresentation(result.status).label.toLowerCase()}.`
        : `Rejected. ${staffLabel(selected)} will see your reason.`);
      setRemark("");
      setReviewedState("idle"); // reload the Reviewed tab from the server next time it opens
      await load();
    } catch (error) {
      const next = readServerProblem(error);
      setProblem(next);
      // Someone else decided it, or it left your scope: refresh so the list is honest.
      if (next.status === 404 || next.status === 409 || next.code === "CHECKIN_NOT_REVIEWABLE") void load();
    } finally {
      setBusy(null);
    }
  };

  const renderReviewedList = () => {
    if (reviewedState === "idle" || reviewedState === "loading") return <LoadingBlock label="Loading reviewed check-ins…" />;
    if (reviewedState === "denied" && reviewedDenial) return <PermissionDeniedState details={reviewedDenial} />;
    if (reviewedState === "error") {
      return <ErrorState title="Could not load reviewed check-ins" message={reviewedError} action={<Button variant="secondary" onClick={() => void loadReviewed()}>Retry</Button>} />;
    }
    if (reviewed.length === 0) {
      return <EmptyState icon="clock" title="No reviewed check-ins yet" description="Check-ins you decide, or are allowed to see, appear here after a decision." />;
    }
    return (
      <div className="checkin-stack">
        <div className="app-approval-list" aria-label="Reviewed check-ins">
          {reviewed.map((item) => (
            <button
              type="button"
              key={item.staffAttendanceCheckinId}
              className={item.staffAttendanceCheckinId === selectedReviewedId ? "app-approval-item is-selected" : "app-approval-item"}
              aria-pressed={item.staffAttendanceCheckinId === selectedReviewedId}
              onClick={() => setSelectedReviewedId(item.staffAttendanceCheckinId)}
            >
              <span className="app-approval-item__top">
                <strong>{staffLabel(item)}</strong>
                <CheckInStatusBadge status={item.status} />
              </span>
              <span className="app-approval-item__meta">
                Checked in {formatDateTime(item.capturedAt)} · {item.status === "REJECTED" ? "Rejected" : "Approved"} {formatDateTime(item.reviewedAt)}
              </span>
              {item.status === "REJECTED" && item.reviewNote && (
                <span className="app-approval-item__meta">Reason: {item.reviewNote}</span>
              )}
            </button>
          ))}
        </div>
        {reviewedError && <Notice tone="danger" inline>{reviewedError}</Notice>}
        {nextBefore && (
          <Button variant="secondary" size="sm" busy={loadingMore} onClick={() => void loadReviewed(nextBefore)}>
            {loadingMore ? "Loading…" : "Show older"}
          </Button>
        )}
      </div>
    );
  };

  const renderList = () => {
    if (tab === "reviewed") return renderReviewedList();
    if (loadState === "loading") return <LoadingBlock label="Loading check-ins…" />;
    if (loadState === "denied" && denial) return <PermissionDeniedState details={denial} />;
    if (loadState === "error") {
      return <ErrorState title="Could not load check-ins" message={loadError} action={<Button variant="secondary" onClick={() => void load()}>Retry</Button>} />;
    }
    if (items.length === 0) {
      return <EmptyState icon="check-circle" title="You're all caught up" description="No staff check-ins are waiting for your decision." />;
    }
    return (
      <div className="app-approval-list">
        {items.map((item) => (
          <button
            type="button"
            key={item.staffAttendanceCheckinId}
            className={item.staffAttendanceCheckinId === selectedId ? "app-approval-item is-selected" : "app-approval-item"}
            aria-pressed={item.staffAttendanceCheckinId === selectedId}
            onClick={() => select(item.staffAttendanceCheckinId)}
          >
            <span className="app-approval-item__top">
              <strong>{staffLabel(item)}</strong>
              <CheckInStatusBadge status={item.status} />
            </span>
            {staffSubtitle(item) && <span className="app-approval-item__meta">{staffSubtitle(item)}</span>}
            <span className="app-approval-item__meta">Checked in {formatDateTime(item.capturedAt)}</span>
            <span className="app-approval-item__meta">Distance {formatMeters(item.distanceFromInstitutionM)} · Accuracy ± {formatMeters(item.gpsAccuracyMeters)}</span>
          </button>
        ))}
      </div>
    );
  };

  const renderDetail = () => {
    if (!selected) {
      return <EmptyState icon="file-text" title="Select a check-in" description="Choose a check-in from the list to see the photo and location details." />;
    }
    return (
      <div className="checkin-stack">
        <div className="checkin-status-card__top">
          <h3>{staffLabel(selected)}</h3>
          <CheckInStatusBadge status={selected.status} />
        </div>
        {REVIEW_STATUS_NOTE[selected.status] && <p className="checkin-muted">{REVIEW_STATUS_NOTE[selected.status]}</p>}
        <SelfiePreview key={selected.staffAttendanceCheckinId} tenantId={tenantId} fileId={selected.photoFileId} />
        <CheckInFacts item={selected} />
        <p className="checkin-muted">
          The score only says how much the photos looked like a live camera. It does not confirm who the person is. Compare the photo yourself before you approve.
        </p>
        {problem && (
          <Notice tone="danger" inline>
            <strong>Your decision was not saved.</strong> {problem.message}{problem.hint && <> {problem.hint}</>}
          </Notice>
        )}
        <TextAreaField
          id="checkin-review-remark"
          label="Reason or remark"
          hint="Required to reject. Optional to approve. The staff member can see it."
          rows={3}
          maxLength={CHECKIN_LIMITS.maxRemarkLength}
          value={remark}
          error={remarkError || undefined}
          onChange={(event) => { setRemark(event.target.value); if (remarkError) setRemarkError(""); }}
        />
        <div className="checkin-actions">
          <Button variant="danger" busy={busy === "REJECTED"} disabled={busy !== null} onClick={() => void decide("REJECTED")}>
            {busy === "REJECTED" ? "Rejecting…" : "Reject"}
          </Button>
          <Button busy={busy === "APPROVED"} disabled={busy !== null} onClick={() => void decide("APPROVED")}>
            {busy === "APPROVED" ? "Approving…" : "Approve"}
          </Button>
        </div>
        <p className="checkin-muted">The server checks again that you are allowed to decide this check-in when you submit.</p>
      </div>
    );
  };

  const renderReviewedDetail = () => {
    if (reviewedState !== "ready" || !selectedReviewed) {
      return <EmptyState icon="file-text" title="Select a check-in" description="Choose a reviewed check-in to see its photo and decision." />;
    }
    const item = selectedReviewed;
    const decidedBy = item.reviewedByMe ? "You" : item.reviewedByDisplayName?.trim() || "Another reviewer";
    return (
      <div className="checkin-stack" data-testid="reviewed-detail">
        <div className="checkin-status-card__top">
          <h3>{staffLabel(item)}</h3>
          <CheckInStatusBadge status={item.status} />
        </div>
        <p className="checkin-muted">
          {item.status === "REJECTED" ? "Rejected" : "Approved"} by {decidedBy} on {formatDateTime(item.reviewedAt)}.
          {item.decidedAfterDayEnd && " It was decided after its day ended (it had become check-in only)."}
        </p>
        {item.reviewNote && (
          <Notice tone={item.status === "REJECTED" ? "danger" : "info"} inline>
            <strong>{item.status === "REJECTED" ? "Reason:" : "Remark:"}</strong> {item.reviewNote}
          </Notice>
        )}
        <SelfiePreview key={item.staffAttendanceCheckinId} tenantId={tenantId} fileId={item.photoFileId} purged={item.photoPurged} />
        <CheckInFacts item={item} />
        <p className="checkin-muted">This decision is final and cannot be changed here.</p>
      </div>
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Staff check-in review"
        description="Approve or reject staff check-ins that need a person to look at them. You only see check-ins you are allowed to decide."
        actions={(
          <Button
            variant="secondary"
            onClick={() => (tab === "reviewed" ? void loadReviewed() : void load())}
            disabled={loadState === "loading" || busy !== null || reviewedState === "loading"}
          >
            <Icon name="refresh" size={16} /> Refresh
          </Button>
        )}
      />
      {feedback && <Notice tone="success" onDismiss={() => setFeedback("")}>{feedback}</Notice>}
      <div className="app-approval-layout">
        <Panel title="Check-ins">
          <div className="checkin-stack">
            <Tabs
              ariaLabel="Check-in lists"
              tabRole="button"
              activeId={tab}
              onChange={(id) => setTab(id === "reviewed" ? "reviewed" : "waiting")}
              items={[
                { id: "waiting", label: "Waiting for you", count: loadState === "ready" ? items.length : undefined },
                { id: "reviewed", label: "Reviewed" },
              ]}
            />
            {renderList()}
          </div>
        </Panel>
        <Panel title="Check-in details">
          {tab === "reviewed" ? renderReviewedDetail() : loadState === "ready" ? renderDetail() : (
            <EmptyState icon="file-text" title="Select a check-in" description="Open the Waiting for you list and choose a check-in." />
          )}
        </Panel>
      </div>
      {confirmDialog}
    </div>
  );
}
