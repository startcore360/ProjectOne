import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link, useLocation, useSearchParams } from "react-router-dom";
import { Icon } from "../../../components/ui/Icon";
import {
  Button,
  DataTable,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  SkeletonCard,
  StatusBadge,
  TextAreaField,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useFeedback, useMediaQuery } from "../../../hooks";
import { leaveService } from "../../leave/api/leaveService";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { formatDay, formatDateTime } from "../../../utils/dateUtils";
import { campusOperationsApi, type Notice as NoticeItem } from "../../campus-operations/api/campusOperationsApi";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import {
  approvalDelegationService,
  type ApprovalInboxItem,
  type ApprovalRequestSummary,
  type ExamMarksDetail,
  type ExamTimetableDetail,
  type FeeStructureDetail,
} from "../../institution-admin/api/approvalDelegationService";
import "./ApprovalInboxPage.css";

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

const rupees = (value: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(value);

/** BUG-05: the charges behind a fee request, so nobody approves fees they have not seen. */
function FeeStructureCharges({ fees }: { fees: FeeStructureDetail }) {
  return (
    <>
      <h3>Fee items</h3>
      <dl className="app-approval-amounts" aria-label="Fee items">
        {fees.items.map((item, index) => (
          <div key={`${item.name}-${index}`}>
            <dt>{item.name}</dt>
            <dd>{rupees(item.amount)}</dd>
          </div>
        ))}
        <div className="app-approval-amounts__total">
          <dt>Total</dt>
          <dd>{rupees(fees.totalAmount)}</dd>
        </div>
      </dl>
      <h3>Instalments</h3>
      <dl className="app-approval-amounts" aria-label="Instalments">
        {fees.instalments.map((instalment) => (
          <div key={instalment.number}>
            <dt>
              {instalment.number} · Due {formatDay(instalment.dueDate)}
            </dt>
            <dd>{rupees(instalment.amount)}</dd>
          </div>
        ))}
      </dl>
    </>
  );
}

/** EX-11: every paper behind a timetable request, so nobody approves a timetable they have not seen. */
function ExamTimetablePapers({ timetable }: { timetable: ExamTimetableDetail }) {
  return (
    <>
      <h3>
        {timetable.papers.length === 1 ? "1 paper" : `${timetable.papers.length} papers`},{" "}
        {formatDay(timetable.startDate)} to {formatDay(timetable.endDate)}
      </h3>
      <dl className="app-approval-amounts" aria-label="Exam papers">
        {timetable.papers.map((paper, index) => (
          <div key={`${paper.subject}-${paper.className}-${index}`}>
            <dt>
              <strong>{[paper.subject, paper.className].filter(Boolean).join(" · ")}</strong>
              <br />
              {formatDay(paper.examDate)}, {paper.startTime.slice(0, 5)}–{paper.endTime.slice(0, 5)}
              <br />
              {paper.room ? `Room ${paper.room}` : "No room"} ·{" "}
              {paper.invigilators.length > 0
                ? `Invigilator: ${paper.invigilators.join(", ")}`
                : "No invigilator"}
            </dt>
            <dd>
              Max {paper.maxMarks}
              <br />
              Pass {paper.passMarks}
            </dd>
          </div>
        ))}
      </dl>
    </>
  );
}

/** EX-17: every student's mark behind a marks request. */
function ExamMarksList({ marks }: { marks: ExamMarksDetail }) {
  return (
    <>
      <h3>
        Marks of {marks.students.length === 1 ? "1 student" : `${marks.students.length} students`}
      </h3>
      <dl className="app-approval-amounts" aria-label="Student marks">
        {marks.students.map((student, index) => {
          const failed =
            !student.absent && student.marks != null && Number(student.marks) < Number(marks.passMarks);
          return (
            <div key={`${student.studentCode}-${index}`}>
              <dt>{[student.studentName, student.studentCode].filter(Boolean).join(" · ")}</dt>
              <dd>
                {student.absent
                  ? "Absent"
                  : student.marks == null
                    ? "No mark"
                    : `${student.marks} / ${marks.maxMarks}`}
                {failed ? " · below pass" : ""}
              </dd>
            </div>
          );
        })}
      </dl>
    </>
  );
}

const DECIDED_NOTICES_SHOWN = 5;
const REQUESTS_PER_PAGE = 10;
/** A longer title (often a whole typed reason) moves under a short heading. */
const LONG_TITLE = 90;

function requestTitle(item: ApprovalInboxItem): string {
  const title = item.subjectDisplay || readable(item.processCode || item.subjectType);
  // A check-in review has no name in its title, so the date tells one from another.
  return item.processCode === "STAFF_ATTENDANCE_REVIEW" ? `${title} · ${formatDay(item.requestedAt)}` : title;
}

/** Newest first: notices that were approved (published) or rejected. */
function recentlyDecided(notices: NoticeItem[]): NoticeItem[] {
  const when = (notice: NoticeItem) => (notice.status === "REJECTED" ? notice.rejected_at : notice.published_at) ?? "";
  return notices
    .filter((notice) => notice.status === "PUBLISHED" || notice.status === "REJECTED")
    .sort((a, b) => when(b).localeCompare(when(a)))
    .slice(0, DECIDED_NOTICES_SHOWN);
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
  const [openingPaper, setOpeningPaper] = useState(false);
  const [shown, setShown] = useState(REQUESTS_PER_PAGE);
  // On a phone the list and the open request take turns, so the buttons are not far below the list.
  const narrow = useMediaQuery("(max-width: 900px)");
  const [detailOpen, setDetailOpen] = useState(false);
  // A notification links here with ?request=<id>, and &view=mine when it is about the reader's own request.
  const [params, setParams] = useSearchParams();
  const linkedId = params.get("request") ?? "";
  const linkedView = params.get("view") === "mine" ? "mine" : "waiting";
  const { key: locationKey, pathname } = useLocation();
  // The same screen opened from the "My requests" menu entry, for people without an Approvals page.
  const ownRequestsPage = pathname === "/my-requests";
  // Changes on every click of such a link, also when the same one is clicked again.
  const linkKey = linkedId ? locationKey : "";
  const [view, setView] = useState<"waiting" | "mine">(linkedView);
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
  const [waitingNotices, setWaitingNotices] = useState<NoticeItem[]>([]);
  const [decidedNotices, setDecidedNotices] = useState<NoticeItem[]>([]);
  const noticesWaiting = waitingNotices.length;
  useEffect(() => {
    if (!tenantId || !activeInstitutionId || !canApproveNotices) {
      setWaitingNotices([]);
      setDecidedNotices([]);
      return;
    }
    let active = true;
    campusOperationsApi
      .notices(tenantId, activeInstitutionId)
      .then((notices) => {
        if (!active) return;
        setDecidedNotices(recentlyDecided(notices));
        setWaitingNotices(
          notices.filter(
            (notice) =>
              notice.status === "PENDING_APPROVAL" &&
              notice.created_by !== currentUserId &&
              notice.can_approve !== false,
          ),
        );
      })
      .catch(() => {
        if (active) {
          setWaitingNotices([]);
          setDecidedNotices([]);
        }
      });
    return () => {
      active = false;
    };
  }, [tenantId, activeInstitutionId, canApproveNotices, currentUserId]);

  const loadInbox = useCallback(
    async (preferredId?: string, quiet = false) => {
      if (!tenantId) {
        setItems([]);
        setLoading(false);
        setError(
          "Your signed-in account has no institution context. Sign out and sign in again; contact platform support if this continues.",
        );
        return;
      }
      if (!quiet) setLoading(true);
      setError("");
      try {
        const nextItems =
          view === "mine"
            ? await approvalDelegationService.listMyRequests(tenantId)
            : await approvalDelegationService.listInbox(tenantId);
        setItems(nextItems);
        // BC-5: the open request is read again with the list, so both always show the same status.
        setDetailVersion((value) => value + 1);
        setSelectedId((current) => {
          const target = preferredId || current || linkedId;
          // Never open another request in place of the one that was asked for.
          if (!current && linkedId && !nextItems.some((item) => item.approvalRequestId === target)) return "";
          return nextItems.some((item) => item.approvalRequestId === target)
            ? target
            : (nextItems[0]?.approvalRequestId ?? "");
        });
      } catch {
        if (quiet) return;
        setError(
          "The approval inbox could not be loaded. Check your connection and retry; contact your institution administrator if the problem continues.",
        );
      } finally {
        setLoading(false);
      }
    },
    [tenantId, view, linkedId],
  );

  useEffect(() => {
    if (!linkKey) return;
    setSearch("");
    setSelectedId("");
    setView(linkedView);
    setDetailOpen(true);
  }, [linkKey, linkedView]);

  useEffect(() => {
    void loadInbox();
  }, [loadInbox, linkKey]);

  // BC-5: coming back to this browser tab shows what was decided meanwhile. Not while a remark is typed or a
  // decision is being sent.
  const mayRefresh = !remark.trim() && !busy;
  useEffect(() => {
    const refresh = () => {
      if (document.visibilityState === "visible" && mayRefresh) void loadInbox(undefined, true);
    };
    document.addEventListener("visibilitychange", refresh);
    return () => document.removeEventListener("visibilitychange", refresh);
  }, [loadInbox, mayRefresh]);

  useEffect(() => {
    setRemark("");
  }, [selectedId]);

  const shownId = useRef("");
  useEffect(() => {
    let active = true;
    if (!tenantId || !selectedId) {
      shownId.current = "";
      setRequest(null);
      return () => {
        active = false;
      };
    }
    // Reading the same request again keeps it on screen instead of flashing the loading view.
    if (shownId.current !== selectedId) setDetailLoading(true);
    setDecisionError("");
    approvalDelegationService
      .getApprovalRequest(tenantId, selectedId)
      .then((result) => {
        if (!active) return;
        shownId.current = selectedId;
        setRequest(result);
      })
      .catch(() => {
        if (!active) return;
        shownId.current = "";
        setRequest(null);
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
      setDetailOpen(false);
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
      await loadInbox();
    } catch {
      setDecisionError(
        "The request could not be cancelled because an approver may already have acted on it. Refresh to see its current status.",
      );
    }
  };
  /** A plain link carries no sign-in, so the server refuses it; the shared client does. */
  const openPaper = async (fileId?: string | null) => {
    if (!tenantId || !fileId) return;
    setOpeningPaper(true);
    try {
      await leaveService.downloadPaper(tenantId, fileId, "supporting-document");
    } catch (cause) {
      toast.error(cause, { title: "The document could not be opened" });
    } finally {
      setOpeningPaper(false);
    }
  };
  const canCancel =
    view === "mine" &&
    request?.status === "PENDING" &&
    request.steps.every((step) => step.decision === "PENDING");

  const isFeeRequest = request?.subject.type === "FEE_STRUCTURE";
  const fees = isFeeRequest ? request?.subject.feeStructure : null;
  const feesMissing = isFeeRequest && !fees;
  const timetable = request?.subject.type === "EXAM_CYCLE" ? request.subject.examTimetable : null;
  const marks =
    request?.subject.type === "EXAM_PAPER_SUBMISSION" ? request.subject.examMarks : null;
  const examMissing =
    (request?.subject.type === "EXAM_CYCLE" && !timetable) ||
    (request?.subject.type === "EXAM_PAPER_SUBMISSION" && !marks);

  const showList = !narrow || !detailOpen || !selectedId;
  const showDetail = !narrow || !showList;

  return (
    <div className="app-page app-approval-page">
      <PageHeader
        title={ownRequestsPage ? "My requests" : "Approval inbox"}
        description={
          ownRequestsPage
            ? "See the requests you raised and where each one is now. You can cancel a request that is still waiting."
            : "See the requests that are waiting for your decision. Open a request to read its details and approval steps, then record your decision."
        }
      />
      <div className="app-filter-tabs" role="group" aria-label="Choose which requests to show">
        {([["waiting", "Waiting for me"], ["mine", "My requests"]] as const).map(([id, label]) => (
          <button
            key={id}
            type="button"
            className={`app-filter-tab${view === id ? " app-filter-tab--active" : ""}`}
            aria-pressed={view === id}
            onClick={() => { setSelectedId(""); setView(id); setDetailOpen(false); setShown(REQUESTS_PER_PAGE); if (linkedId) setParams({}, { replace: true }); }}
          >
            {label}
          </button>
        ))}
      </div>
      <div className="app-approval-summary">
        <div>
          <span className="app-eyebrow">{view === "mine" ? "Raised by you" : "Pending with you"}</span>
          <strong>{loading ? "…" : error ? "—" : items.length}</strong>
          <span>
            {view === "mine"
              ? "Requests you have raised"
              : "Current approval steps assigned to your account"}
          </span>
        </div>
        <Button
          type="button"
          variant="secondary"
          size="sm"
          onClick={() => void loadInbox()}
          disabled={loading || Boolean(busy)}
        >
          <Icon name="refresh" size={16} /> {ownRequestsPage ? "Refresh" : "Refresh inbox"}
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
      {linkedId && !loading && !error && !selectedId && !items.some((item) => item.approvalRequestId === linkedId) && (
        <Notice tone="info">
          {view === "mine"
            ? "The request from your notification is not in your list any more."
            : "The request from your notification is no longer waiting for you. It may already be decided or cancelled."}
        </Notice>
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
        {showList && <Panel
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
              onChange={(event) => { setSearch(event.target.value); setShown(REQUESTS_PER_PAGE); }}
              placeholder="Search by request details or role"
            />
          </div>
          {loading ? (
            <div role="status" aria-label="Loading approval requests">
              <SkeletonCard />
              <SkeletonCard />
            </div>
          ) : error && items.length === 0 ? null : filteredItems.length === 0 ? (
            <div className="app-approval-empty">
              <Icon name="check-circle" size={26} />
              <strong>
                {items.length > 0
                  ? "No matching requests"
                  : view === "mine"
                    ? "No requests yet"
                    : "You’re all caught up"}
              </strong>
              <span>
                {items.length > 0
                  ? "Try a different search term."
                  : view === "mine"
                    ? "You have not raised any requests. Requests you send for approval appear here."
                    : "There are no pending approval steps assigned to your active role."}
              </span>
            </div>
          ) : (
            <div className="app-approval-list">
              {filteredItems.slice(0, shown).map((item) => (
                <button
                  type="button"
                  key={item.approvalRequestId}
                  className={
                    item.approvalRequestId === selectedId
                      ? "app-approval-item approval-list-item is-selected"
                      : "app-approval-item approval-list-item"
                  }
                  aria-pressed={item.approvalRequestId === selectedId}
                  onClick={() => { setSelectedId(item.approvalRequestId); setDetailOpen(true); }}
                >
                  <span className="app-approval-item__top">
                    <strong>{requestTitle(item)}</strong>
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
                </button>
              ))}
              {filteredItems.length > shown && (
                <Button type="button" variant="secondary" size="sm" onClick={() => setShown((count) => count + REQUESTS_PER_PAGE)}>
                  Show more ({filteredItems.length - shown} left)
                </Button>
              )}
            </div>
          )}
        </Panel>}

        {showDetail && <Panel
          title="Request details"
          description="Review the approval chain before making a decision."
        >
          {narrow && (
            <Button type="button" variant="tertiary" size="sm" className="approval-back" onClick={() => setDetailOpen(false)}>
              Back to the list
            </Button>
          )}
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
                  <h2>
                    {(request.subject.display?.length ?? 0) > LONG_TITLE
                      ? readable(request.processCode)
                      : request.subject.display || readable(request.subject.type)}
                  </h2>
                </div>
                <StatusBadge status={request.status} />
              </div>
              {(request.subject.display?.length ?? 0) > LONG_TITLE && (
                <p className="approval-full-text">{request.subject.display}</p>
              )}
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
                {fees && (
                  <>
                    <div>
                      <dt>{fees.college ? "Program" : "Class"}</dt>
                      <dd>{fees.appliesTo || "Not recorded"}</dd>
                    </div>
                    <div>
                      <dt>Academic year</dt>
                      <dd>{fees.academicYear || "Not recorded"}</dd>
                    </div>
                  </>
                )}
                {marks && (
                  <>
                    <div>
                      <dt>Sent by</dt>
                      <dd>{marks.submittedBy || "Not recorded"}</dd>
                    </div>
                    <div>
                      <dt>Exam date</dt>
                      <dd>{formatDay(marks.examDate)}</dd>
                    </div>
                    <div>
                      <dt>Maximum / pass marks</dt>
                      <dd>
                        {marks.maxMarks} / {marks.passMarks}
                      </dd>
                    </div>
                  </>
                )}
              </dl>
              {fees && <FeeStructureCharges fees={fees} />}
              {timetable && <ExamTimetablePapers timetable={timetable} />}
              {marks && <ExamMarksList marks={marks} />}
              {examMissing && (
                <Notice tone="warning" inline>
                  The {request.subject.type === "EXAM_CYCLE" ? "exam papers" : "student marks"} could
                  not be loaded, so this request cannot be approved now. Refresh the inbox and try
                  again; contact your institution administrator if this continues.
                </Notice>
              )}
              {feesMissing && (
                <Notice tone="warning" inline>
                  The fee items and instalments could not be loaded, so this request cannot be
                  approved now. Refresh the inbox and try again; contact your institution
                  administrator if this continues.
                </Notice>
              )}
              {request.subject.type === "SCHOLARSHIP_AWARD_LIST" && (
                <p className="app-approval-muted">
                  <Link to={`/finance/scholarships?list=${request.subject.id}`}>Open the scholarship list</Link>{" "}
                  to see the students, the reasons and the amounts before you decide.
                </p>
              )}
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
                    <Button
                      size="sm"
                      variant="secondary"
                      busy={openingPaper}
                      onClick={() => void openPaper(request.subject.documentFileId)}
                    >
                      Download supporting document
                    </Button>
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
                  <div className="approval-actions">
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
                      disabled={Boolean(busy) || feesMissing || examMissing}
                      onClick={() => void decide("APPROVED")}
                    >
                      Approve
                    </Button>
                  </div>
                  <p className="app-approval-muted">
                    Your permission to decide this is checked again when you submit.
                  </p>
                </div>
              )}
              {canCancel && request?.subject.type === "LEAVE_REQUEST" && (
                <p className="app-approval-muted">
                  To cancel this leave, open <Link to="/self-service?tab=leaves">Self-service, Leave balances and history</Link>.
                </p>
              )}
              {canCancel && request?.subject.type !== "LEAVE_REQUEST" && (
                <div className="approval-actions">
                  <Button type="button" variant="danger" disabled={Boolean(busy)} onClick={() => void cancelRequest()}>
                    Cancel request
                  </Button>
                </div>
              )}
            </div>
          )}
        </Panel>}
      </div>
      {canApproveNotices && (waitingNotices.length > 0 || decidedNotices.length > 0) && (
        <Panel
          title="Notices"
          description="Notices waiting for you, and the ones approved or rejected most recently. Open the Notices page to read or approve one."
          action={
            <Link className="app-link" to="/notices">
              Go to Notices
            </Link>
          }
        >
          <DataTable headers={["Notice", "Audience", "Status", "Date"]} ariaLabel="Notices" pagination={false}>
            {[...waitingNotices, ...decidedNotices].map((notice) => (
              <tr key={notice.notice_id}>
                <td>
                  <Link className="app-link" to="/notices">
                    {notice.title}
                  </Link>
                  {notice.status === "REJECTED" && notice.rejected_reason && (
                    <p className="app-hint">Reason: {notice.rejected_reason}</p>
                  )}
                </td>
                <td>{notice.audience_label || readable(notice.audience_kind ?? "")}</td>
                <td>
                  <StatusBadge status={notice.status} />
                </td>
                <td>
                  {notice.status === "PENDING_APPROVAL"
                    ? "Waiting for you"
                    : formatDay(notice.status === "REJECTED" ? notice.rejected_at : notice.published_at)}
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
      {dialog}
    </div>
  );
}
