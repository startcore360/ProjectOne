import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { Icon } from "../../../components/ui/Icon";
import {
  Button,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  SkeletonCard,
  StatusBadge,
  TextAreaField,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useFeedback } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { formatDateTime } from "../../../utils/dateUtils";
import { campusOperationsApi } from "../../campus-operations/api/campusOperationsApi";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import {
  approvalDelegationService,
  type ApprovalInboxItem,
  type ApprovalRequestSummary,
} from "../../institution-admin/api/approvalDelegationService";

type Decision = "APPROVED" | "REJECTED";
// TC-02 (flow report 22 Dec): the browser default printed "12/22/2026, 4:44:21 PM"; every other screen
// uses the shared "22 Dec 2026, 16:44" format.
const formatDate = (value?: string | null) => {
  const text = formatDateTime(value);
  return text === "\u2014" ? "Date unavailable" : text;
};
const readable = (value: string) =>
  value
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/\b\w/g, (letter) => letter.toUpperCase());

/** QA-073: only a pending request is "waiting"; a decided one says how it ended. */
function mineProgress(status: string | undefined, role: string | undefined, step: number): string {
  const state = (status ?? "PENDING").toUpperCase();
  if (state === "APPROVED") return "Approved";
  if (state === "REJECTED") return "Rejected";
  if (state === "CANCELLED" || state === "CANCELED") return "Cancelled";
  return `Waiting for ${readable(role ?? "")} (step ${step})`;
}

