import { useCallback, useEffect, useState } from "react";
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
import { feedback, useInstitutions } from "../../../hooks";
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
    setItems([]);
    try {
      setItems(await campusOperationsApi.notices(tenant, effectiveInstitution));
    } catch {
      setError("We could not load the notices. Check your connection and institution access, then try again.");
    } finally {
      setLoading(false);
    }
  }, [tenant, effectiveInstitution, canView]);

  useEffect(() => {
    void load();
  }, [load]);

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
    setBusy(true); setError(""); setSuccessMsg("");
    try { const draft = await campusOperationsApi.saveNoticeDraft(tenant, payload()); const result = await campusOperationsApi.publishNoticeDraft(tenant, effectiveInstitution, draft.noticeId); resetForm(); setSuccessMsg(result.status === "PENDING_APPROVAL" ? "The notice was submitted for approval. It will go out once another person with notice-publishing access (not you) approves it under “Waiting for approval”." : "The notice was published to its selected audience."); await load(); }
    // PDF-SA-4: load() clears the error banner on entry, so set the message AFTER reloading, or the failure would flash and vanish.
    catch (err) { const msg = feedback.formError(err, "The notice could not be published. It may still be saved as a draft. Check the audience, then try again."); await load(); setError(msg); }
    finally { setBusy(false); }
  };
  const approve = async (notice: NoticeType, reasonText: string) => {
    if (!tenant || !effectiveInstitution) return;
    const reason = reasonText; if (!reason?.trim()) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { await campusOperationsApi.approveNotice(tenant, effectiveInstitution, notice.notice_id, reason.trim()); setSuccessMsg("The notice was approved and published to its selected audience."); await load(); }
    catch (err) { setError(feedback.formError(err, "The notice could not be approved. The person who prepared it cannot approve it, so ask another approver.")); }
    finally { setBusy(false); }
  };
  const publishSavedDraft = async (notice: NoticeType) => {
    if (!tenant || !effectiveInstitution) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { const result = await campusOperationsApi.publishNoticeDraft(tenant, effectiveInstitution, notice.notice_id); setSuccessMsg(result.status === "PENDING_APPROVAL" ? "The draft was submitted for approval." : "The draft was published."); await load(); }
    catch (err) { setError(feedback.formError(err, "The draft could not be published. Check its status and your access, then try again.")); }
    finally { setBusy(false); }
  };

  const count = (status: string) => items.filter((notice) => notice.status === status).length;
  const visible = items
    .filter((notice) => filter === "all" || notice.status === ({ published: "PUBLISHED", draft: "DRAFT", pending: "PENDING_APPROVAL" } as Record<string, string>)[filter])
    .filter((notice) => !query.trim() || `${notice.title} ${notice.body}`.toLowerCase().includes(query.trim().toLowerCase()));
  const waitingForMe = canPublish ? items.filter((notice) => notice.status === "PENDING_APPROVAL" && notice.created_by !== currentUserId && notice.can_approve !== false) : [];
  const statusTone = (status: string) => status === "PUBLISHED" ? "success" : status === "PENDING_APPROVAL" ? "warning" : "neutral";
  const statusText = (status: string) => status === "PENDING_APPROVAL" ? "Waiting for approval" : status === "DRAFT" ? "Draft" : status === "PUBLISHED" ? "Published" : status.replaceAll("_", " ").toLowerCase().replace(/^./, (c) => c.toUpperCase());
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
      {error && <Notice tone="danger">{error}</Notice>}
      {successMsg && <Notice tone="success">{successMsg}</Notice>}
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
          ]} />
          <div className="notice-toolbar">
            <SearchBox label="Search" value={query} onChange={setQuery} placeholder="Search by title or message" />
          </div>

          {loading ? (
            <div className="notice-loading" role="status" aria-label="Loading notices">
              {[0, 1, 2].map((n) => <SkeletonCard key={n}><SkeletonText height="1.25rem" width="40%" /><SkeletonText lines={2} height="0.875rem" /></SkeletonCard>)}
            </div>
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
                  <li key={notice.notice_id} className={"notice-card" + (notice.is_urgent ? " notice-card--urgent" : "")}>
                    <header className="notice-card__header">
                      <h3 className="notice-card__title">{notice.title}</h3>
                      <span className="notice-card__badges">
                        {notice.is_urgent && <Badge tone="danger">Urgent</Badge>}
                        <Badge tone={statusTone(notice.status)}>{statusText(notice.status)}</Badge>
                      </span>
                    </header>
                    {notice.published_at && <p className="notice-card__meta">Published {new Date(notice.published_at).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" })}</p>}
                    <p className={"notice-card__body" + (long && !open ? " notice-card__body--clamped" : "")}>{notice.body}</p>
                    {long && <Button size="sm" variant="tertiary" onClick={() => toggle(notice.notice_id)} aria-expanded={open}>{open ? "Show less" : "Show more"}</Button>}
                    <footer className="notice-card__footer">
                      {notice.status === "PUBLISHED" && <span className="notice-card__meta">Read by {notice.read_receipt_count}</span>}
                      <span className="notice-card__actions">
                        {notice.status === "DRAFT" && notice.created_by === currentUserId && canWrite && <Button size="sm" onClick={() => void publishSavedDraft(notice)} busy={busy}>{submitOnly ? "Send for approval" : "Publish draft"}</Button>}
                        {notice.status === "PENDING_APPROVAL" && notice.created_by !== currentUserId && canPublish && notice.can_approve !== false && <Button size="sm" onClick={() => { setApproveReason(""); setApproving(notice); }} busy={busy}>Approve and publish</Button>}
                        {notice.status === "PENDING_APPROVAL" && notice.created_by === currentUserId && <span className="notice-card__meta">Waiting for approval. Another person who can publish notices here (for example the Principal or another admin) must approve it. You cannot approve your own notice.</span>}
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
                options={audienceOptions.map((option) => ({ value: option.value, label: option.label }))} />}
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
    </div>
  );
}
