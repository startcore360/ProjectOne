import { useCallback, useEffect, useState } from "react";
import {
  PageHeader,
  Button,
  EmptyState,
  TextField,
  TextAreaField,
  SelectField,
  CheckboxField,
  Notice,
  Spinner,
  Panel,
  Badge,
} from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { campusOperationsApi, type Notice as NoticeType } from "../api/campusOperationsApi";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { RoleChecklist } from "../../institution-admin/components/RoleChecklist";
import {
  institutionService,
  type InstitutionItem,
} from "../../institution-admin/api/institutionService";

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
  const canPublishUrgent = actions.includes("NOTICE_EMERGENCY");
  const canView = actions.includes("SELF_SERVICE_VIEW") || canPublish || canPublishUrgent;

  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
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

  useEffect(() => {
    if (!tenant) return;
    void institutionService
      .listInstitutions(tenant)
      .then((res) => {
        const list = res?.items ?? [];
        setInstitutions(list);
        if (!selectedInstitution && list.length > 0) {
          setSelectedInstitution(activeInstitution || list[0].institutionId);
        }
      })
      .catch(() => {});
  }, [tenant, activeInstitution, selectedInstitution]);

  const effectiveInstitution = selectedInstitution || activeInstitution;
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
      setError("Notices could not be loaded. Check your institution access or connection, then contact your Admin if the problem continues.");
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
      .catch(() => { setAudienceOptions([]); setAudienceId(""); setError("Audience choices could not be loaded. Check institution access and contact your Admin."); });
  }, [tenant, effectiveInstitution, audienceKind]);

  const payload = () => ({
    institutionId: effectiveInstitution, title: title.trim(), body: body.trim(),
    targetRoles: targetRoleCodes, targetKind: "ROLE", targetId: null,
    audienceKind, audienceId: ["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind) ? audienceId : null,
    expiresAt: expiresAt || null, approvalRequired, urgent, requiresAcknowledgment,
  });
  const resetForm = () => { setTitle(""); setBody(""); setTargetRoleCodes([]); setAudienceKind("INSTITUTION"); setAudienceId(""); setExpiresAt(""); setApprovalRequired(false); setUrgent(false); setRequiresAcknowledgment(false); };
  const saveDraft = async () => {
    if (!tenant || !effectiveInstitution || !title.trim() || !body.trim()) { setError("Add a title and message before saving the draft."); return; }
    if (["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind) && !audienceId) { setError("Choose the target audience before saving."); return; }
    setBusy(true); setError(""); setSuccessMsg("");
    try { await campusOperationsApi.saveNoticeDraft(tenant, payload()); resetForm(); setSuccessMsg("Draft saved. It is not visible to recipients until published."); await load(); }
    catch { setError("The draft could not be saved. Check the audience and institution access, then contact your Admin."); }
    finally { setBusy(false); }
  };
  const publish = async () => {
    if (!tenant || !effectiveInstitution || !title.trim() || !body.trim()) { setError("Add a title and message before publishing."); return; }
    if (["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind) && !audienceId) { setError("Choose the target audience before publishing."); return; }
    setBusy(true); setError(""); setSuccessMsg("");
    try { const draft = await campusOperationsApi.saveNoticeDraft(tenant, payload()); const result = await campusOperationsApi.publishNoticeDraft(tenant, effectiveInstitution, draft.noticeId); resetForm(); setSuccessMsg(result.status === "PENDING_APPROVAL" ? "The notice was submitted for approval. A different authorised person must approve it before publication." : "The notice was published to its selected audience."); await load(); }
    catch { setError("The notice could not be published. It may remain a draft; check its audience and permissions, then contact your Admin."); await load(); }
    finally { setBusy(false); }
  };
  const approve = async (notice: NoticeType) => {
    if (!tenant || !effectiveInstitution) return;
    const reason = window.prompt("Reason for approving this notice"); if (!reason?.trim()) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { await campusOperationsApi.approveNotice(tenant, effectiveInstitution, notice.notice_id, reason.trim()); setSuccessMsg("The notice was approved and published to its selected audience. Review the read-receipt count as recipients acknowledge it; contact your Admin if it is not visible."); await load(); }
    catch { setError("The notice could not be approved. Its preparer cannot approve it; ask another authorised approver or contact your Admin."); }
    finally { setBusy(false); }
  };
  const publishSavedDraft = async (notice: NoticeType) => {
    if (!tenant || !effectiveInstitution) return;
    setBusy(true); setError(""); setSuccessMsg("");
    try { const result = await campusOperationsApi.publishNoticeDraft(tenant, effectiveInstitution, notice.notice_id); setSuccessMsg(result.status === "PENDING_APPROVAL" ? "The draft was submitted for approval." : "The draft was published."); await load(); }
    catch { setError("The draft could not be published. Check its status and your access, then contact your Admin."); }
    finally { setBusy(false); }
  };

  return (
    <main className="app-page">
      <PageHeader
        title="Notice Board & Circulars"
        description={isCollege ? "Publish notices for the whole institution, a Program or Semester, a Department, staff only or parents only. Some notices require independent approval or read acknowledgment." : "Publish notices for the whole institution, a Class or Section, a Department, staff only or parents only. Some notices require independent approval or read acknowledgment."}
        actions={
          <Button
            variant="secondary"
            size="sm"
            onClick={() => void load()}
            disabled={loading || !effectiveInstitution}
          >
            Refresh notices
          </Button>
        }
      />

      {institutions.length > 1 && (
        <Panel
          title="Institution Context"
          description="Select an institution to filter circulars and notices."
        >
          <div style={{ maxWidth: "420px" }}>
            <SelectField
              id="notice-inst-select"
              label="Selected Institution"
              value={effectiveInstitution}
              onChange={(e) => setSelectedInstitution(e.target.value)}
              options={institutions.map((i) => ({
                value: i.institutionId,
                label: i.institutionName,
              }))}
            />
          </div>
        </Panel>
      )}

      {!canView && <Notice tone="warning">You do not have permission to view notices for this institution. Ask your Admin to grant notice or self-service access.</Notice>}
      {error && <Notice tone="danger">{error}</Notice>}
      {successMsg && <Notice tone="success">{successMsg}</Notice>}

      {canPublish && (
        <Panel
          title="Create a notice or circular"
          description="Save a draft, publish it, or submit it for independent approval."
        >
          <form
            className="app-form"
            style={{ display: "flex", flexDirection: "column", gap: "var(--space-4)" }}
            onSubmit={(e) => {
              e.preventDefault();
              void publish();
            }}
          >
            <TextField
              id="notice-title"
              label="Title *"
              value={title}
              onChange={(event) => setTitle(event.target.value)}
              maxLength={160}
              required
              placeholder="e.g. End-of-term examinations schedule announcement"
            />
            <TextAreaField
              id="notice-body"
              label="Message *"
              value={body}
              onChange={(event) => setBody(event.target.value)}
              maxLength={4000}
              rows={4}
              required
              placeholder="Enter full notice text..."
            />
            <div className="app-form-grid">
              <SelectField id="notice-audience-kind" label="Audience" value={audienceKind}
                onChange={(event) => setAudienceKind(event.target.value)}
                options={noticeAudienceOptions} />
              {["CLASS", "SECTION", "DEPARTMENT", "PROGRAM", "SEMESTER"].includes(audienceKind) &&
                <SelectField id="notice-audience-record" label="Choose audience" value={audienceId}
                  onChange={(event) => setAudienceId(event.target.value)}
                  options={audienceOptions.map((option) => ({ value: option.value, label: option.label }))} />}
              {targetKind === "ROLE" && <RoleChecklist idPrefix="notice-target" legend="Optional role filter"
                tenantId={tenant} value={targetRoleCodes} onChange={setTargetRoleCodes} />}
            </div>
            <div className="app-form-grid">
              <TextField id="notice-expires-at" label="Expiry (optional)" type="datetime-local" value={expiresAt} onChange={(event) => setExpiresAt(event.target.value)} />
              <CheckboxField id="notice-approval-required" label="Require independent approval before publication" checked={approvalRequired} onChange={(event) => setApprovalRequired(event.target.checked)} />
            </div>
            <div
              style={{
                display: "flex",
                flexWrap: "wrap",
                gap: "var(--space-4)",
                margin: "var(--space-2) 0",
              }}
            >
              {canPublishUrgent && (
                <CheckboxField
                  id="notice-urgent"
                  label="Urgent alert"
                  checked={urgent}
                  onChange={(event) => setUrgent(event.target.checked)}
                />
              )}
              <CheckboxField
                id="notice-ack"
                label="Require read acknowledgment"
                checked={requiresAcknowledgment}
                onChange={(event) => setRequiresAcknowledgment(event.target.checked)}
              />
            </div>
            <div style={{ display: "flex", justifyContent: "flex-end" }}>
              <div className="flex flex-wrap justify-end gap-2">
                <Button type="button" variant="secondary" disabled={busy || !title.trim() || !body.trim()} busy={busy} onClick={() => void saveDraft()}>Save draft</Button>
                <Button type="submit" disabled={busy || !title.trim() || !body.trim() || !effectiveInstitution} busy={busy}>{approvalRequired ? "Submit for approval" : "Publish notice"}</Button>
              </div>
            </div>
          </form>
        </Panel>
      )}

      {canView && <Panel
        title="Notices and circulars"
        description="Published notices, saved drafts and pending approvals for this institution."
      >
        {loading ? (
          <div
            style={{
              display: "flex",
              justifyContent: "center",
              padding: "var(--space-6)",
            }}
          >
            <Spinner />
          </div>
        ) : items.length === 0 ? (
          <EmptyState
            title="No notices for this audience"
            description="Published notices, saved drafts and pending approvals will appear here when available."
            icon="file-text"
          />
        ) : (
          <div className="app-stack">
            {items.map((notice) => (
              <article
                className="app-card app-card--notice"
                key={notice.notice_id}
                style={{ padding: "var(--space-4)", marginBottom: "var(--space-3)" }}
              >
                <div
                  className="app-card__header"
                  style={{
                    display: "flex",
                    justifyContent: "space-between",
                    alignItems: "center",
                    marginBottom: "var(--space-2)",
                  }}
                >
                  <h3 className="app-card__title" style={{ margin: 0 }}>
                    {notice.title}
                  </h3>
                  <div
                    className="app-card__badges"
                    style={{ display: "flex", gap: "var(--space-2)" }}
                  >
                    {notice.is_urgent && <Badge tone="danger">Urgent</Badge>}
                    <Badge tone="neutral">{notice.status.replaceAll("_", " ")}</Badge>
                    {notice.published_at && <Badge tone="neutral">{new Date(notice.published_at).toLocaleDateString()}</Badge>}
                  </div>
                </div>
                <p
                  className="app-card__body"
                  style={{
                    margin: "0 0 var(--space-3) 0",
                    color: "var(--color-text)",
                    whiteSpace: "pre-wrap",
                  }}
                >
                  {notice.body}
                </p>
                <p className="text-xs text-[var(--color-text-muted)]">Read receipts: {notice.read_receipt_count}</p>
                {notice.status === "DRAFT" && notice.created_by === currentUserId && canPublish && <Button size="sm" onClick={() => void publishSavedDraft(notice)} busy={busy}>Publish draft</Button>}
                {notice.status === "PENDING_APPROVAL" && notice.created_by !== currentUserId && canPublish && <Button size="sm" onClick={() => void approve(notice)} busy={busy}>Approve and publish</Button>}
                {notice.requires_acknowledgment && notice.status === "PUBLISHED" && !notice.acknowledged && (
                  <div style={{ marginTop: "var(--space-2)" }}>
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={async () => {
                        try {
                          await campusOperationsApi.acknowledge(
                            tenant,
                            effectiveInstitution,
                            notice.notice_id
                          );
                          await load();
                        } catch {
                          setError(
                            "The read acknowledgment could not be saved. Check your connection and notice access, then contact your Admin if it continues."
                          );
                        }
                      }}
                    >
                      Acknowledge notice
                    </Button>
                  </div>
                )}
                {notice.requires_acknowledgment && notice.status === "PUBLISHED" && notice.acknowledged && (
                  <Notice tone="success" style={{ marginTop: "var(--space-2)" }}>
                    Read acknowledgment recorded.
                  </Notice>
                )}
              </article>
            ))}
          </div>
        )}
      </Panel>}
    </main>
  );
}
