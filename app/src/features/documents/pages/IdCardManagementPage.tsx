import { useCallback, useEffect, useState, type FormEvent } from "react";
import Button from "../../../design-system/components/Button";
import { Tabs, useReasonDialog } from "../../../design-system/components";
import PageHeader from "../../../design-system/components/PageHeader";
import { Panel } from "../../../design-system/components/Panel";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useAppSelector } from "../../../store/hooks";
import PrintableIdCard from "../components/PrintableIdCard";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { StudentPicker } from "../../students/components/StudentPicker";
import { StaffPicker } from "../../institution-admin/components/StaffPicker";

import {
  documentsApi,
  type IdCard,
  type IdCardReplacement,
  type IdCardTemplate,
} from "../api/documentsApi";

function idCardStatusLabel(value:string):string {
  const labels:Record<string,string>={ACTIVE:"Active",REVOKED:"Revoked",REPLACEMENT_REQUESTED:"Replacement requested",
    REQUESTED:"Awaiting review",APPROVED:"Approved",REJECTED:"Not approved",INACTIVE:"Inactive"};
  return labels[value]??"Status update";
}
const inputClass = "w-full rounded-lg border border-[var(--color-border-control)] bg-[var(--color-bg-input)] px-3 py-2 text-sm text-[var(--color-text)] shadow-sm focus:outline-none focus:ring-2 focus:ring-[var(--color-focus)]";
const labelClass = "mb-1 block text-sm font-medium text-[var(--color-text)]";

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

  const [institutionId, setInstitutionId] = useState("");
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  useEffect(() => {
    if (!tenantId) return undefined;
    let active = true;
    institutionService.listInstitutions(tenantId)
      .then((res) => { if (active) setInstitutions(res?.items ?? []); })
      .catch(() => { /* the picker shows "No institutions yet" */ });
    return () => { active = false; };
  }, [tenantId]);
  const isCollege = institutions.find((item) => item.institutionId === institutionId)?.institutionType === "COLLEGE";
  const [templates, setTemplates] = useState<IdCardTemplate[]>([]);
  const [cards, setCards] = useState<IdCard[]>([]);
  const [replacements, setReplacements] = useState<IdCardReplacement[]>([]);
  const [templateName, setTemplateName] = useState("Standard identity card");
  const [layout, setLayout] = useState<"PORTRAIT" | "LANDSCAPE">("PORTRAIT");
  const [fieldsConfigJson, setFieldsConfigJson] = useState('{"showInstitution":true,"showProfileCode":true,"showCardNumber":true,"showIssueDate":true,"showExpiry":true,"showQr":true,"headerColor":"#172554","backgroundColor":"#ffffff","textColor":"#0f172a"}');
  const [subjectType, setSubjectType] = useState<"STUDENT" | "STAFF">("STUDENT");
  const [profileId, setProfileId] = useState("");
  const [templateId, setTemplateId] = useState("");
  const [expiryDate, setExpiryDate] = useState("");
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
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!tenantId || !institutionId || !canIssue) return;
    documentsApi.idCardBatchAudiences(tenantId,institutionId,batchScopeType)
      .then((items) => { setBatchScopeOptions(items); setBatchScopeId(items[0]?.value ?? ""); })
      .catch(() => { setBatchScopeOptions([]); setBatchScopeId(""); setError("Academic groups could not be loaded. Check institution access and contact your Admin."); });
  }, [tenantId,institutionId,canIssue,batchScopeType]);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId.trim() || !canView) return;
    setBusy(true);
    setError("");
    try {
      const tasks: Promise<unknown>[] = [];
      if (canIssue || canManageTemplate) {
        tasks.push(documentsApi.idCardTemplates(tenantId, institutionId).then(setTemplates));
      }
      if (canIssue || canRequestReplacement) {
        tasks.push(documentsApi.idCards(tenantId, institutionId).then(setCards));
      }
      if (canProcessReplacement) {
        tasks.push(documentsApi.replacementRequests(tenantId, institutionId).then(setReplacements));
      }
      await Promise.all(tasks);
    } catch (cause) {
      setError(messageOf(cause, "Identity-card records could not be loaded. Check your institution access and active role, then contact your Admin if it continues."));
    } finally {
      setBusy(false);
    }
  }, [tenantId, institutionId, canIssue, canManageTemplate, canRequestReplacement, canProcessReplacement, canView]);

  useEffect(() => {
    setTemplates([]);
    setCards([]);
    setReplacements([]);
    setSelectedIds([]);
    setPreviewSvg("");
  }, [institutionId]);

  async function createTemplate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!tenantId) return;
    setBusy(true); setError(""); setNotice("");
    try {
      const template = await documentsApi.createIdCardTemplate(tenantId, institutionId, {
        name: templateName, layout, fieldsConfigJson,
      });
      setNotice("Identity-card template created. Select it when issuing a single card or a batch; contact your Admin if it does not appear.");
      setTemplateId(template.templateId);
      await load();
    } catch (cause) { setError(messageOf(cause, "The identity-card template could not be created. Check the template fields and your access, then contact your Admin if it continues.")); }
    finally { setBusy(false); }
  }

  async function issueCard(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!tenantId) return;
    setBusy(true); setError(""); setNotice("");
    try {
      const card = await documentsApi.issueIdCard(tenantId, {
        institutionId, subjectType, profileId, templateId,
        expiryDate: expiryDate || null,
      });
      setNotice(`The identity card was issued to ${card.fullName}. Scan its QR code to verify it publicly, then download the PDF; contact your Admin if verification fails.`);
      // FE-UX-035: the card exists now; a failed list refresh or preview must not read as "not issued".
      try { await load(); await showCard(card); }
      catch { setNotice(`The identity card was issued to ${card.fullName}, but the list or preview could not be loaded. Reload the page to see it.`); }
    } catch (cause) { setError(messageOf(cause, "The identity card was not issued. Check that the profile is active in this institution and the template is valid, then contact your Admin if it continues.")); }
    finally { setBusy(false); }
  }

  async function issueBatch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!tenantId || !institutionId || !batchScopeId || !templateId) return;
    setBusy(true); setError(""); setNotice("");
    try {
      const issued=await documentsApi.issueIdCardBatch(tenantId,{ institutionId, scopeType: batchScopeType, scopeId: batchScopeId, templateId, expiryDate: expiryDate || null });
      setTab("issued");
      setNotice(`Issued ${issued.length} identity cards for the selected academic group. Cards without a stored photo show the standard photo placeholder. Select the issued cards below to download a PDF batch; contact your Admin if a student is missing.`);
      await load();
    } catch (cause) {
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
    const feeReceiptNumber = await ask({ title: "Enter the fee receipt", description: "The replacement fee must already be paid. Use the receipt number exactly as printed.",
      label: "Receipt number", singleLine: true, confirmLabel: "Submit request" });
    if (!feeReceiptNumber) return;
    if (feeReceiptNumber.trim().length > 80) { setError("Enter the receipt number exactly as printed on the paid replacement receipt (up to 80 characters). Contact your Admin if the receipt is unavailable."); return; }
    setBusy(true); setError(""); setNotice("");
    try {
      await documentsApi.requestReplacement(tenantId, card.issuanceId, {
        reason: reason.trim(), feeReceiptNumber: feeReceiptNumber.trim(),
      });
      setNotice("Your replacement request was submitted for review.");
      await load();
    } catch (cause) { setError(messageOf(cause, "The replacement request was not submitted. Check the loss or damage reason and paid, non-void receipt number, then contact your Admin if it continues.")); }
    finally { setBusy(false); }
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

  if (!tenantId) return <main className="app-page"><p role="status">Loading account…</p></main>;
  const tabItems = [
    ...((canIssue || canRequestReplacement || canExport) ? [{ id: "issued", label: "Issued cards" }] : []),
    ...(canIssue ? [{ id: "issue", label: "Issue one card" }, { id: "bulk", label: "Issue in bulk" }] : []),
    ...(canManageTemplate ? [{ id: "templates", label: "Card designs" }] : []),
    ...(canProcessReplacement ? [{ id: "replacements", label: "Replacement requests" }] : []),
  ];
  const activeTab = tabItems.some((item) => item.id === tab) ? tab : (tabItems[0]?.id ?? "");
  return (
    <main className="app-page">
      {dialog}
      <PageHeader title="ID cards" description="Manage identity cards for students and staff. Set up card designs, issue new or replacement cards, cancel cards that are no longer valid, and print cards in batches. Batch scope uses Class/Section for schools and Program/Semester for colleges." />
      {!canView && <p role="alert" className="rounded-lg border border-[var(--color-status-warning-border)] bg-[var(--color-status-warning-bg)] p-3 text-sm text-[var(--color-status-warning-fg)]">You do not have permission to view identity-card records for this institution. Ask your Admin to grant the appropriate card access.</p>}
      {busy && <p role="status" className="text-sm text-[var(--color-text-muted)]">Identity-card records are loading or an operation is being saved…</p>}
      {error && <p role="alert" className="rounded-lg border border-[var(--color-status-danger-border)] bg-[var(--color-status-danger-bg)] p-3 text-sm text-[var(--color-status-danger-fg)]">{error}</p>}
      {notice && <p role="status" className="rounded-lg border border-[var(--color-status-success-border)] bg-[var(--color-status-success-bg)] p-3 text-sm text-[var(--color-status-success-fg)]">{notice}</p>}

      <Panel title="Institution scope" description="All card operations are restricted to the selected institution.">
        <div className="flex flex-wrap items-end gap-3">
          <div className="min-w-[280px] flex-1">
            <InstitutionPicker id="id-card-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
          </div>
          <Button onClick={() => void load()} busy={busy} disabled={!institutionId.trim()}>Load records</Button>
        </div>
      </Panel>
      <Tabs ariaLabel="ID card sections" activeId={activeTab} onChange={setTab} items={tabItems} />

      {activeTab === "templates" && canManageTemplate && <Panel title="Card template management" description="Configure portrait or landscape layouts, visible card fields, and validated hexadecimal theme colours.">
        <form className="grid gap-3 md:grid-cols-2" onSubmit={createTemplate}>
          <label><span className={labelClass}>Template name</span><input className={inputClass} required value={templateName} onChange={e => setTemplateName(e.target.value)} /></label>
          <label><span className={labelClass}>Layout</span><select className={inputClass} value={layout} onChange={e => setLayout(e.target.value as "PORTRAIT" | "LANDSCAPE")}><option value="PORTRAIT">Portrait</option><option value="LANDSCAPE">Landscape</option></select></label>
          <label className="md:col-span-2"><span className={labelClass}>Fields and theme configuration (JSON)</span><textarea className={inputClass + " min-h-24 font-mono"} value={fieldsConfigJson} onChange={e => setFieldsConfigJson(e.target.value)} /></label>
          <div><Button type="submit" busy={busy}>Create template</Button></div>
        </form>
        <ul className="mt-4 divide-y divide-[var(--color-border-divider)]">
          {templates.map(template => <li key={template.templateId} className="py-2 text-sm">{template.name} · {template.layout} · {idCardStatusLabel(template.status)}</li>)}
          {templates.length === 0 && <li className="py-2 text-sm text-[var(--color-text-muted)]">No identity-card templates are available. Create a template or contact your Admin.</li>}
        </ul>
      </Panel>}

      {activeTab === "bulk" && canIssue && <Panel title="Batch issue student cards" description="Issue cards to all eligible students in a Class or Section (school) or Program or Semester (college). Existing active cards are skipped.">
        <form className="grid gap-3 md:grid-cols-2" onSubmit={issueBatch}>
          <label><span className={labelClass}>Academic scope</span><select className={inputClass} value={batchScopeType} onChange={e => setBatchScopeType(e.target.value as typeof batchScopeType)}>
            {!isCollege && <><option value="CLASS">Class</option><option value="SECTION">Section</option></>}{isCollege && <><option value="PROGRAM">Program</option><option value="SEMESTER">Semester</option></>}
          </select></label>
          <label><span className={labelClass}>Choose group</span><select className={inputClass} required value={batchScopeId} onChange={e => setBatchScopeId(e.target.value)}>
            <option value="">Select an academic group</option>{batchScopeOptions.map(item => <option key={item.value} value={item.value}>{item.label}</option>)}
          </select></label>
          <label><span className={labelClass}>Card template</span><select className={inputClass} required value={templateId} onChange={e => setTemplateId(e.target.value)}>
            <option value="">Select a template</option>{templates.map(item => <option key={item.templateId} value={item.templateId}>{item.name}</option>)}
          </select></label>
          <label><span className={labelClass}>Expiry date (optional)</span><input className={inputClass} type="date" value={expiryDate} onChange={e => setExpiryDate(e.target.value)} /></label>
          <div><Button type="submit" busy={busy} disabled={!institutionId || !batchScopeId || !templateId}>Issue batch</Button></div>
        </form>
      </Panel>}

      {activeTab === "issue" && canIssue && <Panel title="Issue a card" description="Issue an identity card to a student or staff member in this institution.">
        <form className="grid gap-3 md:grid-cols-2" onSubmit={issueCard}>
          <label><span className={labelClass}>Subject type</span><select className={inputClass} value={subjectType} onChange={e => setSubjectType(e.target.value as "STUDENT" | "STAFF")}><option value="STUDENT">Student</option><option value="STAFF">Staff</option></select></label>
          {subjectType === "STUDENT"
            ? <StudentPicker id="id-card-student" tenantId={tenantId ?? ""} institutionId={institutionId || undefined} required value={profileId} onChange={(id) => setProfileId(id)} />
            : <StaffPicker id="id-card-staff" tenantId={tenantId ?? ""} required value={profileId} onChange={(id) => setProfileId(id)} />}
          <label><span className={labelClass}>Template</span><select className={inputClass} required value={templateId} onChange={e => setTemplateId(e.target.value)}><option value="">Select a template</option>{templates.map(t => <option key={t.templateId} value={t.templateId}>{t.name}</option>)}</select></label>
          <label><span className={labelClass}>Expiry date (optional)</span><input className={inputClass} type="date" value={expiryDate} onChange={e => setExpiryDate(e.target.value)} /></label>
          <div><Button type="submit" busy={busy} disabled={!institutionId || !templateId || !profileId}>Issue card</Button></div>
        </form>
      </Panel>}

      {activeTab === "issued" && previewSvg && <Panel title="Card preview" description={previewTitle} action={<Button size="sm" onClick={printPreview}>Open print preview</Button>}><div className="app-panel__body"><PrintableIdCard svg={previewSvg} title={previewTitle} /></div></Panel>}

      {activeTab === "issued" && (canIssue || canRequestReplacement || canExport) && <Panel title="Issued cards" description="Cardholder details and status are scoped to this institution." action={canExport ? <Button size="sm" variant="secondary" onClick={() => void downloadBatch()} disabled={busy || selectedCount === 0}>Download PDF ({selectedCount})</Button> : undefined}>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead><tr className="border-b border-[var(--color-border-divider)] text-[var(--color-text-muted)]"><th className="p-2">Select</th><th className="p-2">Card number</th><th className="p-2">Cardholder</th><th className="p-2">Profile</th><th className="p-2">Status</th><th className="p-2">Expiry</th><th className="p-2">Actions</th></tr></thead>
            <tbody>{cards.map(card => <tr key={card.issuanceId} className="border-b border-[var(--color-border-divider)]">
              <td className="p-2"><input aria-label={`Select ${card.cardNumber}`} type="checkbox" disabled={card.status!=="ACTIVE" || (!!card.expiryDate && card.expiryDate < new Date().toISOString().slice(0,10))} checked={selectedIds.includes(card.issuanceId)} onChange={e => setSelectedIds(ids => e.target.checked ? [...ids, card.issuanceId] : ids.filter(id => id !== card.issuanceId))} /></td>
              <td className="p-2 font-medium">{card.cardNumber}</td><td className="p-2">{card.fullName}</td><td className="p-2">{card.profileCode}</td><td className="p-2">{idCardStatusLabel(card.status)}</td><td className="p-2">{card.expiryDate ?? "No expiry"}</td>
              <td className="p-2"><div className="flex flex-wrap gap-2">
                <Button size="sm" variant="secondary" onClick={() => void showCard(card)}>Preview</Button>
                {canExport && <Button size="sm" variant="secondary" onClick={() => void downloadSinglePdf(card)} busy={busy}>Download PDF</Button>}
                {(canRequestReplacement || canProcessReplacement) && card.status === "ACTIVE" && <Button size="sm" variant="secondary" onClick={() => void requestReplacement(card)}>Report lost or damaged / reissue</Button>}
                {canRevoke && card.status === "ACTIVE" && <Button size="sm" variant="danger" onClick={() => void revoke(card)}>Revoke</Button>}
              </div></td>
            </tr>)}
            {cards.length === 0 && <tr><td colSpan={7} className="p-4 text-center text-[var(--color-text-muted)]">No identity cards are available for this institution yet. Issue cards for eligible students or staff, or contact your Admin if existing cards are missing.</td></tr>}</tbody>
          </table>
        </div>
      </Panel>}

      {activeTab === "replacements" && canProcessReplacement && <Panel title="Replacement request queue" description="Approve or reject replacement requests after the backend revalidates the paid, non-void fee receipt.">
        <div className="space-y-3">
          {replacements.map(request => <div key={request.replacementId} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-[var(--color-border-divider)] p-3">
            <div><p className="font-medium">Identity-card replacement request</p><p className="text-sm text-[var(--color-text-muted)]">{request.reason} · {idCardStatusLabel(request.status)}</p></div>
            {request.status === "REQUESTED" && <div className="flex gap-2"><Button size="sm" onClick={() => void decideReplacement(request, true)} busy={busy}>Approve</Button><Button size="sm" variant="danger" onClick={() => void decideReplacement(request, false)} busy={busy}>Reject</Button></div>}
          </div>)}
          {replacements.length === 0 && <p className="text-sm text-[var(--color-text-muted)]">No replacement requests are waiting for review. Submit a request with the paid receipt details, or contact your Admin if a request is missing.</p>}
        </div>
      </Panel>}

    </main>
  );
}

function messageOf(error: unknown, fallback: string) {
  return (error as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback;
}

function downloadBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url; link.download = filename; document.body.appendChild(link); link.click(); link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
