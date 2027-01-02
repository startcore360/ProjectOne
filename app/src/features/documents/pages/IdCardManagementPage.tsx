import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  Form,
  Button, DataTable, EmptyState, ErrorState, Notice, PageHeader, Panel, SelectField, SkeletonCard, SkeletonText, StatusBadge,
  Tabs, TextField, useReasonDialog, ActionMenu, SearchBox,
} from "../../../design-system/components";
import { feedback, useConfirm, useInstitutions } from "../../../hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useAppSelector } from "../../../store/hooks";
import DesignStudio, { type StudioResult } from "../designer/DesignStudio";
import SavedDesigns from "../designer/SavedDesigns";
import MissingPhotos from "../components/MissingPhotos";
import { PersonPhoto } from "../../../components/common/PersonPhoto";
import PrintableIdCard from "../components/PrintableIdCard";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { StudentPicker } from "../../students/components/StudentPicker";
import { StaffPicker } from "../../institution-admin/components/StaffPicker";

import {
  documentsApi,
  type IdCard,
  type IdCardBatchCheck,
  type IdCardReplacement,
  type IdCardTemplate,
} from "../api/documentsApi";
import "./documents.css";
import { formatDay, getLocalDateString } from "../../../utils/dateUtils";

function idCardStatusLabel(value:string):string {
  const labels:Record<string,string>={ACTIVE:"Active",REVOKED:"Revoked",REPLACEMENT_REQUESTED:"Replacement requested",
    REQUESTED:"Awaiting review",APPROVED:"Approved",REJECTED:"Not approved",INACTIVE:"Inactive"};
  return labels[value]??"Status update";
}
// Plain sentence for a failed request: the server's own sentence when it wrote one for people, else ours.
const messageOf = (error: unknown, fallback: string) => feedback.formError(error, fallback);

