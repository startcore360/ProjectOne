import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import Button from "../../../design-system/components/Button";
import api from "../../../services/axios";
import PageHeader from "../../../design-system/components/PageHeader";
import { Panel } from "../../../design-system/components/Panel";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useAppSelector } from "../../../store/hooks";
import PrintableCertificate from "../components/PrintableCertificate";
import { SelectField, Tabs, useReasonDialog } from "../../../design-system/components";
import { institutionService, type DepartmentItem, type InstitutionItem } from "../../institution-admin/api/institutionService";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { StudentPicker } from "../../students/components/StudentPicker";
import { documentsApi, type CertificateIssuance, type CertificatePrepared, type CertificateRequest, type CertificateTemplate, type CertificateVerification, type RequestableStudent } from "../api/documentsApi";

const inputClass = "w-full rounded-lg border border-[var(--color-border-control)] bg-[var(--color-bg-input)] px-3 py-2 text-sm text-[var(--color-text)]";
const labelClass = "mb-1 block text-sm font-medium text-[var(--color-text)]";
const defaultTemplate = `<main style="font-family:Georgia,serif;max-width:760px;margin:48px auto;padding:48px;border:8px double #1e3a8a;text-align:center;color:#172554"><h1>OFFICIAL CERTIFICATE</h1><h2>{{institutionName}}</h2><p>This certifies</p><h1>{{studentName}}</h1><p>{{academicGroupLabel}}: {{academicGroup}}</p><p>{{certificateType}} · {{certificateNumber}}</p><p>Issued: {{issueDate}}</p><p>{{verificationUrl}}</p></main>`;

