import { useCallback, useEffect, useRef, useState } from "react";
import { useLocation, useSearchParams } from "react-router-dom";
import {
  Form,
  PageHeader,
  Button,
  EmptyState,
  TextField,
  TextAreaField,
  SelectField,
  CheckboxField,
  Notice,
  ErrorState,
  SkeletonCard,
  SkeletonText,
  Badge,
  Modal,
  SearchBox,
  Tabs,
} from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { feedback, useConfirm, useInstitutions } from "../../../hooks";
import { campusOperationsApi, type Notice as NoticeType } from "../api/campusOperationsApi";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { RoleChecklist } from "../../institution-admin/components/RoleChecklist";

export default function NoticeBulletinPage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const currentUserId = useAppSelector((s) => s.auth.user?.id ?? "");
  const activeInstitution = useActiveInstitutionId();
  const actions = useAppSelector(
    (s) => s.tenantPermissions.current?.allowedActions ?? []
  );
  const canPublish = [
    "NOTICE_PUBLISH_INSTITUTION",
    "NOTICE_PUBLISH_CLASS_DEPT",
    "NOTICE_PUBLISH_UNIVERSITY",
  ].some((action) => actions.includes(action));
  // NOTICE_SUBMIT without a publish action (e.g. a standalone school's School Admin, decision TPA-16):
  // they write notices, and every one waits for the Principal's approval. The server enforces this.
  const submitOnly = !canPublish && actions.includes("NOTICE_SUBMIT");
  // A class/department publisher (a teacher) may publish to a class or department directly; a whole-institution notice waits for the Principal.
  const classOnlyPublisher = !submitOnly && actions.includes("NOTICE_PUBLISH_CLASS_DEPT") && !actions.some((a) => a === "NOTICE_PUBLISH_INSTITUTION" || a === "NOTICE_PUBLISH_UNIVERSITY" || a === "NOTICE_PUBLISH");
  const canWrite = canPublish || submitOnly;
  const canPublishUrgent = actions.includes("NOTICE_EMERGENCY");
  const canView = actions.includes("SELF_SERVICE_VIEW") || canWrite || canPublishUrgent;

  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenant);
  const [selectedInstitution, setSelectedInstitution] = useState(activeInstitution);
  const [items, setItems] = useState<NoticeType[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [error, setError] = useState("");
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [targetRoleCodes, setTargetRoleCodes] = useState<string[]>([]);
  const [targetKind] = useState<"ROLE" | "INSTITUTION">("ROLE");
  const [audienceKind, setAudienceKind] = useState("INSTITUTION");
  const [audienceId, setAudienceId] = useState("");
  const [audienceOptions, setAudienceOptions] = useState<Array<{ value: string; label: string }>>([]);
  const [expiresAt, setExpiresAt] = useState("");
  const [approvalRequired, setApprovalRequired] = useState(false);
  const [urgent, setUrgent] = useState(false);
  const [requiresAcknowledgment, setRequiresAcknowledgment] = useState(false);
  const [busy, setBusy] = useState(false);
  const [successMsg, setSuccessMsg] = useState("");
  const [composeOpen, setComposeOpen] = useState(false);
  const [filter, setFilter] = useState("all");
  const [query, setQuery] = useState("");
  const [expanded, setExpanded] = useState<Set<string>>(new Set());
  const [approving, setApproving] = useState<NoticeType | null>(null);
  const [approveReason, setApproveReason] = useState("");
  // TC-23: the approver may reject a waiting notice (final, with a reason); the author may withdraw it back to drafts.
  const [rejecting, setRejecting] = useState<NoticeType | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  // FN-45: the author may correct or discard a draft.
  const [editing, setEditing] = useState<NoticeType | null>(null);
  const [editTitle, setEditTitle] = useState("");
  const [editBody, setEditBody] = useState("");
  const [editAck, setEditAck] = useState(false);
  const { confirm, dialog } = useConfirm();
  // A notification links here with ?notice=<id>: open that notice and move to it.
  const linkedNoticeId = useSearchParams()[0].get("notice") ?? "";
  const { key: locationKey } = useLocation();
  const linkedCard = useRef<HTMLLIElement>(null);

  // Until the person picks one: their own institution, else the first one in the list.
  const effectiveInstitution = selectedInstitution || activeInstitution || institutions[0]?.institutionId || "";
  const isCollege = institutions.find((item) => item.institutionId === effectiveInstitution)?.institutionType === "COLLEGE";
  const noticeAudienceOptions = [
    { value: "INSTITUTION", label: "Whole institution" },
    ...(!isCollege ? [{ value: "CLASS", label: "A class" }, { value: "SECTION", label: "A section" }] : []),
    { value: "DEPARTMENT", label: "A department" },
    ...(isCollege ? [{ value: "PROGRAM", label: "A program" }, { value: "SEMESTER", label: "A semester" }] : []),
    { value: "STAFF", label: "Staff only" }, { value: "PARENTS", label: "Parents only" },
  ];
  useEffect(() => {
    if (isCollege && ["CLASS", "SECTION"].includes(audienceKind)) setAudienceKind("INSTITUTION");
    if (!isCollege && ["PROGRAM", "SEMESTER"].includes(audienceKind)) setAudienceKind("INSTITUTION");
  }, [isCollege, audienceKind]);

  const load = useCallback(async () => {
    if (!tenant || !effectiveInstitution || !canView) {
      setLoading(false);
      setItems([]);
      return;
    }
    setLoading(true);
    setError("");
    setLoadFailed(false);
    setItems([]);
    try {
      setItems(await campusOperationsApi.notices(tenant, effectiveInstitution));
    } catch {
      setLoadFailed(true);
      setError("We could not load the notices. Check your connection and institution access, then try again.");
    } finally {
      setLoading(false);
    }
  }, [tenant, effectiveInstitution, canView]);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    if (!linkedNoticeId) return;
    setFilter("all");
    setQuery("");
    setExpanded((old) => new Set(old).add(linkedNoticeId));
  }, [linkedNoticeId, locationKey]);
  const linkedNoticeListed = items.some((notice) => notice.notice_id === linkedNoticeId);
  useEffect(() => {
    if (!linkedNoticeListed) return;
    linkedCard.current?.scrollIntoView?.({ block: "center" });
    linkedCard.current?.focus({ preventScroll: true });
  }, [linkedNoticeListed, linkedNoticeId, locationKey]);

  useEffect(() => {
    if (!tenant || !effectiveInstitution || !["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind)) { setAudienceOptions([]); setAudienceId(""); return; }
    campusOperationsApi.noticeAudiences(tenant, effectiveInstitution, audienceKind).then((options) => { setAudienceOptions(options); setAudienceId(""); })
      .catch(() => { setAudienceOptions([]); setAudienceId(""); setError("We could not load the audience choices. Close this window and try again, or contact your Admin."); });
  }, [tenant, effectiveInstitution, audienceKind]);

  const payload = () => ({
    institutionId: effectiveInstitution, title: title.trim(), body: body.trim(),
    targetRoles: targetRoleCodes, targetKind: "ROLE", targetId: null,
    audienceKind, audienceId: ["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind) ? audienceId : null,
    expiresAt: expiresAt || null, approvalRequired: approvalRequired || submitOnly, urgent, requiresAcknowledgment,
  });
  const resetForm = () => { setComposeOpen(false); setTitle(""); setBody(""); setTargetRoleCodes([]); setAudienceKind("INSTITUTION"); setAudienceId(""); setExpiresAt(""); setApprovalRequired(false); setUrgent(false); setRequiresAcknowledgment(false); };
  const saveDraft = async () => {
    if (!tenant || !effectiveInstitution || !title.trim() || !body.trim()) { setError("Add a title and message before saving the draft."); return; }
    if (["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind) && !audienceId) { setError("Choose the target audience before saving."); return; }
    setBusy(true); setError(""); setSuccessMsg("");
    try { await campusOperationsApi.saveNoticeDraft(tenant, payload()); resetForm(); setSuccessMsg("Draft saved. It is not visible to recipients until published."); await load(); }
    catch (err) { setError(feedback.formError(err, "The draft could not be saved. Check the audience and your institution access, then try again.")); }
    finally { setBusy(false); }
  };
  const publish = async () => {
    if (!tenant || !effectiveInstitution || !title.trim() || !body.trim()) { setError("Add a title and message before publishing."); return; }
    if (["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind) && !audienceId) { setError("Choose the target audience before publishing."); return; }
    const needsApproval = submitOnly || approvalRequired || (classOnlyPublisher && !["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind));
    if (!needsApproval && !(await confirmPublish(title.trim(), noticeAudienceOptions.find((option) => option.value === audienceKind)?.label ?? ""))) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { const draft = await campusOperationsApi.saveNoticeDraft(tenant, payload()); const result = await campusOperationsApi.publishNoticeDraft(tenant, effectiveInstitution, draft.noticeId); resetForm(); setSuccessMsg(result.status === "PENDING_APPROVAL" ? "The notice was submitted for approval. It will go out once another person with notice-publishing access (not you) approves it under “Waiting for approval”." : "The notice was published to its selected audience."); await load(); }
    // PDF-SA-4: load() clears the error banner on entry, so set the message AFTER reloading, or the failure would flash and vanish.
    catch (err) { const msg = feedback.formError(err, "The notice could not be published. It may still be saved as a draft. Check the audience, then try again."); await load(); setError(msg); }
    finally { setBusy(false); }
  };
  /** Publishing goes out at once and cannot be taken back, so it is confirmed first. */
  const confirmPublish = (noticeTitle: string, audience: string) => confirm({
    title: "Publish this notice now?",
    message: `"${noticeTitle}" goes to its audience (${audience}) straight away.`,
    confirmLabel: "Publish now",
    confirmTone: "primary",
  });
  const approve = async (notice: NoticeType, reasonText: string) => {
    if (!tenant || !effectiveInstitution) return;
    const reason = reasonText; if (!reason?.trim()) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { await campusOperationsApi.approveNotice(tenant, effectiveInstitution, notice.notice_id, reason.trim()); setSuccessMsg("The notice was approved and published to its selected audience."); await load(); }
    catch (err) { setError(feedback.formError(err, "The notice could not be approved. The person who prepared it cannot approve it, so ask another approver.")); }
    finally { setBusy(false); }
  };
  const reject = async (notice: NoticeType, reasonText: string) => {
    if (!tenant || !effectiveInstitution || !reasonText.trim()) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { await campusOperationsApi.rejectNotice(tenant, effectiveInstitution, notice.notice_id, reasonText.trim()); setSuccessMsg("The notice was rejected. It will not be published, and the author can see your reason."); await load(); }
    catch (err) { const msg = feedback.formError(err, "The notice could not be rejected. Refresh the page and try again."); await load(); setError(msg); }
    finally { setBusy(false); }
  };
  const withdraw = async (notice: NoticeType) => {
    if (!tenant || !effectiveInstitution) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { await campusOperationsApi.withdrawNotice(tenant, effectiveInstitution, notice.notice_id); setSuccessMsg("The notice was withdrawn and is back in your drafts. Send it for approval again when it is ready."); setFilter("draft"); await load(); }
    catch (err) { const msg = feedback.formError(err, "The notice could not be withdrawn. It may already have been approved or rejected. Refresh the page."); await load(); setError(msg); }
    finally { setBusy(false); }
  };
  const openEdit = (notice: NoticeType) => {
    setEditTitle(notice.title); setEditBody(notice.body); setEditAck(notice.requires_acknowledgment); setEditing(notice);
  };
  const saveEdit = async () => {
    if (!tenant || !effectiveInstitution || !editing || !editTitle.trim() || !editBody.trim()) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try {
      await campusOperationsApi.updateNoticeDraft(tenant, effectiveInstitution, editing.notice_id, { title: editTitle.trim(), body: editBody.trim(), requiresAcknowledgment: editAck });
      setEditing(null); setSuccessMsg("The draft was saved."); await load();
    } catch (err) { setError(feedback.formError(err, "The draft could not be saved. Refresh the page and try again.")); }
    finally { setBusy(false); }
  };
  const discard = async (notice: NoticeType) => {
    if (!tenant || !effectiveInstitution) return;
    const ok = await confirm({
      title: `Discard the draft "${notice.title}"?`,
      message: "It will no longer appear in your drafts. It is kept in the records and is not deleted.",
      confirmLabel: "Discard draft",
    });
    if (!ok) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { await campusOperationsApi.discardNoticeDraft(tenant, effectiveInstitution, notice.notice_id); setSuccessMsg("The draft was discarded."); await load(); }
    catch (err) { const msg = feedback.formError(err, "The draft could not be discarded. Refresh the page and try again."); await load(); setError(msg); }
    finally { setBusy(false); }
  };
  const publishSavedDraft = async (notice: NoticeType) => {
    if (!tenant || !effectiveInstitution) return;
    if (!draftNeedsApproval(notice) && !(await confirmPublish(notice.title, audienceText(notice)))) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { const result = await campusOperationsApi.publishNoticeDraft(tenant, effectiveInstitution, notice.notice_id); setSuccessMsg(result.status === "PENDING_APPROVAL" ? "The draft was submitted for approval." : "The draft was published."); await load(); }
    catch (err) { setError(feedback.formError(err, "The draft could not be published. Check its status and your access, then try again.")); }
    finally { setBusy(false); }
  };

  const count = (status: string) => items.filter((notice) => notice.status === status).length;
  const visible = items
    .filter((notice) => filter === "all" || notice.status === ({ published: "PUBLISHED", draft: "DRAFT", pending: "PENDING_APPROVAL", rejected: "REJECTED" } as Record<string, string>)[filter])
    .filter((notice) => !query.trim() || `${notice.title} ${notice.body}`.toLowerCase().includes(query.trim().toLowerCase()));
  const waitingForMe = canPublish ? items.filter((notice) => notice.status === "PENDING_APPROVAL" && notice.created_by !== currentUserId && notice.can_approve !== false) : [];
  const statusTone = (status: string) => status === "PUBLISHED" ? "success" : status === "PENDING_APPROVAL" ? "warning" : status === "REJECTED" ? "danger" : "neutral";
  // CT-23: the button says what will really happen to this draft.
  const draftNeedsApproval = (notice: NoticeType) =>
    submitOnly || Boolean(notice.approval_required) || (classOnlyPublisher && !["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(notice.audience_kind));
  // FN-48: who the notice goes to, on every card and for the approver.
  const audienceText = (notice: NoticeType) => {
    const kind = noticeAudienceOptions.find((option) => option.value === notice.audience_kind)?.label
      ?? (notice.audience_kind === "PROGRAM" ? "A program" : notice.audience_kind === "SEMESTER" ? "A semester" : notice.audience_kind);
    if (!notice.audience_label) return kind;
    const short = kind.replace(/^A /, "");
    return `${short.charAt(0).toUpperCase()}${short.slice(1)} – ${notice.audience_label}`;
  };
  const statusText = (status: string) => status === "PENDING_APPROVAL" ? "Waiting for approval" : status === "DRAFT" ? "Draft" : status === "PUBLISHED" ? "Published" : status === "REJECTED" ? "Rejected" : status.replaceAll("_", " ").toLowerCase().replace(/^./, (c) => c.toUpperCase());
  const toggle = (id: string) => setExpanded((old) => { const next = new Set(old); if (next.has(id)) next.delete(id); else next.add(id); return next; });

  return (
    <div className="app-page">
      <PageHeader
        title="Notices"
        description={isCollege ? "Notices and circulars for the whole institution, a Program or Semester, a Department, staff or parents. Some need a second person's approval or a read acknowledgment." : "Notices and circulars for the whole school, a Class or Section, a department, staff or parents. Some need a second person's approval or a read acknowledgment."}
        actions={
          <>
            {institutions.length > 1 && (
              <SelectField id="notice-inst-select" label="Institution" value={effectiveInstitution}
                onChange={(e) => setSelectedInstitution(e.target.value)}
                options={institutions.map((i) => ({ value: i.institutionId, label: i.institutionName }))} />
            )}
            <Button variant="tertiary" size="sm" onClick={() => void load()} disabled={loading || !effectiveInstitution}>Refresh notices</Button>
            {canWrite && <Button onClick={() => { setError(""); setComposeOpen(true); }} disabled={!effectiveInstitution}>New notice</Button>}
          </>
        }
      />

      {!canView && <Notice tone="warning">You do not have permission to view notices for this institution. Ask your Admin to grant notice or self-service access.</Notice>}
      {Boolean(institutionsError) && (
        <ErrorState title="Institutions did not load" message="We could not load your institutions. Check your connection and try again."
          action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
      )}
      {error && !loadFailed && <Notice tone="danger">{error}</Notice>}
      {successMsg && <Notice tone="success">{successMsg}</Notice>}
      {linkedNoticeId && !linkedNoticeListed && !loading && !loadFailed && canView && effectiveInstitution && (
        <Notice tone="info">
          The notice from your notification is not in this list.{institutions.length > 1 ? " It may belong to another institution: choose it at the top." : " It may have expired or been withdrawn."}
        </Notice>
      )}
      {waitingForMe.length > 0 && (
        <Notice tone="warning">
          {waitingForMe.length === 1 ? "1 notice is" : `${waitingForMe.length} notices are`} waiting for your approval.
          {" "}<Button size="sm" variant="secondary" onClick={() => setFilter("pending")}>Show them</Button>
        </Notice>
      )}

      {canView && (
        <>
          <Tabs ariaLabel="Filter notices" activeId={filter} onChange={setFilter} items={[
            { id: "all", label: "All", count: items.length },
            { id: "published", label: "Published", count: count("PUBLISHED") },
            ...(canWrite ? [{ id: "draft", label: "Drafts", count: count("DRAFT") }, { id: "pending", label: "Waiting for approval", count: count("PENDING_APPROVAL") }] : []),
            ...(canWrite && count("REJECTED") > 0 ? [{ id: "rejected", label: "Rejected", count: count("REJECTED") }] : []),
          ]} />
          <div className="notice-toolbar">
            <SearchBox label="Search" value={query} onChange={setQuery} placeholder="Search by title or message" />
          </div>

          {loading ? (
            <div className="notice-loading" role="status" aria-label="Loading notices">
              {[0, 1, 2].map((n) => <SkeletonCard key={n}><SkeletonText height="1.25rem" width="40%" /><SkeletonText lines={2} height="0.875rem" /></SkeletonCard>)}
            </div>
          ) : loadFailed && items.length === 0 ? (
            <ErrorState title="Notices did not load" message="We could not load the notices. Check your connection and try again."
              action={<Button variant="secondary" size="sm" onClick={() => void load()}>Retry</Button>} />
          ) : visible.length === 0 ? (
            <EmptyState
              title={items.length === 0 ? "No notices yet" : "No notices match"}
              description={items.length === 0 ? (canWrite ? "Create the first notice with New notice." : "Published notices will appear here.") : "Clear the search or choose another tab."}
              icon="file-text"
              action={items.length === 0 && canWrite ? <Button onClick={() => { setError(""); setComposeOpen(true); }}>New notice</Button> : undefined}
            />
          ) : (
            <ul className="notice-list" aria-label="Notices and circulars">
              {visible.map((notice) => {
                const long = notice.body.length > 280 || notice.body.split("\n").length > 4;
                const open = expanded.has(notice.notice_id);
                return (
                  <li
                    key={notice.notice_id}
                    ref={notice.notice_id === linkedNoticeId ? linkedCard : undefined}
                    tabIndex={notice.notice_id === linkedNoticeId ? -1 : undefined}
                    className={"notice-card" + (notice.is_urgent ? " notice-card--urgent" : "") + (notice.notice_id === linkedNoticeId ? " notice-card--linked" : "")}
                  >
                    <header className="notice-card__header">
                      <h3 className="notice-card__title">{notice.title}</h3>
                      <span className="notice-card__badges">
                        {notice.is_urgent && <Badge tone="danger">Urgent</Badge>}
                        <Badge tone={statusTone(notice.status)}>{statusText(notice.status)}</Badge>
                      </span>
                    </header>
                    <p className="notice-card__meta">
                      {notice.published_at ? `Published ${new Date(notice.published_at).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" })} · ` : ""}Audience: {audienceText(notice)}
                    </p>
                    {notice.status === "REJECTED" && (
                      <Notice tone="danger" inline>
                        Rejected{notice.rejected_at ? ` on ${new Date(notice.rejected_at).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" })}` : ""}. Reason: {notice.rejected_reason || "no reason given"}. It will not be published. Write a new notice if it is still needed.
                      </Notice>
                    )}
                    <p className={"notice-card__body" + (long && !open ? " notice-card__body--clamped" : "")}>{notice.body}</p>
                    {long && <Button size="sm" variant="tertiary" onClick={() => toggle(notice.notice_id)} aria-expanded={open}>{open ? "Show less" : "Show more"}</Button>}
                    <footer className="notice-card__footer">
                      {notice.status === "PUBLISHED" && <span className="notice-card__meta">{notice.requires_acknowledgment ? `Acknowledged by ${notice.read_receipt_count}` : "No acknowledgement asked"}</span>}
                      <span className="notice-card__actions">
                        {notice.status === "DRAFT" && notice.created_by === currentUserId && canWrite && <Button size="sm" onClick={() => void publishSavedDraft(notice)} busy={busy}>{draftNeedsApproval(notice) ? "Send for approval" : "Publish draft"}</Button>}
                        {notice.status === "DRAFT" && notice.created_by === currentUserId && canWrite && <Button size="sm" variant="secondary" onClick={() => openEdit(notice)} disabled={busy}>Edit</Button>}
                        {notice.status === "DRAFT" && notice.created_by === currentUserId && canWrite && <Button size="sm" variant="tertiary" onClick={() => void discard(notice)} disabled={busy}>Discard</Button>}
                        {notice.status === "PENDING_APPROVAL" && notice.created_by !== currentUserId && canPublish && notice.can_approve !== false && <Button size="sm" onClick={() => { setApproveReason(""); setApproving(notice); }} busy={busy}>Approve and publish</Button>}
                        {notice.status === "PENDING_APPROVAL" && notice.created_by !== currentUserId && canPublish && notice.can_approve !== false && <Button size="sm" variant="danger" onClick={() => { setRejectReason(""); setRejecting(notice); }} disabled={busy}>Reject</Button>}
                        {notice.status === "PENDING_APPROVAL" && notice.created_by === currentUserId && <span className="notice-card__meta">Waiting for approval. Another person who can publish notices here (for example the Principal or another admin) must approve it. You cannot approve your own notice.</span>}
                        {notice.status === "PENDING_APPROVAL" && notice.created_by === currentUserId && <Button size="sm" variant="secondary" onClick={() => void withdraw(notice)} busy={busy}>Withdraw</Button>}
                        {notice.requires_acknowledgment && notice.status === "PUBLISHED" && !notice.acknowledged && (
                          <Button size="sm" variant="secondary" onClick={async () => {
                            try { await campusOperationsApi.acknowledge(tenant, effectiveInstitution, notice.notice_id); await load(); }
                            catch (err) { setError(feedback.formError(err, "We could not save your read confirmation. Check your connection and try again.")); }
                          }}>Acknowledge notice</Button>
                        )}
                        {notice.requires_acknowledgment && notice.status === "PUBLISHED" && notice.acknowledged && <Badge tone="success">Read acknowledgment recorded</Badge>}
                      </span>
                    </footer>
                  </li>
                );
              })}
            </ul>
          )}
        </>
      )}

      <Modal isOpen={composeOpen} onClose={() => { setError(""); setComposeOpen(false); }} size="lg" title="New notice or circular"
        description={submitOnly ? "Write the notice, then send it to the Principal. Nobody sees it until it is approved." : "Save a draft, publish it, or send it for a second person's approval."}>
        <Form className="app-form" onSubmit={(e) => { e.preventDefault(); void publish(); }}>
          {/* PDF-SA-4: show validation and submit errors inside the modal, not only on the page behind it. */}
          {error && <Notice tone="danger" inline>{error}</Notice>}
          <TextField id="notice-title" label="Title" value={title} onChange={(event) => setTitle(event.target.value)} maxLength={160} required
            placeholder="e.g. End-of-term examinations schedule announcement" />
          <TextAreaField id="notice-body" label="Message" value={body} onChange={(event) => setBody(event.target.value)} maxLength={4000} rows={5} required
            placeholder="Write the full notice here" />
          <div className="app-form-grid">
            <SelectField id="notice-audience-kind" label="Audience" value={audienceKind} onChange={(event) => setAudienceKind(event.target.value)} options={noticeAudienceOptions} />
            {["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind) &&
              <SelectField id="notice-audience-record" label="Choose audience" value={audienceId}
                onChange={(event) => setAudienceId(event.target.value)}
                options={[{ value: "", label: audienceOptions.length ? "Choose one" : "Nothing here you can write to" }, ...audienceOptions.map((option) => ({ value: option.value, label: option.label }))]} />}
            <TextField id="notice-expires-at" label="Expiry (optional)" type="datetime-local" value={expiresAt} onChange={(event) => setExpiresAt(event.target.value)} />
          </div>
          {targetKind === "ROLE" && <RoleChecklist idPrefix="notice-target" legend="Optional role filter" hideWhenUnavailable tenantId={tenant} value={targetRoleCodes} onChange={setTargetRoleCodes} />}
          <div className="notice-options">
            {submitOnly
              ? <p className="eds-field__hint">Your notices always go to the Principal (or another person who can publish notices here) for approval before anyone sees them.</p>
              : <CheckboxField id="notice-approval-required" label="Needs a second person's approval before it is published" checked={approvalRequired} onChange={(event) => setApprovalRequired(event.target.checked)} />}
            {approvalRequired && !submitOnly && <p className="eds-field__hint">The notice stays hidden from recipients. Another person with notice-publishing access in this institution, not you, must approve it. They will see it under “Waiting for approval”.</p>}
            <CheckboxField id="notice-ack" label="Ask readers to confirm they have read it" checked={requiresAcknowledgment} onChange={(event) => setRequiresAcknowledgment(event.target.checked)} />
            {canPublishUrgent && <CheckboxField id="notice-urgent" label="Urgent alert" checked={urgent} onChange={(event) => setUrgent(event.target.checked)} />}
          </div>
          <footer className="app-modal__footer">
            <Button type="button" variant="tertiary" onClick={() => { setError(""); setComposeOpen(false); }} disabled={busy}>Cancel</Button>
            <Button type="button" variant="secondary" disabled={busy || !title.trim() || !body.trim()} busy={busy} onClick={() => void saveDraft()}>Save draft</Button>
            <Button type="submit" disabled={busy || !title.trim() || !body.trim() || !effectiveInstitution} busy={busy}>{submitOnly ? "Send to Principal for approval" : approvalRequired || (classOnlyPublisher && !["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind)) ? "Send for approval" : "Publish notice"}</Button>
          </footer>
        </Form>
      </Modal>

      <Modal isOpen={Boolean(approving)} onClose={() => setApproving(null)} size="md" title="Approve this notice"
        description={approving ? `"${approving.title}" will be published to its audience straight away.` : undefined}>
        <Form className="app-form" onSubmit={(e) => { e.preventDefault(); if (approving && approveReason.trim()) { const target = approving; setApproving(null); void approve(target, approveReason); } }}>
          <TextAreaField id="notice-approve-reason" label="Reason for approving" rows={3} required value={approveReason} onChange={(event) => setApproveReason(event.target.value)} />
          <footer className="app-modal__footer">
            <Button type="button" variant="secondary" onClick={() => setApproving(null)}>Cancel</Button>
            <Button type="submit" disabled={!approveReason.trim()}>Approve and publish</Button>
          </footer>
        </Form>
      </Modal>
      <Modal isOpen={Boolean(rejecting)} onClose={() => setRejecting(null)} size="md" title="Reject this notice"
        description={rejecting ? `"${rejecting.title}" will not be published. This cannot be undone; the author sees your reason and can write a new notice.` : undefined}>
        <Form className="app-form" onSubmit={(e) => { e.preventDefault(); if (rejecting && rejectReason.trim()) { const target = rejecting; setRejecting(null); void reject(target, rejectReason); } }}>
          <TextAreaField id="notice-reject-reason" label="Reason for rejecting" hint="The author will see this reason." rows={3} required maxLength={1000} value={rejectReason} onChange={(event) => setRejectReason(event.target.value)} />
          <footer className="app-modal__footer">
            <Button type="button" variant="secondary" onClick={() => setRejecting(null)}>Cancel</Button>
            <Button type="submit" variant="danger" disabled={!rejectReason.trim()}>Reject notice</Button>
          </footer>
        </Form>
      </Modal>
      <Modal isOpen={Boolean(editing)} onClose={() => setEditing(null)} size="md" title="Edit draft"
        description="Change the title or the message. To change who receives it, discard this draft and write a new notice.">
        <Form className="app-form" onSubmit={(e) => { e.preventDefault(); void saveEdit(); }}>
          <TextField id="notice-edit-title" label="Title" required maxLength={160} value={editTitle} onChange={(event) => setEditTitle(event.target.value)} />
          <TextAreaField id="notice-edit-body" label="Message" rows={6} required maxLength={4000} value={editBody} onChange={(event) => setEditBody(event.target.value)} />
          <CheckboxField id="notice-edit-ack" label="Ask readers to confirm they have read it" checked={editAck} onChange={(event) => setEditAck(event.target.checked)} />
          <footer className="app-modal__footer">
            <Button type="button" variant="secondary" onClick={() => setEditing(null)}>Cancel</Button>
            <Button type="submit" disabled={busy || !editTitle.trim() || !editBody.trim()} busy={busy}>Save draft</Button>
          </footer>
        </Form>
      </Modal>
      {dialog}
    </div>
  );
}