export default function IdCardManagementPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { can } = useTenantAccess();
  const { ask, dialog } = useReasonDialog();
  const canIssue = can("ID_CARD_ISSUE");
  const canManageTemplate = can("ID_CARD_TEMPLATE_MANAGE");
  const canRequestReplacement = can("ID_CARD_REPLACEMENT_REQUEST");
  const canProcessReplacement = can("ID_CARD_REPLACE");
  const canRevoke = can("ID_CARD_REVOKE");
  const canExport = can("ID_CARD_EXPORT");
  const canView = canIssue || canManageTemplate || canRequestReplacement || canProcessReplacement || canRevoke || canExport;

  const { confirm, dialog: confirmDialog } = useConfirm();
  const [institutionId, setInstitutionId] = useState("");
  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenantId);
  const isCollege = institutions.find((item) => item.institutionId === institutionId)?.institutionType === "COLLEGE";
  const [templates, setTemplates] = useState<IdCardTemplate[]>([]);
  const [cards, setCards] = useState<IdCard[]>([]);
  const [replacements, setReplacements] = useState<IdCardReplacement[]>([]);
  // The design screen: closed, a new design, or a saved one being changed.
  const [studio, setStudio] = useState<{ template: IdCardTemplate | null } | null>(null);
  const [subjectType, setSubjectType] = useState<"STUDENT" | "STAFF">("STUDENT");
  const [profileId, setProfileId] = useState("");
  const [templateId, setTemplateId] = useState("");
  const [expiryDate, setExpiryDate] = useState("");
  // Whether the chosen person has a photo (null: not known yet), and the bulk list of people without one.
  const [hasPhoto, setHasPhoto] = useState<boolean | null>(null);
  const [gaps, setGaps] = useState<IdCardBatchCheck | null>(null);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [batchScopeType, setBatchScopeType] = useState<"CLASS" | "SECTION" | "PROGRAM" | "SEMESTER">("CLASS");
  const [batchScopeId, setBatchScopeId] = useState("");
  const [batchScopeOptions, setBatchScopeOptions] = useState<Array<{ value: string; label: string }>>([]);
  useEffect(() => {
    if (isCollege && ["CLASS", "SECTION"].includes(batchScopeType)) setBatchScopeType("PROGRAM");
    if (!isCollege && ["PROGRAM", "SEMESTER"].includes(batchScopeType)) setBatchScopeType("CLASS");
  }, [isCollege, batchScopeType]);
  const [previewSvg, setPreviewSvg] = useState("");
  const [previewTitle, setPreviewTitle] = useState("");
  // One job per tab. Empty = the first tab this person is allowed to use.
  const [tab, setTab] = useState("");
  const [search, setSearch] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [listLoading, setListLoading] = useState(false);
  // Messages shown next to the field the server (or our own check) complained about.
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const clearField = (name: string) => setFieldErrors((old) => { if (!old[name]) return old; const next = { ...old }; delete next[name]; return next; });

  useEffect(() => {
    if (!tenantId || !institutionId || !canIssue) return;
    documentsApi.idCardBatchAudiences(tenantId,institutionId,batchScopeType)
      .then((items) => { setBatchScopeOptions(items); setBatchScopeId(items[0]?.value ?? ""); })
      .catch(() => { setBatchScopeOptions([]); setBatchScopeId(""); setError("We could not load the academic groups. Check your institution access and try again, or contact your Admin."); });
  }, [tenantId,institutionId,canIssue,batchScopeType]);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId.trim() || !canView) return;
    setBusy(true);
    setListLoading(true);
    setError("");
    try {
      const tasks: Promise<unknown>[] = [];
      if (canIssue || canManageTemplate) {
        tasks.push(documentsApi.idCardTemplates(tenantId, institutionId).then(setTemplates));
      }
      if (canIssue || canRequestReplacement) {
        tasks.push(documentsApi.idCards(tenantId, institutionId).then(setCards));
      } else if (canProcessReplacement) {
        // Only to name the card on a replacement request; if it is refused the request is still shown.
        tasks.push(Promise.resolve().then(() => documentsApi.idCards(tenantId, institutionId)).then(setCards).catch(() => undefined));
      }
      if (canProcessReplacement) {
        tasks.push(documentsApi.replacementRequests(tenantId, institutionId).then(setReplacements));
      }
      await Promise.all(tasks);
    } catch (cause) {
      setError(messageOf(cause, "Identity-card records could not be loaded. Check your institution access and active role, then contact your Admin if it continues."));
    } finally {
      setBusy(false);
      setListLoading(false);
    }
  }, [tenantId, institutionId, canIssue, canManageTemplate, canRequestReplacement, canProcessReplacement, canView]);

  useEffect(() => {
    setTemplates([]);
    setCards([]);
    setReplacements([]);
    setSelectedIds([]);
    setPreviewSvg("");
    setStudio(null);
    setTemplateId(""); setProfileId(""); setHasPhoto(null);
  }, [institutionId]);
  // Another group or design: the list of missing photos no longer fits.
  useEffect(() => { setGaps(null); }, [institutionId, batchScopeType, batchScopeId, templateId]);
  // Students and staff have their own designs, so the chosen design always follows the kind of person.
  const holder = tab === "issue" ? subjectType : "STUDENT";
  useEffect(() => {
    setTemplateId((old) => {
      const active = templates.filter((item) => item.status === "ACTIVE"), own = active.filter((item) => (item.holderType ?? "STUDENT") === holder);
      if (own.some((item) => item.templateId === old)) return old;
      return own.length === 1 ? own[0].templateId : "";
    });
  }, [templates, holder]);
  // Records load as soon as the institution is known (QA-016); "Load records" now only refreshes them.
  useEffect(() => { void load(); }, [load]);

  async function saveDesign(result: StudioResult) {
    if (!tenantId) return;
    const template = studio?.template;
    const page = (JSON.parse(result.designJson) as { page: { width: number; height: number } }).page;
    const body = { name: result.name, layout: page.width > page.height ? "LANDSCAPE" : "PORTRAIT", fieldsConfigJson: result.designJson, holderType: result.holderType };
    if (template) await documentsApi.updateIdCardTemplate(tenantId, template.templateId, template.rowVersion, { ...body, backgroundImageRef: template.backgroundImageRef });
    else setTemplateId((await documentsApi.createIdCardTemplate(tenantId, institutionId, body)).templateId);
    setStudio(null); setError("");
    setNotice(template ? "Design saved. New cards will use it. Cards already issued keep their old look." : "Design saved. Choose it when you issue a card or a batch of cards.");
    await load();
  }

  async function changeDesign(work: () => Promise<unknown>, done: string) {
    setBusy(true); setError(""); setNotice("");
    try { await work(); setNotice(done); await load(); }
    catch (cause) { setError(messageOf(cause, "The design was not changed. Reload the page and try again.")); }
    finally { setBusy(false); }
  }
  const templateBody = (template: IdCardTemplate) => ({ name: template.name, layout: template.layout, backgroundImageRef: template.backgroundImageRef,
    fieldsConfigJson: template.fieldsConfigJson, holderType: template.holderType ?? "STUDENT" });

  async function issueCard(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!tenantId) return;
    if (hasPhoto === false && !(await confirm({ title: "Issue this card without a photo?", message: "This person has no photo. The card will show an empty photo box, if the design has one. You can also add the photo first.", confirmLabel: "Issue without photo", confirmTone: "primary" }))) return;
    setFieldErrors({});
    setBusy(true); setError(""); setNotice("");
    try {
      const card = await documentsApi.issueIdCard(tenantId, {
        institutionId, subjectType, profileId, templateId,
        expiryDate: expiryDate || null, ...(hasPhoto === false ? { acceptedWithoutPhoto: [profileId] } : {}),
      });
      setNotice(`The identity card was issued to ${card.fullName}. Scan its QR code to verify it publicly, then download the PDF; contact your Admin if verification fails.`);
      // FE-UX-035: the card exists now; a failed list refresh or preview must not read as "not issued".
      try { await load(); await showCard(card); }
      catch { setNotice(`The identity card was issued to ${card.fullName}, but the list or preview could not be loaded. Reload the page to see it.`); }
    } catch (cause) { setFieldErrors(feedback.fieldErrors(cause)); setError(messageOf(cause, "The identity card was not issued. Check that the profile is active in this institution and the template is valid, then contact your Admin if it continues.")); }
    finally { setBusy(false); }
  }

  async function issueBatch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!tenantId || !institutionId || !batchScopeId || !templateId) return;
    setFieldErrors({}); setBusy(true); setError(""); setNotice("");
    let check: IdCardBatchCheck;
    try { check = await documentsApi.checkIdCardBatch(tenantId, { institutionId, scopeType: batchScopeType, scopeId: batchScopeId, templateId }); }
    catch (cause) { setError(messageOf(cause, "The group could not be checked. Check the academic group and the design, then try again.")); return; }
    finally { setBusy(false); }
    if (check.noPhoto.length > 0) { setGaps(check); return; }
    const groupLabel = batchScopeOptions.find((item) => item.value === batchScopeId)?.label ?? "the selected group";
    const go = await confirm({
      title: "Issue cards to the whole group?",
      message: `A card is created for every eligible person in ${groupLabel}. People who already have an active card are skipped.`,
      confirmLabel: "Issue cards",
      confirmTone: "primary",
    });
    if (go) await makeBatch([]);
  }

  async function makeBatch(acceptedWithoutPhoto: string[]) {
    if (!tenantId) return;
    setFieldErrors({});
    setBusy(true); setError(""); setNotice("");
    try {
      const issued=await documentsApi.issueIdCardBatch(tenantId,{ institutionId, scopeType: batchScopeType, scopeId: batchScopeId, templateId, expiryDate: expiryDate || null, acceptedWithoutPhoto });
      setGaps(null); setTab("issued");
      setNotice(`Issued ${issued.length} identity cards for the selected academic group. ${acceptedWithoutPhoto.length ? `${acceptedWithoutPhoto.length} of them have no photo.` : ""} Select the issued cards below to download a PDF batch; contact your Admin if a student is missing.`);
      await load();
    } catch (cause) {
      setFieldErrors(feedback.fieldErrors(cause));
      setError(messageOf(cause,"The batch could not be issued. Check the selected academic group, template and existing active cards, then contact your Admin."));
    } finally { setBusy(false); }
  }

  async function downloadSinglePdf(card: IdCard) {
    if (!tenantId) return;
    setBusy(true); setError(""); setNotice("");
    try {
      const blob=await documentsApi.idCardPdf(tenantId,card.issuanceId);
      downloadBlob(blob,"identity-card.pdf");
      setNotice("The PDF identity card was prepared. If the download did not start, check browser download permissions or contact your Admin.");
    } catch (cause) {
      setError(messageOf(cause,"The PDF could not be prepared. Confirm the card is active and contact your Admin if the problem continues."));
    } finally { setBusy(false); }
  }

  async function showCard(card: IdCard) {
    if (!tenantId) return;
    try {
      const svg = await documentsApi.idCardSvg(tenantId, card.issuanceId);
      setPreviewSvg(svg);
      setTab("issued"); // the preview lives on the Issued cards tab
      setPreviewTitle(`${card.fullName} · ${card.cardNumber}`);
    } catch (cause) { setError(messageOf(cause, "The card was issued, but its printable view could not be loaded. Confirm the card remains active and contact your Admin if it continues.")); }
  }

  async function requestReplacement(card: IdCard) {
    if (!tenantId) return;
    const reason = await ask({ title: "Ask for a replacement card", description: "Say why the card needs replacing. A fee receipt is needed in the next step.",
      label: "Why does it need replacing? (lost, damaged or incorrect)", confirmLabel: "Next" });
    if (!reason) return;
    // UX-40: a refused receipt opens the receipt step again with the reason shown; the loss reason is kept.
    let receiptError = "";
    let lastReceipt = "";
    for (;;) {
      const feeReceiptNumber = await ask({ title: "Enter the fee receipt", description: "The replacement fee must already be paid. Use the receipt number exactly as printed.",
        label: "Receipt number", singleLine: true, confirmLabel: "Submit request", initialValue: lastReceipt, error: receiptError || undefined });
      if (!feeReceiptNumber) return;
      lastReceipt = feeReceiptNumber.trim();
      if (lastReceipt.length > 80) { receiptError = "Enter the receipt number exactly as printed (up to 80 characters)."; continue; }
      setBusy(true); setError(""); setNotice("");
      try {
        await documentsApi.requestReplacement(tenantId, card.issuanceId, { reason: reason.trim(), feeReceiptNumber: lastReceipt });
        setNotice("Your replacement request was submitted for review.");
        await load();
        return;
      } catch (cause) {
        const status = (cause as { response?: { status?: number } })?.response?.status;
        const message = messageOf(cause, "The replacement request was not submitted. Check the loss or damage reason and paid, non-void receipt number, then contact your Admin if it continues.");
        if (status === 409 || status === 422 || status === 400) { receiptError = message; continue; }
        setError(message);
        return;
      } finally { setBusy(false); }
    }
  }

  async function decideReplacement(replacement: IdCardReplacement, approve: boolean) {
    if (!tenantId) return;
    const note = await ask(approve
      ? { title: "Approve this replacement", description: "A new card is issued and the old one stops working.", label: "Approval note", confirmLabel: "Approve and issue" }
      : { title: "Reject this replacement", description: "The reason is recorded and the requester can read it.", label: "Reason for rejecting", confirmLabel: "Reject request", confirmTone: "danger" });
    if (!note) return;
    setBusy(true); setError(""); setNotice("");
    try {
      await documentsApi.decideReplacement(tenantId, replacement.replacementId, { approve, note: note.trim() });
      // UX-21: the notice sits at the top of the page, often out of view, so the outcome is also shown as a toast.
      feedback.success(approve ? "Replacement approved. A new card was issued." : "Replacement request rejected.");
      setNotice(approve ? "Replacement approved and a new card issued. Download the new card PDF and return the invalid card to your Admin." : "Replacement request rejected with the recorded reason. Contact your Admin if you need to submit corrected evidence.");
      await load();
    } catch (cause) { setError(messageOf(cause, "The replacement decision was not saved. Check that the request is still pending and your approval permission is active, then contact your Admin if it continues.")); }
    finally { setBusy(false); }
  }

  async function revoke(card: IdCard) {
    if (!tenantId) return;
    const reason = await ask({ title: "Revoke this card", description: "It can no longer be used for verification. The reason is recorded.", label: "Reason for revoking", confirmLabel: "Revoke card", confirmTone: "danger" });
    if (!reason) return;
    setBusy(true); setError(""); setNotice("");
    try {
      await documentsApi.revokeIdCard(tenantId, card.issuanceId, reason.trim());
      setNotice(`Card ${card.cardNumber} was revoked and can no longer be used for verification. Ask your Admin for a replacement if needed.`);
      await load();
    } catch (cause) { setError(messageOf(cause, "The identity card was not revoked. Check the card status and your revoke permission, then contact your Admin if it continues.")); }
    finally { setBusy(false); }
  }

  async function downloadBatch() {
    if (!tenantId || selectedIds.length === 0) return;
    setBusy(true); setError("");
    try {
      const blob = await documentsApi.idCardsPdf(tenantId, institutionId, selectedIds);
      downloadBlob(blob, "edu360-identity-cards.pdf");
      setNotice("The selected identity-card PDF batch was prepared. Check your browser downloads; contact your Admin if the file is missing.");
    } catch (cause) { setError(messageOf(cause, "The selected identity-card PDFs could not be prepared. Confirm the selected cards are active and check browser download permissions, then contact your Admin if it continues.")); }
    finally { setBusy(false); }
  }

  function printPreview() {
    if (!previewSvg) return;
    const blob = new Blob([previewSvg], { type: "image/svg+xml;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const opened = window.open(url, "_blank", "noopener,noreferrer");
    if (!opened) setError("Your browser blocked the identity-card print preview. Allow pop-ups and try again; contact your Admin if the browser still blocks it.");
    window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
  }

  const selectedCount = selectedIds.length;
  // Only designs made for this kind of person: a student design on a staff card would print empty or wrong details.
  const designsFor = (kind: "STUDENT" | "STAFF") => templates.filter((item) => item.status === "ACTIVE" && (item.holderType ?? "STUDENT") === kind);
  const noDesign = (kind: "STUDENT" | "STAFF") => !listLoading && Boolean(institutionId) && designsFor(kind).length === 0
    ? `There is no ${kind === "STAFF" ? "staff" : "student"} card design yet. ${canManageTemplate ? "Create one under Card designs, and choose who it is for." : "Ask your Admin to create one."}` : undefined;

  if (!tenantId) return <div className="app-page"><SkeletonCard><SkeletonText height="1.25rem" width="30%" /><SkeletonText lines={2} /></SkeletonCard></div>;
  const tabItems = [
    ...((canIssue || canRequestReplacement || canExport) ? [{ id: "issued", label: "Issued cards" }] : []),
    ...(canIssue ? [{ id: "issue", label: "Issue one card" }, { id: "bulk", label: "Issue in bulk" }] : []),
    ...(canManageTemplate ? [{ id: "templates", label: "Card designs" }] : []),
    ...(canProcessReplacement ? [{ id: "replacements", label: "Replacement requests" }] : []),
  ];
  const activeTab = tabItems.some((item) => item.id === tab) ? tab : (tabItems[0]?.id ?? "");
  const today = getLocalDateString();
  const issueBlocker = !institutionId ? "Choose an institution first." : !templateId ? "Choose a card design." : !profileId ? "Choose who the card is for." : "";
  const term = search.trim().toLowerCase();
  const shownCards = term
    ? cards.filter((card) => `${card.fullName} ${card.cardNumber} ${card.profileCode}`.toLowerCase().includes(term))
    : cards;
  const cardOf = (issuanceId: string) => cards.find((card) => card.issuanceId === issuanceId);
  const refresh = (
    <Button variant="secondary" size="sm" onClick={() => void load()} busy={busy} disabled={!institutionId.trim()}>Refresh</Button>
  );
  const batchBlocker = !institutionId ? "Choose an institution first." : !batchScopeId ? "Choose an academic group." : !templateId ? "Choose a card design." : "";
  return (
    <div className="app-page">
      {dialog}
      {confirmDialog}
      <PageHeader title="ID cards" description={canIssue || canManageTemplate
        ? "Manage identity cards for students and staff. Set up card designs, issue new or replacement cards, cancel cards that are no longer valid, and print cards in batches. Batch scope uses Class/Section for schools and Program/Semester for colleges."
        : "See the identity cards of students and staff, and ask for a replacement card."}
        actions={institutions.length === 1 ? refresh : undefined} />
      {!canView && <Notice tone="warning">You do not have permission to view identity-card records for this institution. Ask your Admin to grant the appropriate card access.</Notice>}
      {Boolean(institutionsError) && (
        <ErrorState title="Institutions did not load" message="We could not load your institutions. Check your connection and try again."
          action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
      )}
      {error && <Notice tone="danger">{error}</Notice>}
      {notice && <Notice tone="success">{notice}</Notice>}

      {institutions.length === 1
        // One school or college: nothing to choose. The picker still selects it and tells screen readers which.
        ? <InstitutionPicker id="id-card-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
        : <Panel title="Institution" description="Cards are shown for one institution at a time.">
          <div className="app-panel__body docs-toolbar">
            <div className="docs-toolbar__grow">
              <InstitutionPicker id="id-card-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
            </div>
            <div className="docs-form-actions">
              {refresh}
              {!institutionId.trim() && <p className="eds-field__hint">Choose an institution first.</p>}
            </div>
          </div>
        </Panel>}
      <Tabs ariaLabel="ID card sections" activeId={activeTab} onChange={setTab} items={tabItems} />

      {activeTab === "templates" && canManageTemplate && (studio
        ? <DesignStudio key={studio.template?.templateId ?? "new"} tenantId={tenantId} institutionId={institutionId} kind="ID_CARD" canTryReal={canIssue} onClose={() => setStudio(null)} onSave={saveDesign}
            start={studio.template ? { name: studio.template.name, designJson: studio.template.fieldsConfigJson, layout: studio.template.layout, holderType: studio.template.holderType } : null} />
        : <SavedDesigns tenantId={tenantId} institutionId={institutionId} kind="ID_CARD" loading={listLoading} busy={busy}
            designs={templates.map((template) => ({ id: template.templateId, name: template.name, active: template.status === "ACTIVE", version: template.rowVersion,
              about: `${template.holderType === "STAFF" ? "Staff" : "Students"} · ${template.layout === "PORTRAIT" ? "Upright" : "Wide"}`,
              designJson: template.fieldsConfigJson, layout: template.layout, holderType: template.holderType }))}
            onNew={() => { setNotice(""); setError(""); setStudio({ template: null }); }}
            onEdit={({ id }) => { setNotice(""); setError(""); setStudio({ template: templates.find((item) => item.templateId === id) ?? null }); }}
            onCopy={({ id }) => { const template = templates.find((item) => item.templateId === id)!;
              void changeDesign(() => documentsApi.createIdCardTemplate(tenantId, institutionId, { ...templateBody(template), name: `${template.name.slice(0, 92)} (copy)` }), "Copy made. Press Change on it to make it your own."); }}
            onSwitch={({ id, active }) => { const template = templates.find((item) => item.templateId === id)!;
              void changeDesign(() => documentsApi.updateIdCardTemplate(tenantId, id, template.rowVersion, { ...templateBody(template), active: !active }),
                active ? "Design switched off. It can no longer be chosen for new cards." : "Design switched on."); }} />)}

      {activeTab === "bulk" && canIssue && <Panel title="Issue cards in bulk" description="Issue cards to all eligible students in a Class or Section (school) or Program or Semester (college). Existing active cards are skipped.">
        <Form className="app-form-grid" onSubmit={issueBatch} noValidate>
          <SelectField id="id-batch-scope-type" label="Academic scope" value={batchScopeType} onChange={(e) => setBatchScopeType(e.target.value as typeof batchScopeType)}>
            {!isCollege && <><option value="CLASS">Class</option><option value="SECTION">Section</option></>}
            {isCollege && <><option value="PROGRAM">Program</option><option value="SEMESTER">Semester</option></>}
          </SelectField>
          <SelectField id="id-batch-scope" label="Choose group" required value={batchScopeId} error={fieldErrors.scopeId} onChange={(e) => { setBatchScopeId(e.target.value); clearField("scopeId"); }}>
            <option value="">Select an academic group</option>
            {batchScopeOptions.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}
          </SelectField>
          <SelectField id="id-batch-template" label="Card design" required value={templateId} hint={noDesign("STUDENT")} error={fieldErrors.templateId} onChange={(e) => { setTemplateId(e.target.value); clearField("templateId"); }}>
            <option value="">Select a design</option>
            {designsFor("STUDENT").map((item) => <option key={item.templateId} value={item.templateId}>{item.name}</option>)}
          </SelectField>
          <TextField id="id-batch-expiry" label="Expiry date (optional)" type="date" value={expiryDate} error={fieldErrors.expiryDate} onChange={(e) => { setExpiryDate(e.target.value); clearField("expiryDate"); }} />
          <div className="docs-form-actions">
            <Button type="submit" busy={busy} variant={gaps ? "secondary" : "primary"} disabled={Boolean(batchBlocker)}>{gaps ? "Check again" : "Issue cards"}</Button>
            {batchBlocker && <p className="eds-field__hint">{batchBlocker}</p>}
          </div>
        </Form>
        {gaps && <MissingPhotos key={`${batchScopeId}-${templateId}`} tenantId={tenantId} check={gaps} canEdit={can("STUDENT_RECORD_EDIT")} busy={busy} onCancel={() => setGaps(null)} onIssue={(without) => void makeBatch(without)} />}
      </Panel>}

      {activeTab === "issue" && canIssue && <Panel title="Issue a card" description="Issue an identity card to a student or staff member in this institution.">
        <Form className="app-form-grid" onSubmit={issueCard} noValidate>
          <SelectField id="id-subject-type" label="Card is for" value={subjectType} onChange={(e) => { setSubjectType(e.target.value as "STUDENT" | "STAFF"); setProfileId(""); setHasPhoto(null); }}>
            <option value="STUDENT">Student</option><option value="STAFF">Staff</option>
          </SelectField>
          {subjectType === "STUDENT"
            ? <StudentPicker id="id-card-student" tenantId={tenantId ?? ""} institutionId={institutionId || undefined} required value={profileId} onChange={(id) => { setProfileId(id); setHasPhoto(null); }} />
            : <StaffPicker id="id-card-staff" tenantId={tenantId ?? ""} required value={profileId} onChange={(id) => { setProfileId(id); setHasPhoto(null); }} />}
          {profileId && <PersonPhoto tenantId={tenantId} person={subjectType === "STUDENT" ? "students" : "staff"} profileId={profileId} name="this person"
            canEdit={can(subjectType === "STUDENT" ? "STUDENT_RECORD_EDIT" : "STAFF_RECORD_MANAGE")} onKnown={setHasPhoto} />}
          <SelectField id="id-issue-template" label="Card design" required value={templateId} hint={noDesign(subjectType)} error={fieldErrors.templateId} onChange={(e) => { setTemplateId(e.target.value); clearField("templateId"); }}>
            <option value="">Select a design</option>
            {designsFor(subjectType).map((t) => <option key={t.templateId} value={t.templateId}>{t.name}</option>)}
          </SelectField>
          <TextField id="id-issue-expiry" label="Expiry date (optional)" type="date" value={expiryDate} error={fieldErrors.expiryDate} onChange={(e) => { setExpiryDate(e.target.value); clearField("expiryDate"); }} />
          <div className="docs-form-actions">
            <Button type="submit" busy={busy} disabled={Boolean(issueBlocker)}>Issue card</Button>
            {issueBlocker && <p className="eds-field__hint">{issueBlocker}</p>}
          </div>
        </Form>
      </Panel>}

      {activeTab === "issued" && previewSvg && <Panel title="Card preview" description={previewTitle} action={<Button size="sm" onClick={printPreview}>Open print preview</Button>}><div className="app-panel__body"><PrintableIdCard svg={previewSvg} title={previewTitle} /></div></Panel>}

      {activeTab === "issued" && (canIssue || canRequestReplacement || canExport) && <Panel title="Issued cards" description="Cardholder details and status are scoped to this institution." action={canExport ? <Button size="sm" variant="secondary" onClick={() => void downloadBatch()} disabled={busy || selectedCount === 0} title={selectedCount === 0 ? "Select at least one active card first" : undefined}>Download PDF ({selectedCount})</Button> : undefined}>
        {cards.length > 0 && <div className="app-panel__body"><SearchBox label="Find a card" placeholder="Name, card number or ID" value={search} onChange={setSearch} /></div>}
        {!listLoading && cards.length === 0 ? (
          <EmptyState icon="file-text" title="No identity cards yet"
            description={institutionId ? "Issue cards for eligible students or staff and they will appear here." : "Choose an institution and load its records to see its cards."} />
        ) : (
          <DataTable ariaLabel="Issued identity cards" empty={shownCards.length === 0} emptyMessage="No card matches your search." loading={listLoading && cards.length === 0} loadingLabel="Loading identity cards" showPageSize={false}
            headers={["Select", "Card number", "Cardholder", "Profile", "Status", "Expiry", "Actions"]}>
            {shownCards.map((card) => {
              const expired = !!card.expiryDate && card.expiryDate < today;
              return <tr key={card.issuanceId}>
                <td><input aria-label={`Select ${card.cardNumber}`} type="checkbox" disabled={card.status !== "ACTIVE" || expired} checked={selectedIds.includes(card.issuanceId)} onChange={(e) => setSelectedIds((ids) => e.target.checked ? [...ids, card.issuanceId] : ids.filter((id) => id !== card.issuanceId))} /></td>
                <td style={{ whiteSpace: "nowrap" }}><strong>{card.cardNumber}</strong></td><td>{card.fullName}</td><td>{card.profileCode}</td>
                <td>{expired && card.status === "ACTIVE"
                  ? <StatusBadge value="EXPIRED" label="Expired" />
                  : <StatusBadge value={card.status} label={idCardStatusLabel(card.status)} />}</td>
                <td>{card.expiryDate ? formatDay(card.expiryDate) : "No expiry"}</td>
                <td><div className="docs-item__actions">
                  <Button size="sm" variant="secondary" onClick={() => void showCard(card)}>Preview</Button>
                  {canExport && <Button size="sm" variant="secondary" onClick={() => void downloadSinglePdf(card)} busy={busy}>Download PDF</Button>}
                  {card.status === "ACTIVE" && <ActionMenu label="More" items={[
                    ...((canRequestReplacement || canProcessReplacement) ? [{ label: "Report lost or damaged", onSelect: () => void requestReplacement(card) }] : []),
                    ...(canRevoke ? [{ label: "Revoke", separated: true, onSelect: () => void revoke(card) }] : []),
                  ]} />}
                </div></td>
              </tr>;
            })}
          </DataTable>
        )}
      </Panel>}

      {activeTab === "replacements" && canProcessReplacement && <Panel title="Replacement requests" description="Approve or reject replacement requests. The paid fee receipt is checked again when you decide.">
        <div className="app-panel__body">
          {replacements.length === 0 ? (
            <EmptyState icon="check-circle" title="No replacement requests waiting" description="New requests appear here once someone submits one with a paid receipt." />
          ) : (
            <ul className="docs-list">
              {replacements.map((request) => <li key={request.replacementId} className="docs-item">
                <div className="docs-item__main">
                  <p className="docs-item__title">{cardOf(request.originalIssuanceId)
                    ? `${cardOf(request.originalIssuanceId)!.fullName} · card ${cardOf(request.originalIssuanceId)!.cardNumber}`
                    : "Identity-card replacement request"}</p>
                  <p className="docs-item__meta">{request.reason}</p>
                  <div><StatusBadge value={request.status} label={idCardStatusLabel(request.status)} /></div>
                </div>
                {request.status === "REQUESTED" && <div className="docs-item__actions"><Button size="sm" onClick={() => void decideReplacement(request, true)} busy={busy}>Approve</Button><Button size="sm" variant="danger" onClick={() => void decideReplacement(request, false)} busy={busy}>Reject</Button></div>}
              </li>)}
            </ul>
          )}
        </div>
      </Panel>}

    </div>
  );
}

function downloadBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url; link.download = filename; document.body.appendChild(link); link.click(); link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
