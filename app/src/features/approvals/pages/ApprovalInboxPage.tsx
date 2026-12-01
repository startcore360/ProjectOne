import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { Icon } from "../../../components/ui/Icon";
import { Button, Notice, PageHeader, Panel, TextAreaField, TextField } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import {
  approvalDelegationService,
  type ApprovalInboxItem,
  type ApprovalRequestSummary,
} from "../../institution-admin/api/approvalDelegationService";

type Decision = "APPROVED" | "REJECTED";
const formatDate = (value?: string | null) => {
  if (!value) return "Date unavailable";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "Date unavailable" : date.toLocaleString();
};
const readable = (value: string) =>
  value.replace(/_/g, " ").toLowerCase().replace(/\b\w/g, (letter) => letter.toUpperCase());

export default function ApprovalInboxPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [items, setItems] = useState<ApprovalInboxItem[]>([]);
  const [selectedId, setSelectedId] = useState("");
  const [request, setRequest] = useState<ApprovalRequestSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [detailLoading, setDetailLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [remark, setRemark] = useState("");
  const [search, setSearch] = useState("");
  const [feedback, setFeedback] = useState("");

  const loadInbox = useCallback(async (preferredId?: string) => {
    if (!tenantId) {
      setItems([]);
      setLoading(false);
      setError("Your signed-in account has no institution context. Sign out and sign in again; contact platform support if this continues.");
      return;
    }
    setLoading(true);
    setError("");
    try {
      const nextItems = await approvalDelegationService.listInbox(tenantId);
      setItems(nextItems);
      setSelectedId((current) => {
        const target = preferredId || current;
        return nextItems.some((item) => item.approvalRequestId === target)
          ? target
          : nextItems[0]?.approvalRequestId ?? "";
      });
    } catch {
      setError("The approval inbox could not be loaded. Check your connection and retry; contact your institution administrator if the problem continues.");
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => { void loadInbox(); }, [loadInbox]);

  useEffect(() => {
    let active = true;
    if (!tenantId || !selectedId) {
      setRequest(null);
      return () => { active = false; };
    }
    setDetailLoading(true);
    setFeedback("");
    approvalDelegationService.getApprovalRequest(tenantId, selectedId)
      .then((result) => { if (active) setRequest(result); })
      .catch(() => { if (active) setRequest(null); })
      .finally(() => { if (active) setDetailLoading(false); });
    return () => { active = false; };
  }, [tenantId, selectedId]);

  const filteredItems = useMemo(() => {
    const query = search.trim().toLowerCase();
    if (!query) return items;
    return items.filter((item) =>
      [item.processCode, item.subjectType, item.subjectDisplay ?? "", item.requesterActiveRole, item.approverRoleCode]
        .some((value) => value.toLowerCase().includes(query)),
    );
  }, [items, search]);

  const decide = async (decision: Decision) => {
    if (!tenantId || !request || busy) return;
    if (decision === "REJECTED" && !remark.trim()) {
      setFeedback("Add a decision remark before rejecting. The remark is required for the approval record.");
      return;
    }
    setBusy(true);
    setFeedback("");
    try {
      await approvalDelegationService.decideApproval(
        tenantId, request.approvalRequestId, decision, remark.trim() || undefined, request.currentStepNo,
      );
      setFeedback(decision === "APPROVED" ? "Approval decision recorded. The next approver or requester can continue." : "Request rejected. The requester can review your remark and follow up with the institution office.");
      setRemark("");
      await loadInbox();
    } catch {
      setFeedback("The decision could not be recorded because the request may have changed or your approval scope may no longer be valid. Refresh and retry; contact your institution administrator if it continues.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="app-page app-approval-page">
      <PageHeader title="Approval inbox" description="See the requests that are waiting for your decision. Open a request to read its details and approval steps, then record your decision." />
      <div className="app-approval-summary">
        <div>
          <span className="app-eyebrow">PENDING WITH YOU</span>
          <strong>{loading ? "…" : items.length}</strong>
          <span>Current approval steps assigned to your account</span>
        </div>
        <Button type="button" variant="secondary" size="sm" onClick={() => void loadInbox()} disabled={loading || busy}><Icon name="refresh" size={16} /> Refresh inbox</Button>
      </div>
      {error && <Notice tone="danger">{error}</Notice>}
      {feedback && <Notice tone={feedback.startsWith("The decision could not") ? "danger" : "success"}>{feedback}</Notice>}

      <div className="app-approval-layout">
        <Panel title="Assigned requests" description="This list shows only the requests that are waiting for your decision.">
          <div className="app-approval-list-tools">
            <TextField id="approval-search" label="Search approval requests" value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search by request details or role" />
          </div>
          {loading ? (
            <p className="app-approval-muted" role="status">Loading approval requests…</p>
          ) : filteredItems.length === 0 ? (
            <div className="app-approval-empty">
              <Icon name="check-circle" size={26} />
              <strong>{items.length === 0 ? "You’re all caught up" : "No matching requests"}</strong>
              <span>{items.length === 0 ? "There are no pending approval steps assigned to your active role." : "Try a different search term."}</span>
            </div>
          ) : (
            <div className="app-approval-list">
              {filteredItems.map((item) => (
                <Button type="button" key={item.approvalRequestId} variant="tertiary" block
                  className={item.approvalRequestId === selectedId ? "app-approval-item is-selected" : "app-approval-item"}
                  onClick={() => setSelectedId(item.approvalRequestId)}>
                  <span className="app-approval-item__top">
                    <strong>{item.subjectDisplay || readable(item.processCode || item.subjectType)}</strong>
                    <span className="app-approval-status">Pending</span>
                  </span>
                  <span className="app-approval-item__meta">Step {item.stepNo}</span>
                  <span className="app-approval-item__meta">Requested by {readable(item.requesterActiveRole)}</span>
                  <span className="app-approval-item__date">{formatDate(item.requestedAt)}</span>
                </Button>
              ))}
            </div>
          )}
        </Panel>

        <Panel title="Request details" description="Review the approval chain before making a decision.">
          {!selectedId ? (
            <div className="app-approval-empty">
              <Icon name="file-text" size={26} />
              <strong>Select a request</strong>
              <span>Choose a pending item to review its details and decision history.</span>
            </div>
          ) : detailLoading ? (
            <p className="app-approval-muted" role="status">Loading request details…</p>
          ) : !request ? (
            <Notice tone="warning">Request details are unavailable or the request is no longer in your approval scope. Refresh the inbox; contact your institution administrator if it remains unavailable.</Notice>
          ) : (
            <div className="app-approval-detail">
              <div className="app-approval-detail__heading">
                <div>
                  <span className="app-eyebrow">{readable(request.processCode)}</span>
                  <h2>{request.subject.display || readable(request.subject.type)}</h2>
                </div>
                <span className="app-approval-status">{readable(request.status)}</span>
              </div>
              <dl className="app-approval-facts">
                <div><dt>Current step</dt><dd>{request.currentStepNo}</dd></div>
              </dl>
              {request.processCode === "STAFF_ATTENDANCE_REVIEW" && (
                <p className="app-approval-muted">
                  This is a staff check-in. <Link to="/attendance/check-ins/review">Open staff check-in review</Link> to see the photo, location and accuracy before you decide.
                </p>
              )}
              {request.subject.type === "LEAVE_REQUEST" && request.subject.documentFileId && (
                request.subject.documentScanStatus === "CLEAN" ? (
                  <p><a className="app-link" href={`/api/tenants/${tenantId}/files/${request.subject.documentFileId}/download`}>
                    Download supporting document
                  </a></p>
                ) : request.subject.documentScanStatus === "PENDING" ? (
                  <Notice tone="info" inline>
                    The supporting document is uploaded and awaiting security scanning. It will be available to download when the scan is clear; contact your institution Admin if it remains pending.
                  </Notice>
                ) : (
                  <Notice tone="warning" inline>
                    The supporting document is not available because it did not pass security scanning. Ask the requester to upload a new file or contact EDU 360 support.
                  </Notice>
                )
              )}
              <h3>Approval chain</h3>
              <ol className="app-approval-timeline">
                {request.steps.map((step) => (
                  <li key={step.stepNo} className={step.stepNo === request.currentStepNo && step.decision === "PENDING" ? "is-current" : ""}>
                    <div className="app-approval-timeline__top">
                      <strong>{readable(step.approverRoleCode)}</strong>
                      <span>{readable(step.decision)}</span>
                    </div>
                    {step.actedActiveRole && <p>Acted in role: {readable(step.actedActiveRole)}</p>}
                    {step.remark && <p>Remark: {step.remark}</p>}
                    {step.decidedAt && <time>{formatDate(step.decidedAt)}</time>}
                    {step.skipReason && <p>Skipped: {step.skipReason}</p>}
                  </li>
                ))}
              </ol>
              {request.status === "PENDING" && (
                <div className="app-approval-decision">
                  <TextAreaField id="approval-remark" label="Decision remark (required for rejection)" rows={3} value={remark} onChange={(event) => setRemark(event.target.value)} placeholder="Add context for your decision" />
                  <div className="app-approval-decision__actions">
                    <Button type="button" variant="danger" busy={busy} onClick={() => void decide("REJECTED")}>Reject</Button>
                    <Button type="button" variant="primary" busy={busy} onClick={() => void decide("APPROVED")}>Approve</Button>
                  </div>
                  <p className="app-approval-muted">The server rechecks your active role, approval sequence, delegation and institution/department scope when you submit.</p>
                </div>
              )}
            </div>
          )}
        </Panel>
      </div>
    </div>
  );
}