export default function ApprovalInboxPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [items, setItems] = useState<ApprovalInboxItem[]>([]);
  const [selectedId, setSelectedId] = useState("");
  const [request, setRequest] = useState<ApprovalRequestSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [detailLoading, setDetailLoading] = useState(false);
  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const [busy, setBusy] = useState<Decision | null>(null);
  const [detailVersion, setDetailVersion] = useState(0);
  const [error, setError] = useState("");
  const [remark, setRemark] = useState("");
  const [search, setSearch] = useState("");
  const [decisionError, setDecisionError] = useState("");
  const [view, setView] = useState<"waiting" | "mine">("waiting");
  // TC-01 (flow report 22 Dec): notices are approved on the Notices page, so they never reached this inbox.
  // Same rule as the Notices page banner: a publisher sees notices waiting that someone else wrote and the
  // server says they may approve. The server still enforces author-cannot-approve.
  const currentUserId = useAppSelector((state) => state.auth.user?.id ?? "");
  const canApproveNotices = useAppSelector((state) => {
    const actions = state.tenantPermissions?.current?.allowedActions ?? [];
    return ["NOTICE_PUBLISH_INSTITUTION", "NOTICE_PUBLISH_CLASS_DEPT", "NOTICE_PUBLISH_UNIVERSITY"].some(
      (action) => actions.includes(action),
    );
  });
  const activeInstitutionId = useActiveInstitutionId();
  const [noticesWaiting, setNoticesWaiting] = useState(0);
  useEffect(() => {
    if (!tenantId || !activeInstitutionId || !canApproveNotices) {
      setNoticesWaiting(0);
      return;
    }
    let active = true;
    campusOperationsApi
      .notices(tenantId, activeInstitutionId)
      .then((notices) => {
        if (!active) return;
        setNoticesWaiting(
          notices.filter(
            (notice) =>
              notice.status === "PENDING_APPROVAL" &&
              notice.created_by !== currentUserId &&
              notice.can_approve !== false,
          ).length,
        );
      })
      .catch(() => {
        if (active) setNoticesWaiting(0);
      });
    return () => {
      active = false;
    };
  }, [tenantId, activeInstitutionId, canApproveNotices, currentUserId]);

  const loadInbox = useCallback(
    async (preferredId?: string) => {
      if (!tenantId) {
        setItems([]);
        setLoading(false);
        setError(
          "Your signed-in account has no institution context. Sign out and sign in again; contact platform support if this continues.",
        );
        return;
      }
      setLoading(true);
      setError("");
      try {
        const nextItems =
          view === "mine"
            ? await approvalDelegationService.listMyRequests(tenantId)
            : await approvalDelegationService.listInbox(tenantId);
        setItems(nextItems);
        setSelectedId((current) => {
          const target = preferredId || current;
          return nextItems.some((item) => item.approvalRequestId === target)
            ? target
            : (nextItems[0]?.approvalRequestId ?? "");
        });
      } catch {
        setError(
          "The approval inbox could not be loaded. Check your connection and retry; contact your institution administrator if the problem continues.",
        );
      } finally {
        setLoading(false);
      }
    },
    [tenantId, view],
  );

  useEffect(() => {
    void loadInbox();
  }, [loadInbox]);

  useEffect(() => {
    let active = true;
    if (!tenantId || !selectedId) {
      setRequest(null);
      return () => {
        active = false;
      };
    }
    setDetailLoading(true);
    setDecisionError("");
    setRemark("");
    approvalDelegationService
      .getApprovalRequest(tenantId, selectedId)
      .then((result) => {
        if (active) setRequest(result);
      })
      .catch(() => {
        if (active) setRequest(null);
      })
      .finally(() => {
        if (active) setDetailLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId, selectedId, detailVersion]);

  const filteredItems = useMemo(() => {
    const query = search.trim().toLowerCase();
    if (!query) return items;
    return items.filter((item) =>
      [
        item.processCode,
        item.subjectType,
        item.subjectDisplay ?? "",
        item.requesterActiveRole,
        item.approverRoleCode,
      ].some((value) => value.toLowerCase().includes(query)),
    );
  }, [items, search]);

  const decide = async (decision: Decision) => {
    if (!tenantId || !request || busy) return;
    if (decision === "REJECTED" && !remark.trim()) {
      setDecisionError(
        "Add a decision remark before rejecting. The remark is required for the approval record.",
      );
      return;
    }
    const approving = decision === "APPROVED";
    const ok = await confirm({
      title: approving ? "Approve this request?" : "Reject this request?",
      message: `${request.subject.display || readable(request.subject.type)}. ${approving ? "The next approver or the requester can continue." : "The requester will see your remark."}`,
      confirmLabel: approving ? "Approve" : "Reject",
      confirmTone: approving ? "primary" : "danger",
    });
    if (!ok) return;
    setBusy(decision);
    setDecisionError("");
    try {
      await approvalDelegationService.decideApproval(
        tenantId,
        request.approvalRequestId,
        decision,
        remark.trim() || undefined,
        request.currentStepNo,
      );
      toast.success(
        approving
          ? "Approval recorded. The next approver or requester can continue."
          : "Request rejected. The requester can read your remark.",
      );
      setRemark("");
      setDetailVersion((value) => value + 1);
      await loadInbox();
    } catch (cause) {
      // Show the server's own reason when it gave one, so the approver knows what to fix.
      const status = (cause as { response?: { status?: number } })?.response?.status;
      const reason = status === 422 || status === 403 ? getApiErrorMessage(cause) : "";
      setDecisionError(
        reason ||
        "The decision could not be recorded because the request may have changed or your approval scope may no longer be valid. Refresh and retry; contact your institution administrator if it continues.",
      );
    } finally {
      setBusy(null);
    }
  };

  const cancelRequest = async () => {
    if (!tenantId || !request || busy) return;
    const ok = await confirm({
      title: "Cancel this request?",
      message: `${request.subject.display || readable(request.subject.type)}. It will be withdrawn and nobody will need to approve it. You can submit it again later.`,
      confirmLabel: "Cancel request",
      confirmTone: "danger",
    });
    if (!ok) return;
    setDecisionError("");
    try {
      await approvalDelegationService.cancelRequest(tenantId, request.approvalRequestId);
      toast.success("Request cancelled.");
      setDetailVersion((value) => value + 1);
      await loadInbox();
    } catch {
      setDecisionError(
        "The request could not be cancelled because an approver may already have acted on it. Refresh to see its current status.",
      );
    }
  };
  const canCancel =
    view === "mine" &&
    request?.status === "PENDING" &&
    request.steps.every((step) => step.decision === "PENDING");

  return (
    <div className="app-page app-approval-page">
      <PageHeader
        title="Approval inbox"
        description="See the requests that are waiting for your decision. Open a request to read its details and approval steps, then record your decision."
      />
      <div className="app-filter-tabs" role="group" aria-label="Choose which requests to show">
        {([["waiting", "Waiting for me"], ["mine", "My requests"]] as const).map(([id, label]) => (
          <button
            key={id}
            type="button"
            className={`app-filter-tab${view === id ? " app-filter-tab--active" : ""}`}
            aria-pressed={view === id}
            onClick={() => { setSelectedId(""); setView(id); }}
          >
            {label}
          </button>
        ))}
      </div>
      <div className="app-approval-summary">
        <div>
          <span className="app-eyebrow">{view === "mine" ? "Raised by you" : "Pending with you"}</span>
          <strong>{loading ? "…" : items.length}</strong>
          <span>Current approval steps assigned to your account</span>
        </div>
        <Button
          type="button"
          variant="secondary"
          size="sm"
          onClick={() => void loadInbox()}
          disabled={loading || Boolean(busy)}
        >
          <Icon name="refresh" size={16} /> Refresh inbox
        </Button>
      </div>
      {error && (
        <ErrorState
          title="The inbox could not be loaded"
          message={error}
          action={
            <Button variant="secondary" onClick={() => void loadInbox()}>
              Try again
            </Button>
          }
        />
      )}
      {view === "waiting" && noticesWaiting > 0 && (
        <Notice tone="info">
          <strong>
            {noticesWaiting === 1 ? "1 notice is" : `${noticesWaiting} notices are`} waiting for your approval.
          </strong>{" "}
          Notices are approved on the Notices page, not in this inbox.{" "}
          <Link to="/notices">Open notices</Link>
        </Notice>
      )}
      {decisionError && (
        <Notice tone="danger" onDismiss={() => setDecisionError("")}>
          {decisionError}
        </Notice>
      )}

      <div className="app-approval-layout">
        <Panel
          title={view === "mine" ? "My requests" : "Assigned requests"}
          description={
            view === "mine"
              ? "These are the requests you raised and where each one is now."
              : "This list shows only the requests that are waiting for your decision."
          }
        >
          <div className="app-approval-list-tools">
            <TextField
              id="approval-search"
              label="Search approval requests"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              placeholder="Search by request details or role"
            />
          </div>
          {loading ? (
            <div role="status" aria-label="Loading approval requests">
              <SkeletonCard />
              <SkeletonCard />
            </div>
          ) : filteredItems.length === 0 ? (
            <div className="app-approval-empty">
              <Icon name="check-circle" size={26} />
              <strong>
                {items.length === 0 ? "You’re all caught up" : "No matching requests"}
              </strong>
              <span>
                {items.length === 0
                  ? "There are no pending approval steps assigned to your active role."
                  : "Try a different search term."}
              </span>
            </div>
          ) : (
            <div className="app-approval-list">
              {filteredItems.map((item) => (
                <Button
                  type="button"
                  key={item.approvalRequestId}
                  variant="tertiary"
                  block
                  className={
                    item.approvalRequestId === selectedId
                      ? "app-approval-item is-selected"
                      : "app-approval-item"
                  }
                  onClick={() => setSelectedId(item.approvalRequestId)}
                >
                  <span className="app-approval-item__top">
                    <strong>
                      {item.subjectDisplay || readable(item.processCode || item.subjectType)}
                    </strong>
                    <StatusBadge status={view === "mine" ? item.requestStatus ?? "PENDING" : "PENDING"} />
                  </span>
                  <span className="app-approval-item__meta">
                    {view === "mine"
                      ? mineProgress(item.requestStatus, item.approverRoleCode, item.stepNo)
                      : `Step ${item.stepNo}`}
                  </span>
                  <span className="app-approval-item__meta">
                    Requested by {readable(item.requesterActiveRole)}
                  </span>
                  <span className="app-approval-item__date">{formatDate(item.requestedAt)}</span>
                </Button>
              ))}
            </div>
          )}
        </Panel>

        <Panel
          title="Request details"
          description="Review the approval chain before making a decision."
        >
          {!selectedId ? (
            <div className="app-approval-empty">
              <Icon name="file-text" size={26} />
              <strong>Select a request</strong>
              <span>Choose a pending item to review its details and decision history.</span>
            </div>
          ) : detailLoading ? (
            <div role="status" aria-label="Loading request details">
              <SkeletonCard />
            </div>
          ) : !request ? (
            <Notice tone="warning">
              Request details are unavailable or the request is no longer in your approval scope.
              Refresh the inbox; contact your institution administrator if it remains unavailable.
            </Notice>
          ) : (
            <div className="app-approval-detail">
              <div className="app-approval-detail__heading">
                <div>
                  <span className="app-eyebrow">{readable(request.processCode)}</span>
                  <h2>{request.subject.display || readable(request.subject.type)}</h2>
                </div>
                <StatusBadge status={request.status} />
              </div>
              <dl className="app-approval-facts">
                <div>
                  <dt>Current step</dt>
                  <dd>{request.currentStepNo}</dd>
                </div>
                {request.status === "PENDING" && (
                  <div>
                    <dt>Waiting for</dt>
                    <dd>
                      {readable(
                        request.steps.find((step) => step.stepNo === request.currentStepNo)
                          ?.approverRoleCode ?? "",
                      ) || "An approver"}
                    </dd>
                  </div>
                )}
              </dl>
              {request.processCode === "STAFF_ATTENDANCE_REVIEW" && (
                <p className="app-approval-muted">
                  This is a staff check-in.{" "}
                  <Link to="/attendance/check-ins/review">Open staff check-in review</Link> to see
                  the photo, location and accuracy before you decide.
                </p>
              )}
              {request.subject.type === "LEAVE_REQUEST" &&
                request.subject.documentFileId &&
                (request.subject.documentScanStatus === "CLEAN" ? (
                  <p>
                    <a
                      className="app-link"
                      href={`/api/tenants/${tenantId}/files/${request.subject.documentFileId}/download`}
                    >
                      Download supporting document
                    </a>
                  </p>
                ) : request.subject.documentScanStatus === "PENDING" ? (
                  <Notice tone="info" inline>
                    The supporting document is uploaded and awaiting security scanning. It will be
                    available to download when the scan is clear; contact your institution Admin if
                    it remains pending.
                  </Notice>
                ) : (
                  <Notice tone="warning" inline>
                    The supporting document is not available because it did not pass security
                    scanning. Ask the requester to upload a new file or contact EDU 360 support.
                  </Notice>
                ))}
              <h3>Approval chain</h3>
              <ol className="app-approval-timeline">
                {request.steps.map((step) => (
                  <li
                    key={step.stepNo}
                    className={
                      step.stepNo === request.currentStepNo && step.decision === "PENDING"
                        ? "is-current"
                        : ""
                    }
                  >
                    <div className="app-approval-timeline__top">
                      <strong>{readable(step.approverRoleCode)}</strong>
                      <StatusBadge status={step.decision} />
                    </div>
                    {step.actedActiveRole && <p>Acted in role: {readable(step.actedActiveRole)}</p>}
                    {step.remark && <p>Remark: {step.remark}</p>}
                    {step.decidedAt && <time>{formatDate(step.decidedAt)}</time>}
                    {step.skipReason && <p>Skipped: {step.skipReason}</p>}
                  </li>
                ))}
              </ol>
              {request.status === "PENDING" && view === "waiting" && (
                <div className="app-approval-decision">
                  <TextAreaField
                    id="approval-remark"
                    label="Decision remark (required for rejection)"
                    rows={3}
                    value={remark}
                    onChange={(event) => setRemark(event.target.value)}
                    placeholder="Add context for your decision"
                  />
                  <div className="app-approval-decision__actions">
                    <Button
                      type="button"
                      variant="danger"
                      busy={busy === "REJECTED"}
                      disabled={Boolean(busy)}
                      onClick={() => void decide("REJECTED")}
                    >
                      Reject
                    </Button>
                    <Button
                      type="button"
                      variant="primary"
                      busy={busy === "APPROVED"}
                      disabled={Boolean(busy)}
                      onClick={() => void decide("APPROVED")}
                    >
                      Approve
                    </Button>
                  </div>
                  <p className="app-approval-muted">
                    The server rechecks your active role, approval sequence, delegation and
                    institution/department scope when you submit.
                  </p>
                </div>
              )}
              {canCancel && (
                <div className="app-approval-decision__actions">
                  <Button type="button" variant="danger" disabled={Boolean(busy)} onClick={() => void cancelRequest()}>
                    Cancel request
                  </Button>
                </div>
              )}
            </div>
          )}
        </Panel>
      </div>
      {dialog}
    </div>
  );
}
