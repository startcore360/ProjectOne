import { useCallback, useEffect, useState, type FormEvent } from "react";
import api from "../../../services/axios";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useAppSelector } from "../../../store/hooks";
import DesignStudio, { type StudioResult } from "../designer/DesignStudio";
import SavedDesigns from "../designer/SavedDesigns";
import PrintableCertificate from "../components/PrintableCertificate";
import {
  Form,
  Button, EmptyState, ErrorState, Notice, PageHeader, Panel, SearchBox, SelectField, SkeletonCard, SkeletonText, StatusBadge, Tabs,
  TextAreaField, TextField, humanizeStatus, useReasonDialog,
} from "../../../design-system/components";
import { feedback, useConfirm, useInstitutions } from "../../../hooks";
import { institutionService, type DepartmentItem } from "../../institution-admin/api/institutionService";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { StudentPicker } from "../../students/components/StudentPicker";
import { documentsApi, type CertificateIssuance, type CertificatePrepared, type CertificateRequest, type CertificateTemplate, type CertificateVerification, type RequestableStudent } from "../api/documentsApi";
import "./documents.css";
import { formatDateTime, formatDay } from "../../../utils/dateUtils";

// Plain sentence for a failed request: the server's own sentence when it wrote one for people, else ours.
const forStudent = (name?: string | null, classLabel?: string | null) => name ? `${name}${classLabel ? ` (${classLabel})` : ""}` : "";
const messageOf = (error: unknown, fallback: string) => feedback.formError(error, fallback);