export default function CertificateRequestPage() {
  const tenantId = useAppSelector(s => s.auth.user?.tenantId);
  const { can } = useTenantAccess();
  const { ask, dialog } = useReasonDialog();
  const canRequest = can("CERTIFICATE_REQUEST"), canApprove = can("CERTIFICATE_APPROVE");
  const canPrepare = can("CERTIFICATE_PREPARE"), canTemplate = can("CERTIFICATE_TEMPLATE_MANAGE");
  const canOverride = can("NO_DUES_OVERRIDE"), canRevoke = can("CERTIFICATE_REVOKE");
  const canDepartmentClearance = can("DEPARTMENT_EQUIPMENT_CLEARANCE_MANAGE");
  // Staff search for any student; a student or parent picks from their own linked records.
  const canSearchStudents = can("STUDENT_SEARCH");
  const [myStudents,setMyStudents]=useState<RequestableStudent[]>([]);
  const canViewInternal = canRequest || canApprove || canPrepare || canTemplate || canOverride || canRevoke || canDepartmentClearance;
  const [institutionId,setInstitutionId]=useState(""),[studentId,setStudentId]=useState("");
  const [yearEndStudentId,setYearEndStudentId]=useState("");
  const [yearEndDetails,setYearEndDetails]=useState("End-of-year transfer");
  const [yearEndOverrideReason,setYearEndOverrideReason]=useState("");
  const [withdrawalReasons,setWithdrawalReasons]=useState<Record<string,string>>({});
  // Chosen by name, never typed: the institution list and, for the clearance form, that institution's departments.
  const [institutions,setInstitutions]=useState<InstitutionItem[]>([]);
  const [departments,setDepartments]=useState<DepartmentItem[]>([]);
  const isCollege = institutions.find(item => item.institutionId === institutionId)?.institutionType === "COLLEGE";
  const clearanceAuthority = isCollege ? "Dean or HOD" : "Principal";
  useEffect(()=>{
    if(!tenantId)return;
    let active=true;
    institutionService.listInstitutions(tenantId).then(res=>{if(active)setInstitutions(res?.items??[]);}).catch(()=>undefined);
    return ()=>{active=false;};
  },[tenantId]);
  useEffect(()=>{
    if(!tenantId||!canRequest||canSearchStudents)return;
    let active=true;
    documentsApi.requestableStudents(tenantId).then(rows=>{
      if(!active)return;setMyStudents(rows);
      if(rows.length===1){setStudentId(rows[0].studentId);setInstitutionId(rows[0].institutionId);}
    }).catch(()=>{if(active)setError("Your student records could not be loaded. Try again, or contact your Admin.");});
    return ()=>{active=false;};
  },[tenantId,canRequest,canSearchStudents]);
  useEffect(()=>{
    if(!tenantId||!institutionId){setDepartments([]);return;}
    let active=true;
    institutionService.listDepartments(tenantId,institutionId).then(rows=>{if(active)setDepartments(rows);}).catch(()=>{if(active)setDepartments([]);});
    return ()=>{active=false;};
  },[tenantId,institutionId]);
  const [departmentId,setDepartmentId]=useState(""),[clearanceStudentId,setClearanceStudentId]=useState("");
  const [outstandingItems,setOutstandingItems]=useState("0"),[clearanceNotes,setClearanceNotes]=useState("");
  const [templateId,setTemplateId]=useState(""),[reason,setReason]=useState("");
  const [templates,setTemplates]=useState<CertificateTemplate[]>([]);
  const [requests,setRequests]=useState<CertificateRequest[]>([]);
  const [issuances,setIssuances]=useState<CertificateIssuance[]>([]);
  const [templateName,setTemplateName]=useState("Official certificate");
  const [templateType,setTemplateType]=useState("BONAFIDE"),[templateHtml,setTemplateHtml]=useState(defaultTemplate);
  // One job per tab, so the page is no longer one very long stack of forms.
  const [tab,setTab]=useState("queue");
  // Preview: the template with sample values filled in. Shown in a sandboxed frame (no scripts run).
  const previewHtml=useMemo(()=>{
    const sample:Record<string,string>={studentName:"Asha Rao",academicGroupLabel:"Class",academicGroup:"Grade 10 - A",programName:"Secondary",certificateNumber:"CERT-2026-0001",certificateType:templateType.replace(/_/g," ").toLowerCase(),institutionName:"Your institution",issueDate:new Date().toLocaleDateString("en-GB",{day:"numeric",month:"long",year:"numeric"}),verificationUrl:"https://example.edu/verify/ABC123"};
    return templateHtml.replace(/\{\{\s*(\w+)\s*\}\}/g,(_,key:string)=>sample[key]??"");
  },[templateHtml,templateType]);
  const [prepared,setPrepared]=useState<CertificatePrepared|null>(null);
  const [printHtml,setPrintHtml]=useState(""),[printTitle,setPrintTitle]=useState("");
  const [verificationCode,setVerificationCode]=useState("");
  const [verification,setVerification]=useState<CertificateVerification|null>(null);
  const [error,setError]=useState(""),[notice,setNotice]=useState(""),[busy,setBusy]=useState(false);

  const load=useCallback(async()=>{
    if(!tenantId||!institutionId.trim())return;
    setBusy(true);setError("");
    try {
      const tasks:Promise<unknown>[]=[];
      if(canRequest||canPrepare||canTemplate)tasks.push(documentsApi.certificateTemplates(tenantId,institutionId).then(setTemplates));
      if(canRequest||canApprove||canPrepare||canOverride)tasks.push(documentsApi.certificateRequests(tenantId,institutionId).then(setRequests));
      if(canPrepare||canRevoke)tasks.push(documentsApi.certificateIssuances(tenantId,institutionId).then(setIssuances));
      await Promise.all(tasks);
    } catch(e){setError(messageOf(e,"Certificate records could not be loaded. Check institution access or connection, then contact your Admin if the problem continues."));}
    finally{setBusy(false);}
  },[tenantId,institutionId,canRequest,canApprove,canPrepare,canTemplate,canOverride,canRevoke]);
  useEffect(()=>{setTemplates([]);setRequests([]);setIssuances([]);},[institutionId]);
  // Records appear as soon as an institution is known; the button only refreshes them.
  useEffect(()=>{if(canViewInternal)void load();},[load,canViewInternal]);

  async function createTemplate(e:React.FormEvent<HTMLFormElement>){
    e.preventDefault();if(!tenantId)return;setBusy(true);setError("");setNotice("");
    try{const t=await documentsApi.createCertificateTemplate(tenantId,institutionId,{type:templateType,name:templateName,templateHtml});setTemplateId(t.certificateTemplateId);setNotice("Certificate template created. Select it when requesting a bonafide or transfer certificate; contact your Admin if it does not appear.");await load();}
    catch(e){setError(messageOf(e,"The certificate template could not be saved. Check the template name and HTML content, then contact your Admin if it continues."));}finally{setBusy(false);}
  }
  async function submit(e:React.FormEvent<HTMLFormElement>){
    e.preventDefault();if(!tenantId)return;setBusy(true);setError("");setNotice("");
    try{const r=await documentsApi.requestCertificate(tenantId,{studentId,templateId,reason});setNotice(r.status==="NO_DUES_PENDING"?"Request saved. Outstanding or unavailable fees, library, transport or applicable department clearance blocks issuance. Resolve the listed items or ask the authorised " + clearanceAuthority + " to record a reasoned override.":"Certificate request submitted. Follow its status in the certificate request list; contact your Admin if it does not appear.");setReason("");await load();}
    catch(e){setError(messageOf(e,"The certificate request could not be submitted. Check the student, template and reason, then contact your Admin if it continues."));}finally{setBusy(false);}
  }
  async function requestYearEndTransfer(e:FormEvent<HTMLFormElement>){
    e.preventDefault();if(!tenantId)return;setBusy(true);setError("");setNotice("");
    try{
      const response=await api.post<{status:string;message?:string}>(`/tenants/${tenantId}/students/${yearEndStudentId}/year-end-transfer-certificate`,{
        details:yearEndDetails.trim(),noDuesOverrideReason:yearEndOverrideReason.trim()||null,
      });
      setNotice(response.data.message??(response.data.status==="NO_DUES_PENDING"?"Transfer certificate is on hold until No-Dues is cleared or the existing override is recorded.":"Transfer-certificate request added to Certificates."));
      setYearEndDetails("End-of-year transfer");setYearEndOverrideReason("");await load();
    }catch(e){setError(messageOf(e,"The transfer-certificate request was not submitted. Check the student and transfer details, then contact your Admin if it continues."));}
    finally{setBusy(false);}
  }
  async function applyYearEndWithdrawal(r:CertificateRequest){
    if(!tenantId)return;const why=(withdrawalReasons[r.certificateRequestId]??"").trim();
    if(!why){setError("Enter a year-end withdrawal reason before applying the change.");return;}
    setBusy(true);setError("");setNotice("");
    try{
      const response=await api.post<{message?:string}>(`/tenants/${tenantId}/certificate-requests/${r.certificateRequestId}/year-end-withdrawal`,{reason:why});
      setNotice(response.data.message??"Year-end withdrawal applied. The issued transfer certificate remains in Certificates.");
      await load();
    }catch(e){setError(messageOf(e,"The year-end withdrawal was not applied. Check that the transfer certificate is issued and No-Dues requirements are met, then contact your Admin."));}
    finally{setBusy(false);}
  }

  async function approve(r:CertificateRequest){
    if(!tenantId)return;setBusy(true);setError("");setNotice("");
    try{const result=await documentsApi.approveCertificate(tenantId,r.certificateRequestId);setNotice(result.status==="NO_DUES_PENDING"?"Approval was not completed because one or more fee, library, transport or departmental clearance items remain unresolved. Resolve them and try again, or contact the authorised " + clearanceAuthority + ".":"Certificate request approved. No-Dues will be checked again before issue; contact the authorised " + clearanceAuthority + " if the request does not progress.");await load();}
    catch(e){setError(messageOf(e,"The certificate request could not be approved. Check the approval rule and outstanding No-Dues items, then contact your Admin if it continues."));}finally{setBusy(false);}
  }
  async function reject(r:CertificateRequest){
    if(!tenantId)return;const why=await ask({title:"Reject this certificate request",description:"The reason is recorded and the requester can read it.",label:"Reason for rejecting",confirmLabel:"Reject request",confirmTone:"danger"});if(!why)return;
    setBusy(true);setError("");setNotice("");
    try{await documentsApi.rejectCertificate(tenantId,r.certificateRequestId,why.trim());setNotice("Certificate request rejected and the reason was recorded. The requester can review the decision in the request list; contact your Admin if clarification is needed.");await load();}
    catch(e){setError(messageOf(e,"The certificate request was not rejected. Check that it is still pending and provide a decision reason, then contact your Admin if it continues."));}finally{setBusy(false);}
  }
  async function prepare(r:CertificateRequest){
    if(!tenantId)return;setBusy(true);setError("");setNotice("");
    try{const result=await documentsApi.prepareCertificate(tenantId,r.certificateRequestId);setPrepared(result);setVerificationCode(result.verificationCode);setNotice(`Certificate ${result.certificateNumber} was issued. Retain the verification code and use the public verification section below; contact your Admin if the code does not verify.`);try{const html=await documentsApi.printCertificate(tenantId,result.certificateIssuanceId);setPrintHtml(html);setPrintTitle(result.certificateNumber);}catch{setNotice(`Certificate ${result.certificateNumber} was issued, but the printable copy could not be prepared. Use Print from the issued list to try again.`);}await load();}
    catch(e){setError(messageOf(e,"The certificate was not issued. Verify that the request is approved, No-Dues is clear or has an audited override, and the signing key is configured; contact your Admin if it continues."));}finally{setBusy(false);}
  }
  async function override(r:CertificateRequest){
    if(!tenantId)return;const why=await ask({title:"Override the No-Dues check",description:"Use this only when the outstanding items are cleared another way. Your reason goes into the audit trail.",label:"Reason for the override",confirmLabel:"Record override"});if(!why)return;
    setBusy(true);setError("");setNotice("");
    try{await documentsApi.overrideNoDues(tenantId,r.certificateRequestId,why.trim());setNotice("The reasoned No-Dues override was recorded in the audit trail. Recheck clearance and prepare the certificate; contact the authorised " + clearanceAuthority + " or EDU 360 support from the Support page if the request remains blocked.");await load();}
    catch(e){setError(messageOf(e,"The No-Dues override could not be recorded. Check your authority and provide a reason; contact your Admin or EDU 360 support from the Support page if it continues."));}finally{setBusy(false);}
  }
  async function revoke(i:CertificateIssuance){
    if(!tenantId)return;const why=await ask({title:"Revoke this certificate",description:"Its public verification will show as no longer valid. The reason is recorded.",label:"Reason for revoking",confirmLabel:"Revoke certificate",confirmTone:"danger"});if(!why)return;
    setBusy(true);setError("");setNotice("");
    try{await documentsApi.revokeCertificate(tenantId,i.issuanceId,why.trim());setNotice("The certificate was revoked and its public verification status is no longer valid. Contact your Admin if a replacement is required.");await load();}
    catch(e){setError(messageOf(e,"The certificate could not be revoked. Check your permission and provide a reason, then contact your Admin if it continues."));}finally{setBusy(false);}
  }
  async function print(i:CertificateIssuance){
    if(!tenantId)return;setBusy(true);setError("");
    try{setPrintHtml(await documentsApi.printCertificate(tenantId,i.issuanceId));setPrintTitle(i.certificateNumber);}
    catch(e){setError(messageOf(e,"The printable certificate could not be prepared. Confirm the certificate is issued and contact your Admin if it continues."));}finally{setBusy(false);}
  }
  async function recordDepartmentClearance(e:FormEvent<HTMLFormElement>){
    e.preventDefault();if(!tenantId)return;setBusy(true);setError("");setNotice("");
    try{
      const result=await documentsApi.recordDepartmentClearance(tenantId,{
        institutionId,departmentId,studentId:clearanceStudentId,
        outstandingItems:Number(outstandingItems),notes:clearanceNotes,
      });
      setNotice(`Department equipment clearance was recorded as ${result.status}. Recheck No-Dues before issuing a certificate; contact your Admin if the clearance does not appear.`);
      setClearanceNotes("");setOutstandingItems("0");
    }catch(e){setError(messageOf(e,"The departmental equipment clearance was not recorded. Check the student, department and clearance decision, then contact your Admin if it continues."));}
    finally{setBusy(false);}
  }
  async function verify(){
    setBusy(true);setError("");setVerification(null);
    try{setVerification(await documentsApi.verifyCertificate(verificationCode.trim()));}
    catch(e){setError(messageOf(e,"The certificate could not be verified. Check the verification code and certificate status, then contact your Admin or EDU 360 support from the Support page if it continues."));}finally{setBusy(false);}
  }

  if(!tenantId)return <main className="app-page"><p role="status">Loading account…</p></main>;
  return <main className="app-page">
    {dialog}
    <PageHeader title="Certificates" description="Request, approve and issue official certificates, such as transfer and bonafide certificates. A certificate is issued only after fees, library and transport dues, plus applicable departmental clearance, are checked. Anyone can verify an issued certificate with its code."/>
    {!canViewInternal&&<p role="status" className="rounded border border-[var(--color-status-warning-border)] bg-[var(--color-status-warning-bg)] p-3 text-sm text-[var(--color-status-warning-fg)]">You do not have internal certificate-management permission. Public verification remains available below; ask your Admin to grant certificate access if you need to request or issue a certificate.</p>}
    {busy&&<p role="status" className="text-sm text-[var(--color-text-muted)]">Certificate records are loading or an operation is being saved…</p>}
    {error&&<p role="alert" className="rounded-lg border border-[var(--color-status-danger-border)] bg-[var(--color-status-danger-bg)] p-3 text-sm text-[var(--color-status-danger-fg)]">{error}</p>}
    {notice&&<p role="status" className="rounded-lg border border-[var(--color-status-success-border)] bg-[var(--color-status-success-bg)] p-3 text-sm text-[var(--color-status-success-fg)]">{notice}</p>}
    <Panel title="Institution"><div className="app-form-grid"><InstitutionPicker id="certificate-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId}/><div className="app-inline-actions" style={{alignSelf:"end"}}><Button onClick={()=>void load()} busy={busy} disabled={!institutionId.trim()}>Refresh certificates</Button></div></div></Panel>
    <Tabs ariaLabel="Certificate sections" activeId={tab} onChange={setTab} items={[
      {id:"queue",label:"Requests and issued"},
      ...(canRequest?[{id:"request",label:"New request"}]:[]),
      ...(canTemplate?[{id:"templates",label:"Templates"}]:[]),
      ...(canDepartmentClearance?[{id:"clearance",label:"Clearance"}]:[]),
      {id:"verify",label:"Verify a certificate"},
    ]}/>
    {tab==="templates"&&canTemplate&&<div style={{display:"grid",gridTemplateColumns:"repeat(auto-fit,minmax(22rem,1fr))",gap:"var(--space-4)",alignItems:"start"}}><Panel title="Certificate template management"><form className="app-form" onSubmit={createTemplate}>
      <div className="grid gap-3 md:grid-cols-2"><label><span className={labelClass}>Template name</span><input className={inputClass} required value={templateName} onChange={e=>setTemplateName(e.target.value)}/></label>
      <label><span className={labelClass}>Type</span><select className={inputClass} value={templateType} onChange={e=>setTemplateType(e.target.value)}><option value="BONAFIDE">Bonafide</option><option value="TRANSFER_CERTIFICATE">Transfer certificate</option><option value="CONDUCT">Conduct</option><option value="DEGREE">Degree</option></select></label></div>
      <label><span className={labelClass}>Template HTML</span><textarea className={inputClass+" min-h-40 font-mono"} value={templateHtml} onChange={e=>setTemplateHtml(e.target.value)}/></label>
      <p className="text-xs text-[var(--color-text-muted)]">Tokens: {"{{studentName}}"}, {"{{academicGroupLabel}}"}, {"{{academicGroup}}"}, {"{{programName}}"}, {"{{certificateNumber}}"}, {"{{certificateType}}"}, {"{{institutionName}}"}, {"{{issueDate}}"}, {"{{verificationUrl}}"}.</p>
      <Button type="submit" busy={busy}>Create template</Button></form></Panel>
      <Panel title="Live preview" description="How the certificate will look, with sample student details. Real details are filled in when it is issued."><div className="app-panel__body"><iframe title="Certificate template preview" sandbox="" srcDoc={previewHtml} style={{width:"100%",height:"26rem",border:"1px solid var(--color-border-divider)",borderRadius:"var(--radius-md)",background:"#fff"}}/></div></Panel></div>}
    {tab==="clearance"&&canDepartmentClearance&&<Panel title="Department equipment clearance" description="Each active college department must record zero outstanding equipment before automated No-Dues can clear.">
      <form className="app-form-grid" onSubmit={recordDepartmentClearance}>
        <SelectField id="clearance-department" label="Department" required value={departmentId} onChange={e=>setDepartmentId(e.target.value)}><option value="">Choose a department</option>{departments.map(item=><option key={item.departmentId} value={item.departmentId}>{item.departmentName}</option>)}</SelectField>
        <StudentPicker id="clearance-student" tenantId={tenantId??""} institutionId={institutionId||undefined} required value={clearanceStudentId} onChange={(id)=>setClearanceStudentId(id)}/>
        <label><span className={labelClass}>Outstanding equipment items</span><input className={inputClass} type="number" min="0" max="10000" value={outstandingItems} onChange={e=>setOutstandingItems(e.target.value)}/></label>
        <label className="md:col-span-2"><span className={labelClass}>Notes</span><textarea className={inputClass} maxLength={2000} value={clearanceNotes} onChange={e=>setClearanceNotes(e.target.value)}/></label>
        <div><Button type="submit" busy={busy} disabled={!institutionId||!departmentId||!clearanceStudentId}>Save departmental clearance</Button></div>
      </form>
    </Panel>}
    {tab==="request"&&canRequest&&canSearchStudents&&<Panel title="Year-end transfer certificate" description="This creates a transfer-certificate request in the existing approval and issuance workflow. Outstanding fees, library fines or transport charges block issue unless the existing No-Dues override is recorded with a reason.">
      <form className="app-form-grid" onSubmit={requestYearEndTransfer}>
        <StudentPicker id="year-end-transfer-student" tenantId={tenantId??""} institutionId={institutionId||undefined} required value={yearEndStudentId} onChange={setYearEndStudentId}/>
        <label className="md:col-span-2"><span className={labelClass}>Transfer or withdrawal details</span><textarea className={inputClass} required maxLength={1000} value={yearEndDetails} onChange={e=>setYearEndDetails(e.target.value)}/></label>
        {canOverride&&<label className="md:col-span-2"><span className={labelClass}>Existing No-Dues override reason (only if dues are outstanding)</span><textarea className={inputClass} maxLength={1000} value={yearEndOverrideReason} onChange={e=>setYearEndOverrideReason(e.target.value)}/></label>}
        <div><Button type="submit" busy={busy} disabled={!institutionId||!yearEndStudentId||!yearEndDetails.trim()}>Request transfer certificate</Button></div>
      </form>
    </Panel>}
    {tab==="request"&&canRequest&&<Panel title="Request a certificate" description={"Every certificate request is blocked until Fees, Library and Transport confirm No-Dues; active Department equipment clearance is also checked where applicable. Clearance is rechecked at approval and issue. The authorised " + clearanceAuthority + " can apply the documented override with a reason."}>
      <form className="app-form-grid" onSubmit={submit}>
        {canSearchStudents
          ?<StudentPicker id="request-student" tenantId={tenantId??""} institutionId={institutionId||undefined} required value={studentId} onChange={(id)=>setStudentId(id)}/>
          :<SelectField id="request-student" label="Student" required value={studentId} onChange={e=>{setStudentId(e.target.value);const chosen=myStudents.find(item=>item.studentId===e.target.value);if(chosen)setInstitutionId(chosen.institutionId);}}><option value="">Choose a student</option>{myStudents.map(item=><option key={item.studentId} value={item.studentId}>{item.studentName} · {item.institutionName}</option>)}</SelectField>}
        <label><span className={labelClass}>Template</span><select className={inputClass} required value={templateId} onChange={e=>setTemplateId(e.target.value)}><option value="">Select template</option>{templates.map(t=><option key={t.certificateTemplateId} value={t.certificateTemplateId}>{t.name} · {t.type}</option>)}</select></label>
        <label className="md:col-span-2"><span className={labelClass}>Reason</span><textarea className={inputClass} required maxLength={1000} value={reason} onChange={e=>setReason(e.target.value)}/></label>
        <div><Button type="submit" busy={busy} disabled={!institutionId||!studentId||!templateId}>Submit request</Button></div>
      </form></Panel>}
    {tab==="queue"&&(canRequest||canApprove||canPrepare||canOverride)&&<Panel title="Certificate requests" description="Students and parents raise requests. An approver approves a request here, then Prepare / issue creates the certificate. Nobody can approve their own request.">
      <div className="space-y-3">{requests.map(r=>{
        let blockers:Array<{source?:string;code?:string;description?:string}>=[];
        try{blockers=JSON.parse(r.duesJson) as typeof blockers;}catch{/* show request status only */}
        return <article key={r.certificateRequestId} className="rounded-lg border border-[var(--color-border-divider)] p-3"><div className="flex flex-wrap items-start justify-between gap-3">
          <div><p className="font-semibold">{templates.find(t=>t.certificateTemplateId===r.templateId)?.name??"Certificate request"}</p><p className="text-sm text-[var(--color-text-muted)]">{r.reason}</p><p className="mt-1 text-xs font-semibold capitalize">{r.status.replaceAll("_"," ").toLowerCase()}</p>{r.rejectionReason&&<p className="mt-1 text-sm text-[var(--color-status-danger-fg)]">Rejection reason: {r.rejectionReason}</p>}</div>
          <div className="flex flex-wrap gap-2">{canApprove&&["REQUESTED","NO_DUES_PENDING"].includes(r.status)&&<Button size="sm" onClick={()=>void approve(r)} busy={busy}>Approve</Button>}
            {canApprove&&["REQUESTED","NO_DUES_PENDING","APPROVED"].includes(r.status)&&<Button size="sm" variant="danger" onClick={()=>void reject(r)} busy={busy}>Reject</Button>}
            {canOverride&&r.status==="NO_DUES_PENDING"&&<Button size="sm" variant="secondary" onClick={()=>void override(r)} busy={busy}>Override No-Dues</Button>}
            {canPrepare&&r.status==="APPROVED"&&<Button size="sm" onClick={()=>void prepare(r)} busy={busy}>Prepare / issue</Button>}
            {canPrepare&&r.status==="ISSUED"&&templates.find(t=>t.certificateTemplateId===r.templateId)?.type==="TRANSFER_CERTIFICATE"&&<div className="flex flex-wrap items-end gap-2"><label className="min-w-[220px]"><span className={labelClass}>Year-end withdrawal reason</span><input className={inputClass} value={withdrawalReasons[r.certificateRequestId]??""} onChange={e=>setWithdrawalReasons(v=>({...v,[r.certificateRequestId]:e.target.value}))}/></label><Button size="sm" variant="danger" onClick={()=>void applyYearEndWithdrawal(r)} busy={busy}>Apply year-end withdrawal</Button></div>}</div></div>
          {blockers.length>0&&<ul className="mt-3 list-disc space-y-1 pl-5 text-sm text-[var(--color-status-warning-fg)]">{blockers.map((x,i)=><li key={i}>{x.source}: {x.description}</li>)}</ul>}
        </article>;
      })}{requests.length===0&&<p className="text-sm text-[var(--color-text-muted)]">No certificate requests are waiting for this institution. A request appears here after a student or parent submits it.</p>}</div>
    </Panel>}
    {tab==="queue"&&(canPrepare||canRevoke)&&<Panel title="Issued certificates"><div className="space-y-2">{issuances.map(i=><div key={i.issuanceId} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-[var(--color-border-divider)] p-3">
      <div><p className="font-medium">{i.certificateNumber}</p><p className="text-sm text-[var(--color-text-muted)]">Issued {i.issuedAt} · {i.revokedAt?"REVOKED":"VALID"}</p></div>
      <div className="flex gap-2">{canPrepare&&<Button size="sm" variant="secondary" onClick={()=>void print(i)} busy={busy}>Print</Button>}{canRevoke&&!i.revokedAt&&<Button size="sm" variant="danger" onClick={()=>void revoke(i)} busy={busy}>Revoke</Button>}</div>
    </div>)}{issuances.length===0&&<p className="text-sm text-[var(--color-text-muted)]">No certificates have been issued for this institution yet. Complete the approval and issue workflow, or contact your Admin if an issued certificate is missing.</p>}</div></Panel>}
    {tab==="queue"&&prepared&&<Panel title="Verification code"><p className="break-all rounded-lg bg-[var(--color-bg-subtle)] p-3 font-mono text-sm">{prepared.verificationCode}</p><div className="mt-3 flex flex-wrap gap-3"><Button size="sm" variant="secondary" onClick={()=>void navigator.clipboard.writeText(prepared.verificationCode)}>Copy code</Button><a className="text-sm font-medium text-[var(--color-text)] underline" href={`/verify/certificate?code=${encodeURIComponent(prepared.verificationCode)}`} target="_blank" rel="noreferrer">Public verification</a></div></Panel>}
    {tab==="queue"&&printHtml&&<PrintableCertificate html={printHtml} title={printTitle}/>}
    {tab==="verify"&&<Panel title="Public certificate verification" description="Code possession returns only certificate status and minimal public metadata."><div className="flex flex-wrap items-end gap-3">
      <label className="min-w-[280px] flex-1"><span className={labelClass}>Verification code</span><input className={inputClass} value={verificationCode} onChange={e=>setVerificationCode(e.target.value)}/></label>
      <Button variant="secondary" onClick={()=>void verify()} busy={busy} disabled={!verificationCode.trim()}>Verify</Button></div>
      {verification&&<dl className="mt-4 grid gap-2 rounded-lg border border-[var(--color-border-divider)] p-3 text-sm md:grid-cols-2">
        <div><dt className="text-[var(--color-text-muted)]">Status</dt><dd className="font-semibold capitalize">{verification.status.replaceAll("_"," ").toLowerCase()}</dd></div><div><dt className="text-[var(--color-text-muted)]">Type</dt><dd>{verification.certificateType}</dd></div>
        <div><dt className="text-[var(--color-text-muted)]">Student</dt><dd>{verification.studentName}</dd></div><div><dt className="text-[var(--color-text-muted)]">Programme</dt><dd>{verification.programName}</dd></div>
        <div><dt className="text-[var(--color-text-muted)]">Institution</dt><dd>{verification.institutionName}</dd></div><div><dt className="text-[var(--color-text-muted)]">Issued</dt><dd>{verification.issuedAt}</dd></div>
      </dl>}
    </Panel>}
  </main>;
}

function messageOf(error:unknown,fallback:string){return (error as {response?:{data?:{message?:string}}})?.response?.data?.message??fallback;}