export default function CertificateRequestPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const { can } = useTenantAccess();
  const { ask, dialog } = useReasonDialog();
  const { confirm, dialog: confirmDialog } = useConfirm();
  const canRequest = can("CERTIFICATE_REQUEST"), canApprove = can("CERTIFICATE_APPROVE");
  const canPrepare = can("CERTIFICATE_PREPARE"), canTemplate = can("CERTIFICATE_TEMPLATE_MANAGE");
  const canOverride = can("NO_DUES_OVERRIDE"), canRevoke = can("CERTIFICATE_REVOKE");
  const canDepartmentClearance = can("DEPARTMENT_EQUIPMENT_CLEARANCE_MANAGE");
  // Staff search for any student; a student or parent picks from their own linked records.
  const canSearchStudents = can("STUDENT_SEARCH");
  const [myStudents, setMyStudents] = useState<RequestableStudent[]>([]);
  const canViewInternal = canRequest || canApprove || canPrepare || canTemplate || canOverride || canRevoke || canDepartmentClearance;
  const [institutionId, setInstitutionId] = useState(""), [studentId, setStudentId] = useState("");
  const [yearEndStudentId, setYearEndStudentId] = useState("");
  const [yearEndDetails, setYearEndDetails] = useState("End-of-year transfer");
  const [yearEndOverrideReason, setYearEndOverrideReason] = useState("");
  const [withdrawalReasons, setWithdrawalReasons] = useState<Record<string, string>>({});
  // Chosen by name, never typed: the institution list and, for the clearance form, that institution's departments.
  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenantId);
  const [departments, setDepartments] = useState<DepartmentItem[]>([]);
  const isCollege = institutions.find((item) => item.institutionId === institutionId)?.institutionType === "COLLEGE";
  const clearanceAuthority = isCollege ? "Dean or HOD" : "Principal";
  const [error, setError] = useState(""), [notice, setNotice] = useState(""), [busy, setBusy] = useState(false);
  const [listLoading, setListLoading] = useState(false);
  // Messages shown next to the field the server (or our own check) complained about.
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const clearField = (name: string) => setFieldErrors((old) => { if (!old[name]) return old; const next = { ...old }; delete next[name]; return next; });

  useEffect(() => {
    if (!tenantId || !canRequest || canSearchStudents) return;
    let active = true;
    documentsApi.requestableStudents(tenantId).then((rows) => {
      if (!active) return;
      setMyStudents(rows);
      if (rows.length === 1) { setStudentId(rows[0].studentId); setInstitutionId(rows[0].institutionId); }
    }).catch(() => { if (active) setError("We could not load your student records. Try again, or contact your Admin."); });
    return () => { active = false; };
  }, [tenantId, canRequest, canSearchStudents]);
  useEffect(() => {
    if (!tenantId || !institutionId) { setDepartments([]); return; }
    let active = true;
    institutionService.listDepartments(tenantId, institutionId).then((rows) => { if (active) setDepartments(rows); }).catch(() => { if (active) setDepartments([]); });
    return () => { active = false; };
  }, [tenantId, institutionId]);
  const [departmentId, setDepartmentId] = useState(""), [clearanceStudentId, setClearanceStudentId] = useState("");
  const [outstandingItems, setOutstandingItems] = useState("0"), [clearanceNotes, setClearanceNotes] = useState("");
  const [templateId, setTemplateId] = useState(""), [reason, setReason] = useState("");
  const [templates, setTemplates] = useState<CertificateTemplate[]>([]);
  const [requests, setRequests] = useState<CertificateRequest[]>([]);
  const [issuances, setIssuances] = useState<CertificateIssuance[]>([]);
  // One job per tab, so the page is no longer one very long stack of forms.
  const [tab, setTab] = useState("queue");
  const [search, setSearch] = useState("");
  const [prepared, setPrepared] = useState<CertificatePrepared | null>(null);
  // The design screen: closed, a new design, or a saved one being changed.
  const [studio, setStudio] = useState<{ template: CertificateTemplate | null } | null>(null);
  const [printHtml, setPrintHtml] = useState(""), [printTitle, setPrintTitle] = useState("");
  const [verificationCode, setVerificationCode] = useState("");
  const [verification, setVerification] = useState<CertificateVerification | null>(null);
  const [verifyError, setVerifyError] = useState("");

  const load = useCallback(async () => {
    if (!tenantId || !institutionId.trim()) return;
    setBusy(true); setListLoading(true); setError("");
    try {
      const tasks: Promise<unknown>[] = [];
      if (canRequest || canPrepare || canTemplate) tasks.push(documentsApi.certificateTemplates(tenantId, institutionId).then(setTemplates));
      if (canRequest || canApprove || canPrepare || canOverride) tasks.push(documentsApi.certificateRequests(tenantId, institutionId).then(setRequests));
      if (canPrepare || canRevoke || canRequest) tasks.push(documentsApi.certificateIssuances(tenantId, institutionId).then(setIssuances));
      await Promise.all(tasks);
    } catch (e) { setError(messageOf(e, "We could not load the certificate records. Check your institution access and connection, then try again.")); }
    finally { setBusy(false); setListLoading(false); }
  }, [tenantId, institutionId, canRequest, canApprove, canPrepare, canTemplate, canOverride, canRevoke]);
  useEffect(() => { setTemplates([]); setRequests([]); setIssuances([]); setStudio(null); }, [institutionId]);
  // Records appear as soon as an institution is known; the button only refreshes them.
  useEffect(() => { if (canViewInternal) void load(); }, [load, canViewInternal]);

  function begin(keepNotice = false) { setBusy(true); setError(""); setFieldErrors({}); if (!keepNotice) setNotice(""); }
  function fail(e: unknown, fallback: string) { setFieldErrors(feedback.fieldErrors(e)); setError(messageOf(e, fallback)); }

  async function saveDesign(result: StudioResult) {
    if (!tenantId) return;
    const template = studio?.template;
    const body = { type: result.certificateType, name: result.name, designJson: result.designJson };
    if (template) await documentsApi.updateCertificateTemplate(tenantId, template.certificateTemplateId, template.rowVersion, body);
    else setTemplateId((await documentsApi.createCertificateTemplate(tenantId, institutionId, body)).certificateTemplateId);
    setStudio(null); setError("");
    setNotice(template ? "Design saved. New certificates will use it. Certificates already issued keep their old look." : "Design saved. Choose it when you request a certificate.");
    await load();
  }
  async function changeDesign(work: () => Promise<unknown>, done: string) {
    begin();
    try { await work(); setNotice(done); await load(); }
    catch (err) { fail(err, "The design was not changed. Reload the page and try again."); } finally { setBusy(false); }
  }
  const templateBody = (t: CertificateTemplate) => ({ type: t.type, name: t.name, templateHtml: t.templateHtml || null, designJson: t.designJson ?? null });
  async function downloadPdf(i: CertificateIssuance) {
    if (!tenantId) return; begin();
    try {
      const address = URL.createObjectURL(await documentsApi.certificatePdf(tenantId, i.issuanceId));
      const link = document.createElement("a");
      link.href = address; link.download = `${i.certificateNumber}.pdf`; link.click();
      window.setTimeout(() => URL.revokeObjectURL(address), 60_000);
    } catch (err) {
      // An older HTML certificate has no PDF. The error arrives as a file, so say what to do in our own words.
      const status = (err as { response?: { status?: number } })?.response?.status;
      setError(status === 422 ? "This certificate uses the older design, which has no PDF. Use Print instead." : messageOf(err, "The PDF could not be prepared. Try again."));
    } finally { setBusy(false); }
  }
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault(); if (!tenantId) return; begin();
    try {
      const r = await documentsApi.requestCertificate(tenantId, { studentId, templateId, reason });
      setNotice(r.status === "NO_DUES_PENDING"
        ? "Request saved. Unpaid fees, library or transport dues, or a missing department clearance, block issuing. Clear the listed items or ask the authorised " + clearanceAuthority + " to record an override with a reason."
        : "Certificate request submitted. Follow its status in the request list.");
      setReason(""); await load();
    } catch (err) { fail(err, "The certificate request could not be submitted. Check the student, design and reason, then try again."); } finally { setBusy(false); }
  }
  async function requestYearEndTransfer(e: FormEvent<HTMLFormElement>) {
    e.preventDefault(); if (!tenantId) return; begin();
    try {
      const response = await api.post<{ status: string; message?: string }>(`/tenants/${tenantId}/students/${yearEndStudentId}/year-end-transfer-certificate`, {
        details: yearEndDetails.trim(), noDuesOverrideReason: yearEndOverrideReason.trim() || null,
      });
      setNotice(response.data.message ?? (response.data.status === "NO_DUES_PENDING" ? "The transfer certificate is on hold until dues are cleared or an override is recorded." : "Transfer-certificate request added to Certificates."));
      setYearEndDetails("End-of-year transfer"); setYearEndOverrideReason(""); await load();
    } catch (err) { fail(err, "The transfer-certificate request was not submitted. Check the student and transfer details, then try again."); } finally { setBusy(false); }
  }
  async function applyYearEndWithdrawal(r: CertificateRequest) {
    if (!tenantId) return;
    const why = (withdrawalReasons[r.certificateRequestId] ?? "").trim();
    if (!why) { setError("Enter a year-end withdrawal reason before applying the change."); return; }
    const go = await confirm({ title: "Apply the year-end withdrawal?", message: "This changes the student's record after the transfer certificate was issued. Your reason is saved.", confirmLabel: "Apply withdrawal" });
    if (!go) return;
    begin();
    try {
      const response = await api.post<{ message?: string }>(`/tenants/${tenantId}/certificate-requests/${r.certificateRequestId}/year-end-withdrawal`, { reason: why });
      setNotice(response.data.message ?? "Year-end withdrawal applied. The issued transfer certificate stays in Certificates."); await load();
    } catch (err) { fail(err, "The year-end withdrawal was not applied. Check that the transfer certificate is issued and dues are clear, then try again."); } finally { setBusy(false); }
  }
  async function approve(r: CertificateRequest) {
    if (!tenantId) return;
    const who = forStudent(r.studentName, r.classLabel);
    const go = await confirm({ title: "Approve this certificate request?", message: who ? `Certificate for ${who}. Dues are checked again when it is issued.` : "Dues are checked again when the certificate is issued.", confirmLabel: "Approve", confirmTone: "primary" });
    if (!go) return; begin();
    try {
      const result = await documentsApi.approveCertificate(tenantId, r.certificateRequestId);
      setNotice(result.status === "NO_DUES_PENDING"
        ? "The request was not approved because some fee, library, transport or department items are still open. Clear them and try again, or contact the authorised " + clearanceAuthority + "."
        : "Certificate request approved. Dues are checked again when the certificate is issued.");
      await load();
    } catch (err) { fail(err, "The certificate request could not be approved. Check the approval rule and any open dues, then try again."); } finally { setBusy(false); }
  }
  async function reject(r: CertificateRequest) {
    if (!tenantId) return;
    const why = await ask({ title: "Reject this certificate request", description: "The reason is recorded and the requester can read it.", label: "Reason for rejecting", confirmLabel: "Reject request", confirmTone: "danger" });
    if (!why) return; begin();
    try { await documentsApi.rejectCertificate(tenantId, r.certificateRequestId, why.trim()); setNotice("Certificate request rejected. The requester can read the reason in the request list."); await load(); }
    catch (err) { fail(err, "The request was not rejected. Check that it is still pending, then try again."); } finally { setBusy(false); }
  }
  async function prepare(r: CertificateRequest) {
    if (!tenantId) return;
    const who = forStudent(r.studentName, r.classLabel);
    const go = await confirm({ title: "Issue this certificate?", message: (who ? `For ${who}. ` : "") + "A certificate number is created and the request is closed. Dues are checked one last time.", confirmLabel: "Issue certificate", confirmTone: "primary" });
    if (!go) return; begin();
    try {
      const result = await documentsApi.prepareCertificate(tenantId, r.certificateRequestId);
      setPrepared(result); setVerificationCode(result.verificationCode);
      setNotice(`Certificate ${result.certificateNumber} was issued. Keep the verification code and use the Verify tab to check it.`);
      try { const html = await documentsApi.printCertificate(tenantId, result.certificateIssuanceId); setPrintHtml(html); setPrintTitle(result.certificateNumber); }
      catch { setNotice(`Certificate ${result.certificateNumber} was issued, but the printable copy could not be prepared. Use Print from the issued list to try again.`); }
      await load();
    } catch (err) { fail(err, "The certificate was not issued. Check that the request is approved and dues are clear or overridden, then try again."); } finally { setBusy(false); }
  }
  async function override(r: CertificateRequest) {
    if (!tenantId) return;
    const why = await ask({ title: "Override the No-Dues check", description: "Use this only when the outstanding items are cleared another way. Your reason goes into the audit trail.", label: "Reason for the override", confirmLabel: "Record override" });
    if (!why) return; begin();
    try { await documentsApi.overrideNoDues(tenantId, r.certificateRequestId, why.trim()); setNotice("The override was recorded with your reason. Check clearance again and then issue the certificate."); await load(); }
    catch (err) { fail(err, "The override could not be recorded. Check that you have the authority and gave a reason, then try again."); } finally { setBusy(false); }
  }
  async function revoke(i: CertificateIssuance) {
    if (!tenantId) return;
    const why = await ask({ title: "Revoke this certificate", description: "Its public verification will show as no longer valid. The reason is recorded.", label: "Reason for revoking", confirmLabel: "Revoke certificate", confirmTone: "danger" });
    if (!why) return; begin();
    try { await documentsApi.revokeCertificate(tenantId, i.issuanceId, why.trim()); setNotice("The certificate was revoked. Public verification now shows it as no longer valid."); await load(); }
    catch (err) { fail(err, "The certificate could not be revoked. Check your permission and give a reason, then try again."); } finally { setBusy(false); }
  }
  async function print(i: CertificateIssuance) {
    if (!tenantId) return; begin(true);
    try { setPrintHtml(await documentsApi.printCertificate(tenantId, i.issuanceId)); setPrintTitle(i.certificateNumber); }
    catch (err) { fail(err, "The printable certificate could not be prepared. Check that the certificate is issued, then try again."); } finally { setBusy(false); }
  }
  async function recordDepartmentClearance(e: FormEvent<HTMLFormElement>) {
    e.preventDefault(); if (!tenantId) return; begin();
    try {
      const result = await documentsApi.recordDepartmentClearance(tenantId, { institutionId, departmentId, studentId: clearanceStudentId, outstandingItems: Number(outstandingItems), notes: clearanceNotes }) as { status?: string } | undefined;
      setNotice(`Department equipment clearance was recorded as ${humanizeStatus(String(result?.status ?? "saved"))}. Check dues again before issuing a certificate.`);
      setClearanceNotes(""); setOutstandingItems("0");
    } catch (err) { fail(err, "The clearance was not recorded. Check the student, department and number of items, then try again."); } finally { setBusy(false); }
  }
  async function verify() {
    setBusy(true); setError(""); setVerification(null); setVerifyError("");
    try { setVerification(await documentsApi.verifyCertificate(verificationCode.trim())); }
    catch (err) {
      // Shown inside this panel. Before, an unknown code showed nothing next to the form (QA-015).
      const status = (err as { response?: { status?: number } })?.response?.status;
      setVerifyError(status === 404
        ? "No certificate has this number or code. Check it for typing mistakes and try again."
        : messageOf(err, "The certificate could not be verified. Check the code and try again."));
    } finally { setBusy(false); }
  }

  if (!tenantId) return <div className="app-page"><SkeletonCard><SkeletonText height="1.25rem" width="30%" /><SkeletonText lines={2} /></SkeletonCard></div>;
  const templateOf = (id: string) => templates.find((t) => t.certificateTemplateId === id);
  const requestBlocker = !institutionId ? "Choose an institution first." : !studentId ? "Choose a student." : !templateId ? "Choose a certificate design." : !reason.trim() ? "Write the reason." : "";
  const term = search.trim().toLowerCase();
  const matches = (...words: Array<string | null | undefined>) => !term || words.join(" ").toLowerCase().includes(term);
  const shownRequests = requests.filter((r) => matches(r.studentName, r.classLabel, r.reason, templateOf(r.templateId)?.name));
  const shownIssuances = issuances.filter((i) => matches(i.studentName, i.classLabel, i.certificateNumber));
  const refresh = <Button variant="secondary" size="sm" onClick={() => void load()} busy={busy} disabled={!institutionId.trim()}>Refresh certificates</Button>;
  return <div className="app-page">
    {dialog}
    {confirmDialog}
    <PageHeader title="Certificates" description="Request, approve and issue official certificates, such as transfer and bonafide certificates. A certificate is issued only after fees, library and transport dues, plus applicable departmental clearance, are checked. Anyone can verify an issued certificate with its number or code."
      actions={institutions.length === 1 ? refresh : undefined} />
    {!canViewInternal && <Notice tone="warning">You do not have permission to manage certificates. You can still verify a certificate below. Ask your Admin for certificate access if you need to request or issue one.</Notice>}
    {Boolean(institutionsError) && (
      <ErrorState title="Institutions did not load" message="We could not load your institutions. Check your connection and try again."
        action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
    )}
    {error && <Notice tone="danger">{error}</Notice>}
    {notice && <Notice tone={/not approved|on hold|not applied|still open/i.test(notice) ? "warning" : "success"}>{notice}</Notice>}
    {institutions.length === 1
      // One school or college: nothing to choose. The picker still selects it and tells screen readers which.
      ? <InstitutionPicker id="certificate-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
      : <Panel title="Institution">
        <div className="app-panel__body docs-toolbar">
          <div className="docs-toolbar__grow"><InstitutionPicker id="certificate-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} /></div>
          <div className="docs-form-actions">
            {refresh}
            {!institutionId.trim() && <p className="eds-field__hint">Choose an institution first.</p>}
          </div>
        </div>
      </Panel>}
    <Tabs ariaLabel="Certificate sections" activeId={tab} onChange={setTab} items={[
      { id: "queue", label: "Requests and issued" },
      ...(canRequest ? [{ id: "request", label: "New request" }] : []),
      ...(canTemplate ? [{ id: "templates", label: "Designs" }] : []),
      ...(canDepartmentClearance ? [{ id: "clearance", label: "Clearance" }] : []),
      { id: "verify", label: "Verify a certificate" },
    ]} />
    {tab === "templates" && canTemplate && (studio
      ? <DesignStudio key={studio.template?.certificateTemplateId ?? "new"} tenantId={tenantId} institutionId={institutionId} kind="CERTIFICATE" canTryReal={(canPrepare || canRequest) && canSearchStudents} onClose={() => setStudio(null)} onSave={saveDesign}
          start={studio.template ? { name: studio.template.name, designJson: studio.template.designJson ?? "", certificateType: studio.template.type } : null} />
      : <SavedDesigns tenantId={tenantId} institutionId={institutionId} kind="CERTIFICATE" loading={listLoading} busy={busy}
          designs={templates.map((t) => ({ id: t.certificateTemplateId, name: t.name, about: humanizeStatus(t.type), active: t.status === "ACTIVE", version: t.rowVersion, designJson: t.designJson ?? "", certificateType: t.type }))}
          onNew={() => { begin(); setBusy(false); setStudio({ template: null }); }}
          onEdit={({ id }) => { begin(); setBusy(false); setStudio({ template: templateOf(id) ?? null }); }}
          onCopy={({ id }) => { const t = templateOf(id)!;
            void changeDesign(() => documentsApi.createCertificateTemplate(tenantId, institutionId, { ...templateBody(t), name: `${t.name.slice(0, 92)} (copy)` }), "Copy made. Press Change on it to make it your own."); }}
          onSwitch={({ id, active }) => { const t = templateOf(id)!;
            void changeDesign(() => documentsApi.updateCertificateTemplate(tenantId, id, t.rowVersion, { ...templateBody(t), active: !active }),
              active ? "Design switched off. It can no longer be chosen for new requests." : "Design switched on."); }} />)}
    {tab === "clearance" && canDepartmentClearance && <Panel title={isCollege ? "Department equipment clearance" : "Items to return"} description={isCollege ? "Each active college department must record zero outstanding equipment before automated No-Dues can clear." : "Each active department must record zero items still to be returned by the student (for example lab kit or sports gear) before the No-Dues check can clear."}>
      <Form className="app-form-grid" onSubmit={recordDepartmentClearance} noValidate>
        <SelectField id="clearance-department" label="Department" required value={departmentId} error={fieldErrors.departmentId} onChange={(e) => setDepartmentId(e.target.value)}>
          <option value="">Choose a department</option>{departments.map((item) => <option key={item.departmentId} value={item.departmentId}>{item.departmentName}</option>)}
        </SelectField>
        <StudentPicker id="clearance-student" tenantId={tenantId ?? ""} institutionId={institutionId || undefined} required value={clearanceStudentId} onChange={(id) => setClearanceStudentId(id)} />
        <TextField id="clearance-items" label={isCollege ? "Outstanding equipment items" : "Items still to return"} type="number" min="0" max="10000" value={outstandingItems} error={fieldErrors.outstandingItems} onChange={(e) => setOutstandingItems(e.target.value)} />
        <div className="docs-span-all"><TextAreaField id="clearance-notes" label="Notes" maxLength={2000} value={clearanceNotes} error={fieldErrors.notes} onChange={(e) => setClearanceNotes(e.target.value)} /></div>
        <div className="docs-form-actions">
          <Button type="submit" busy={busy} disabled={!institutionId || !departmentId || !clearanceStudentId}>Save department clearance</Button>
          {(!institutionId || !departmentId || !clearanceStudentId) && <p className="eds-field__hint">Choose an institution, a department and a student.</p>}
        </div>
      </Form>
    </Panel>}
    {tab === "request" && canRequest && <Panel title="Request a certificate" description={"Every request waits until Fees, Library and Transport confirm there are no dues, and department clearance is checked where it applies. This is checked again at approval and at issue. The authorised " + clearanceAuthority + " can override with a reason."}>
      <Form className="app-form-grid" onSubmit={submit} noValidate>
        {canSearchStudents
          ? <StudentPicker id="request-student" tenantId={tenantId ?? ""} institutionId={institutionId || undefined} required value={studentId} onChange={(id) => setStudentId(id)} />
          : <SelectField id="request-student" label="Student" required value={studentId} error={fieldErrors.studentId} onChange={(e) => { setStudentId(e.target.value); const chosen = myStudents.find((item) => item.studentId === e.target.value); if (chosen) setInstitutionId(chosen.institutionId); }}>
            <option value="">Choose a student</option>{myStudents.map((item) => <option key={item.studentId} value={item.studentId}>{item.studentName} · {item.institutionName}</option>)}
          </SelectField>}
        <SelectField id="request-template" label="Certificate design" required value={templateId} error={fieldErrors.templateId} onChange={(e) => { setTemplateId(e.target.value); clearField("templateId"); }}>
          <option value="">Select a design</option>{templates.filter((t) => t.status === "ACTIVE").map((t) => <option key={t.certificateTemplateId} value={t.certificateTemplateId}>{t.name} · {humanizeStatus(t.type)}</option>)}
        </SelectField>
        <div className="docs-span-all"><TextAreaField id="request-reason" label="Reason" required maxLength={1000} value={reason} error={fieldErrors.reason} onChange={(e) => { setReason(e.target.value); clearField("reason"); }} /></div>
        <div className="docs-form-actions">
          <Button type="submit" busy={busy} disabled={Boolean(requestBlocker)}>Submit request</Button>
          {requestBlocker && <p className="eds-field__hint">{requestBlocker}</p>}
        </div>
      </Form>
    </Panel>}
    {tab === "request" && canRequest && canSearchStudents && <Panel title="Year-end transfer certificate" description="This creates a transfer-certificate request in the normal approval and issuing steps. Unpaid fees, library fines or transport charges block issuing unless an override is recorded with a reason.">
      <Form className="app-form-grid" onSubmit={requestYearEndTransfer} noValidate>
        <StudentPicker id="year-end-transfer-student" tenantId={tenantId ?? ""} institutionId={institutionId || undefined} required value={yearEndStudentId} onChange={setYearEndStudentId} />
        <div className="docs-span-all"><TextAreaField id="year-end-details" label="Transfer or withdrawal details" required maxLength={1000} value={yearEndDetails} error={fieldErrors.details} onChange={(e) => setYearEndDetails(e.target.value)} /></div>
        {canOverride && <div className="docs-span-all"><TextAreaField id="year-end-override" label="Override reason (only if dues are outstanding)" maxLength={1000} value={yearEndOverrideReason} error={fieldErrors.noDuesOverrideReason} onChange={(e) => setYearEndOverrideReason(e.target.value)} /></div>}
        <div className="docs-form-actions">
          <Button type="submit" busy={busy} disabled={!institutionId || !yearEndStudentId || !yearEndDetails.trim()}>Request transfer certificate</Button>
          {(!institutionId || !yearEndStudentId || !yearEndDetails.trim()) && <p className="eds-field__hint">Choose an institution and a student, and describe the transfer.</p>}
        </div>
      </Form>
    </Panel>}
    {tab === "queue" && prepared && <Panel title="Verification code">
      <div className="app-panel__body">
        <p className="docs-code">{prepared.verificationCode}</p>
        <div className="docs-item__actions">
          <Button size="sm" variant="secondary" onClick={() => void navigator.clipboard.writeText(prepared.verificationCode)}>Copy code</Button>
          <a className="eds-button eds-button--tertiary eds-button--sm" href={`/verify/certificate?code=${encodeURIComponent(prepared.verificationCode)}`} target="_blank" rel="noreferrer">Public verification</a>
        </div>
      </div>
    </Panel>}
    {tab === "queue" && printHtml && <PrintableCertificate html={printHtml} title={printTitle} />}
    {tab === "queue" && (requests.length > 0 || issuances.length > 0) && <SearchBox label="Find" placeholder="Student name or certificate number" value={search} onChange={setSearch} />}
    {tab === "queue" && (canRequest || canApprove || canPrepare || canOverride) && <Panel title="Certificate requests" description="Students and parents raise requests. An approver approves a request here, then Prepare / issue creates the certificate. Nobody can approve their own request.">
      <div className="app-panel__body">
        {listLoading && requests.length === 0 ? (
          <div role="status" aria-label="Loading certificate requests"><SkeletonText lines={3} height="3rem" /></div>
        ) : requests.length === 0 ? (
          <EmptyState icon="file-text" title="No certificate requests yet" description="A request appears here after a student or parent submits it." />
        ) : shownRequests.length === 0 ? (
          <p className="app-hint">No request matches your search.</p>
        ) : <ul className="docs-list">{shownRequests.map((r) => {
          let blockers: Array<{ source?: string; code?: string; description?: string }> = [];
          try { blockers = JSON.parse(r.duesJson) as typeof blockers; } catch { /* show request status only */ }
          const template = templateOf(r.templateId);
          return <li key={r.certificateRequestId} className="docs-item">
            <div className="docs-item__main">
              <p className="docs-item__title">{template?.name ?? "Certificate request"}</p>
              {r.studentName && <p className="docs-item__meta">Student: {forStudent(r.studentName, r.classLabel)}</p>}
              <p className="docs-item__meta">{r.reason}</p>
              <div><StatusBadge value={r.status} label={r.status === "NO_DUES_PENDING" ? "Dues still open" : undefined} /></div>
              {r.rejectionReason && <p className="docs-item__problem">Rejection reason: {r.rejectionReason}</p>}
              {r.noDuesOverrideAt && <p className="docs-item__meta">No-Dues overridden on {formatDay(r.noDuesOverrideAt)}{r.noDuesOverrideReason ? `. Reason: ${r.noDuesOverrideReason}` : ""}.{blockers.length > 0 && " The dues listed below were still open then."}</p>}
              {blockers.length > 0 && <ul className="docs-blockers">{blockers.map((x, i) => <li key={`${x.source}-${x.code}-${i}`}>{x.source}: {x.description}</li>)}</ul>}
            </div>
            <div className="docs-item__actions">
              {canApprove && ["REQUESTED", "NO_DUES_PENDING"].includes(r.status) && <Button size="sm" onClick={() => void approve(r)} busy={busy}>Approve</Button>}
              {canApprove && ["REQUESTED", "NO_DUES_PENDING", "APPROVED"].includes(r.status) && <Button size="sm" variant="danger" onClick={() => void reject(r)} busy={busy}>Reject</Button>}
              {canOverride && r.status === "NO_DUES_PENDING" && <Button size="sm" variant="secondary" onClick={() => void override(r)} busy={busy}>Override No-Dues</Button>}
              {canPrepare && r.status === "APPROVED" && <Button size="sm" onClick={() => void prepare(r)} busy={busy}>Prepare / issue</Button>}
              {canPrepare && r.status === "ISSUED" && template?.type === "TRANSFER_CERTIFICATE" && <>
                <TextField id={`withdrawal-${r.certificateRequestId}`} label="Year-end withdrawal reason" value={withdrawalReasons[r.certificateRequestId] ?? ""} onChange={(e) => setWithdrawalReasons((v) => ({ ...v, [r.certificateRequestId]: e.target.value }))} />
                <Button size="sm" variant="danger" onClick={() => void applyYearEndWithdrawal(r)} busy={busy} disabled={!(withdrawalReasons[r.certificateRequestId] ?? "").trim()}>Apply year-end withdrawal</Button>
              </>}
            </div>
          </li>;
        })}</ul>}
      </div>
    </Panel>}
    {tab === "queue" && (canPrepare || canRevoke || canRequest) && <Panel title="Issued certificates">
      <div className="app-panel__body">
        {issuances.length === 0 ? (
          <EmptyState icon="file-text" title="No certificates issued yet" description="Approve a request and issue it, and the certificate will be listed here." />
        ) : shownIssuances.length === 0 ? (
          <p className="app-hint">No certificate matches your search.</p>
        ) : <ul className="docs-list">{shownIssuances.map((i) => <li key={i.issuanceId} className="docs-item">
          <div className="docs-item__main">
            <p className="docs-item__title">{i.certificateNumber}</p>
            {i.studentName && <p className="docs-item__meta">Student: {forStudent(i.studentName, i.classLabel)}</p>}
            <p className="docs-item__meta">Issued {formatDateTime(i.issuedAt)}</p>
            <div><StatusBadge value={i.revokedAt ? "REVOKED" : "ACTIVE"} label={i.revokedAt ? "Revoked" : "Valid"} /></div>
          </div>
          <div className="docs-item__actions">
            {(canPrepare || canRequest) && <Button size="sm" variant="secondary" onClick={() => void print(i)} busy={busy}>Print</Button>}
            {(canPrepare || canRequest) && <Button size="sm" variant="secondary" onClick={() => void downloadPdf(i)} busy={busy}>Download PDF</Button>}
            {canRevoke && !i.revokedAt && <Button size="sm" variant="danger" onClick={() => void revoke(i)} busy={busy}>Revoke</Button>}
          </div>
        </li>)}</ul>}
      </div>
    </Panel>}
    {tab === "verify" && <Panel title="Verify a certificate" description="Enter the certificate number or the verification code. Only the status and a few public details are shown.">
      <div className="app-panel__body docs-toolbar">
        <div className="docs-toolbar__grow"><TextField id="verify-code" label="Certificate number or verification code" placeholder="For example CERT-2026-12-15-3E41223B" value={verificationCode} onChange={(e) => setVerificationCode(e.target.value)} /></div>
        <div className="docs-form-actions"><Button variant="secondary" onClick={() => void verify()} busy={busy} disabled={!verificationCode.trim()}>Verify</Button>
          {!verificationCode.trim() && <p className="eds-field__hint">Enter the certificate number or code first.</p>}</div>
      </div>
      {verifyError && <div className="app-panel__body"><Notice tone="danger">{verifyError}</Notice></div>}
      {verification && <div className="app-panel__body"><dl className="docs-facts">
        <div><dt>Status</dt><dd><StatusBadge value={verification.status === "VALID" ? "ACTIVE" : "REVOKED"} label={verification.status === "VALID" ? "Valid" : "Revoked"} /></dd></div>
        <div><dt>Type</dt><dd>{humanizeStatus(verification.certificateType)}</dd></div>
        <div><dt>Student</dt><dd>{verification.studentName}</dd></div>
        <div><dt>Programme</dt><dd>{verification.programName}</dd></div>
        <div><dt>Institution</dt><dd>{verification.institutionName}</dd></div>
        <div><dt>Issued</dt><dd>{formatDateTime(verification.issuedAt)}</dd></div>
      </dl></div>}
    </Panel>}
  </div>;
}
