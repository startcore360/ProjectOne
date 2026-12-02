import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import { Button, DataTable, Notice, PageHeader, Panel, SelectField, StatusBadge, TextField } from "../../../design-system/components";
import { institutionService, type DepartmentItem, type InstitutionItem, type ProgramItem, type SectionItem } from "../../institution-admin/api/institutionService";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { studentApi, type StudentNote, type StudentRow, type GuardianLink, type LegalHold } from "../api/studentApi";
import { GuardianManagerModal } from "../components/GuardianManagerModal";
import { StudentImportModal } from "../components/StudentImportModal";
import { AddStudentModal } from "../components/AddStudentModal";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";

function exportExcel(rows: StudentRow[]) {
  const columns: (keyof StudentRow)[] = ["studentCode","admissionId","fullName","status","rollNumber","institutionId","departmentId","programId","batchId","sectionId"];
  const html = `<table><thead><tr>${columns.map(c=>`<th>${c}</th>`).join("")}</tr></thead><tbody>${rows.map(r=>`<tr>${columns.map(c=>`<td>${String(r[c]??"").replaceAll("&","&amp;").replaceAll("<","&lt;")}</td>`).join("")}</tr>`).join("")}</tbody></table>`;
  const blob=new Blob([`<html><meta charset="utf-8"/><body>${html}</body></html>`],{type:"application/vnd.ms-excel"});
  const url=URL.createObjectURL(blob);const a=document.createElement("a");a.href=url;a.download="edu360-students.xls";a.click();URL.revokeObjectURL(url);
}

function exportCsv(rows: StudentRow[]) {
  const columns: (keyof StudentRow)[] = ["studentCode","admissionId","fullName","status","rollNumber","institutionId","departmentId","programId","batchId","sectionId"];
  const csv = [columns.join(","), ...rows.map(row => columns.map(k => `"${String(row[k] ?? "").replaceAll('"','""')}"`).join(","))].join("\r\n");
  const url = URL.createObjectURL(new Blob([csv],{type:"text/csv;charset=utf-8"}));
  const a=document.createElement("a"); a.href=url; a.download="edu360-students.csv"; a.click(); URL.revokeObjectURL(url);
}

export function StudentDirectoryPage() {
  const tenantId=useAppSelector(s=>s.auth.user?.tenantId); const navigate=useNavigate();
  const [rows,setRows]=useState<StudentRow[]>([]); const [filters,setFilters]=useState({q:"",institutionId:"",departmentId:"",programId:"",batchId:"",sectionId:"",status:""});
  const [cursor,setCursor]=useState<string|undefined>(); const [next,setNext]=useState<string|undefined>(); const [busy,setBusy]=useState(false); const [error,setError]=useState("");
  const {can}=useTenantAccess(); const [showImport,setShowImport]=useState(false); const [showAdd,setShowAdd]=useState(false);
  const load=async(reset=true)=>{if(!tenantId)return;setBusy(true);setError("");try{const params: Record<string,string> = {}; for (const [key,value] of Object.entries({...filters,cursor:reset?"":cursor})) { if (typeof value === "string" && value.length > 0) params[key]=value; }const {data}=await studentApi.list(tenantId,params);setRows(old=>reset?data.items:[...old,...data.items]);setNext(data.nextCursor);setCursor(data.nextCursor);}catch(e){setError(e instanceof Error?e.message:"Unable to load student directory");}finally{setBusy(false);}};
  useEffect(()=>{void load(true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  },[tenantId]);
  const apply=()=>{setCursor(undefined);void load(true);};
  // Filters are chosen by NAME from lists (never typed as IDs): institution, then its departments, programmes and classes.
  const [institutions,setInstitutions]=useState<InstitutionItem[]>([]);
  const [departments,setDepartments]=useState<DepartmentItem[]>([]);
  const [programs,setPrograms]=useState<ProgramItem[]>([]);
  const [sections,setSections]=useState<SectionItem[]>([]);
  useEffect(()=>{
    if(!tenantId)return;
    let active=true;
    institutionService.listInstitutions(tenantId).then(res=>{if(active)setInstitutions(res?.items??[]);}).catch(()=>undefined);
    return ()=>{active=false;};
  },[tenantId]);
  useEffect(()=>{
    if(!tenantId||!filters.institutionId){setDepartments([]);setPrograms([]);setSections([]);return;}
    let active=true;
    void Promise.allSettled([
      institutionService.listDepartments(tenantId,filters.institutionId),
      institutionService.listPrograms(tenantId,filters.institutionId),
      institutionService.listSections(tenantId,filters.institutionId),
    ]).then(([departmentRows,programRows,sectionRows])=>{
      if(!active)return;
      setDepartments(departmentRows.status==="fulfilled"?departmentRows.value:[]);
      setPrograms(programRows.status==="fulfilled"?programRows.value:[]);
      setSections(sectionRows.status==="fulfilled"?sectionRows.value:[]);
    });
    return ()=>{active=false;};
  },[tenantId,filters.institutionId]);
  return <div className="app-page"><PageHeader title="Student directory" description="Search and filter students, then open a student to see their full record. You can also export the list." actions={<>{can("USER_CREATE")&&<Button onClick={()=>setShowAdd(true)}>Add a student</Button>}{can("USER_BULK_UPLOAD")&&<Button variant={can("USER_CREATE")?"secondary":"primary"} onClick={()=>setShowImport(true)}>Add students from a file</Button>}<Button variant="secondary" onClick={()=>exportCsv(rows)}>Export CSV</Button><Button variant="secondary" onClick={()=>exportExcel(rows)}>Export Excel</Button></>}/>
    <Panel title="Directory filters"><div className="app-form-grid"><TextField id="student-search" label="Search name, student ID, admission ID or mobile" placeholder="Type a name, ID or mobile number" value={filters.q} onChange={e=>setFilters(v=>({...v,q:e.target.value}))}/>
      <InstitutionPicker id="student-institution" label="Institution" required={false} emptyLabel="All institutions" institutions={institutions} value={filters.institutionId}
        onChange={(id)=>setFilters(v=>v.institutionId===id?v:({...v,institutionId:id,departmentId:"",programId:"",sectionId:""}))}/>
      {departments.length>0&&<SelectField id="student-department" label="Department" value={filters.departmentId} onChange={e=>setFilters(v=>({...v,departmentId:e.target.value,programId:""}))}>
        <option value="">All departments</option>{departments.map(item=><option key={item.departmentId} value={item.departmentId}>{item.departmentName}</option>)}</SelectField>}
      {programs.length>0&&<SelectField id="student-program" label="Programme" value={filters.programId} onChange={e=>setFilters(v=>({...v,programId:e.target.value}))}>
        <option value="">All programmes</option>{programs.filter(item=>!filters.departmentId||item.departmentId===filters.departmentId).map(item=><option key={item.programId} value={item.programId}>{item.programName}</option>)}</SelectField>}
      {sections.length>0&&<SelectField id="student-section" label="Class / section" value={filters.sectionId} onChange={e=>setFilters(v=>({...v,sectionId:e.target.value}))}>
        <option value="">All classes</option>{sections.map(item=><option key={item.sectionId} value={item.sectionId}>{item.sectionName}</option>)}</SelectField>}
      <SelectField id="student-status" label="Status" value={filters.status} onChange={e=>setFilters(v=>({...v,status:e.target.value}))}><option value="">All</option>{["ACTIVE","SUSPENDED","WITHDRAWN","ALUMNI"].map(s=><option key={s}>{s}</option>)}</SelectField>
      <div><Button onClick={apply} busy={busy}>Apply filters</Button></div></div></Panel>
    {error&&<Notice tone="danger">{error}</Notice>}
    <Panel title="Students" description={`${rows.length} records loaded. Select any row to open its student record.`}>
      <DataTable mobileCards={false} headers={["Student ID","Name","Admission ID","Roll number","Status"]} loading={busy&&!rows.length} empty={!rows.length&&!busy} emptyMessage="No students match these filters.">
        {rows.map(row=><tr key={row.studentProfileId} onClick={()=>navigate(`/tenants/students/${row.studentProfileId}`)} onKeyDown={e=>{if(e.key==="Enter"||e.key===" ")navigate(`/tenants/students/${row.studentProfileId}`);}} tabIndex={0} role="link" aria-label={`Open ${row.fullName}`} style={{cursor:"pointer"}}>
          <td>{row.studentCode}</td><td>{row.fullName}</td><td>{row.admissionId??"—"}</td><td>{row.rollNumber??"—"}</td><td><StatusBadge status={row.status}/></td></tr>)}
      </DataTable>
      {next&&<div className="app-toolbar"><Button variant="secondary" onClick={()=>void load(false)} busy={busy}>Load next page</Button></div>}
    </Panel>
    {tenantId&&<AddStudentModal tenantId={tenantId} isOpen={showAdd} onClose={()=>setShowAdd(false)} onCreated={()=>{void load(true);}}/>}
    {tenantId&&<StudentImportModal tenantId={tenantId} isOpen={showImport} onClose={()=>setShowImport(false)} onImportComplete={()=>{void load(true);}}/>}
  </div>;
}

export function StudentDetailPage() {
  const {studentId}=useParams(); const tenantId=useAppSelector(s=>s.auth.user?.tenantId); const navigate=useNavigate();
  const [profile,setProfile]=useState<Record<string,unknown>|null>(null); const [draft,setDraft]=useState<Record<string,string>>({}); const [editing,setEditing]=useState(false); const [savingProfile,setSavingProfile]=useState(false); const [guardians,setGuardians]=useState<GuardianLink[]>([]); const [showGuardianModal,setShowGuardianModal]=useState(false); const [status,setStatus]=useState("ACTIVE"); const [statusReason,setStatusReason]=useState(""); const [statusError,setStatusError]=useState(""); const [notes,setNotes]=useState<StudentNote[]>([]); const [holds,setHolds]=useState<LegalHold[]>([]); const [error,setError]=useState("");
  useEffect(()=>{if(!tenantId||!studentId)return;
    studentApi.get(tenantId,studentId).then(p=>{setProfile(p.data);setDraft(Object.fromEntries(["full_name","date_of_birth","admission_date","admission_id","gender","preferred_name","email","mobile","address_line1","address_line2","city","state_region","postal_code","country_code","department_id","program_id","batch_id"].map(k=>[k,p.data[k]==null?"":String(p.data[k])])));setStatus(String(p.data.status??"ACTIVE"));}).catch(e=>setError(e instanceof Error?e.message:"Unable to load student"));
    studentApi.guardians(tenantId,studentId).then(async g=>{const prefs=await studentApi.guardianPreferencesList(tenantId,studentId);setGuardians(g.data.map(link=>({...link,...prefs.data.find(x=>x.studentGuardianLinkId===link.studentGuardianLinkId)})));}).catch(()=>setGuardians([]));
    studentApi.notes(tenantId,studentId).then(n=>setNotes(n.data)).catch(()=>setNotes([]));
    studentApi.holds(tenantId,studentId).then(h=>setHolds(h.data)).catch(()=>setHolds([]));
  },[tenantId,studentId]);
  if(!profile)return <div className="app-page"><PageHeader title="Student record" description="Please wait while the student’s record loads." actions={<Button variant="secondary" onClick={()=>navigate("/tenants/students")}>Back to directory</Button>}/>{error&&<Notice tone="danger">{error}</Notice>}<p>Loading student record…</p></div>;
  const name=String(profile.full_name??profile.fullName??"Student");
  return <div className="app-page"><PageHeader title={name} description={`Student code ${String(profile.student_code??"")}`} actions={<Button variant="secondary" onClick={()=>navigate("/tenants/students")}>Back to directory</Button>}/>
    {holds.some(h=>h.active)&&<Notice tone="info">Legal hold active — retention deletion is blocked. Hold placement and release are managed outside this screen pending OD-34.</Notice>}
    <Panel title="Student master profile"><dl className="app-definition-grid">{Object.entries(profile).filter(([k])=>!k.includes("created_by")&&!k.includes("updated_by")).map(([k,v])=><div key={k}><dt>{k.replaceAll("_"," ")}</dt><dd>{v==null?"—":String(v)}</dd></div>)}</dl><Button variant="secondary" onClick={()=>setEditing(v=>!v)}>{editing?"Cancel profile edit":"Edit profile"}</Button>{editing&&<form className="app-form-grid" onSubmit={async e=>{e.preventDefault();if(!tenantId||!studentId)return;setSavingProfile(true);setStatusError("");try{await studentApi.update(tenantId,studentId,{...draft});const refreshed=await studentApi.get(tenantId,studentId);setProfile(refreshed.data);setEditing(false);}catch(x){setStatusError(x instanceof Error?x.message:"Profile update failed");}finally{setSavingProfile(false);}}}><h3>Editable student fields</h3>{["full_name","date_of_birth","admission_date","admission_id","gender","preferred_name","email","mobile","address_line1","address_line2","city","state_region","postal_code","country_code","department_id","program_id","batch_id"].map(k=><label className="eds-field" key={k}><span>{k.replaceAll("_"," ")}</span><input value={draft[k]??""} onChange={e=>setDraft(v=>({...v,[k]:e.target.value}))}/></label>)}{statusError&&<Notice tone="danger">{statusError}</Notice>}<div><Button type="submit" busy={savingProfile}>Save profile</Button></div></form>}<form className="app-form-grid" onSubmit={async e=>{e.preventDefault();if(!tenantId||!studentId)return;setStatusError("");try{await studentApi.changeStatus(tenantId,studentId,{status,reason:statusReason});const refreshed=await studentApi.get(tenantId,studentId);setProfile(refreshed.data);setStatusReason("");}catch(x){setStatusError(x instanceof Error?x.message:"Status change failed");}}}><label className="eds-field"><span>Student status</span><select value={status} onChange={e=>setStatus(e.target.value)}>{["ACTIVE","SUSPENDED","WITHDRAWN","ALUMNI"].map(x=><option key={x}>{x}</option>)}</select></label><label className="eds-field"><span>Mandatory reason</span><textarea required value={statusReason} onChange={e=>setStatusReason(e.target.value)}/></label>{statusError&&<Notice tone="danger">{statusError}</Notice>}<div><Button type="submit" disabled={!statusReason.trim()}>Change status</Button></div></form></Panel>
    <Panel title="Guardians" description="Select a guardian row to open its dedicated view."><Button onClick={()=>setShowGuardianModal(true)} disabled={guardians.length>=3}>Add guardian</Button><DataTable mobileCards={false} headers={["Guardian","Relationship","Mobile","Primary","Emergency","Status"]} empty={!guardians.length}>{guardians.map(g=><tr key={g.studentGuardianLinkId} onClick={()=>navigate(`/tenants/students/${studentId}/guardians/${g.studentGuardianLinkId}`)} tabIndex={0} role="link" style={{cursor:"pointer"}}><td>{g.guardianName}</td><td>{g.relationship}</td><td>{g.guardianMobile}</td><td>{g.isPrimary?"Yes":"No"}</td><td>{g.emergencyContact?"Yes":"No"}</td><td>{g.status}</td></tr>)}</DataTable>{showGuardianModal&&tenantId&&studentId&&<GuardianManagerModal tenantId={tenantId} studentId={studentId} guardians={guardians} onClose={()=>setShowGuardianModal(false)} onSaved={()=>studentApi.guardians(tenantId,studentId).then(async r=>{const p=await studentApi.guardianPreferencesList(tenantId,studentId);setGuardians(r.data.map(link=>({...link,...p.data.find(x=>x.studentGuardianLinkId===link.studentGuardianLinkId)})));})}/>}</Panel>
    <Panel title="Immutable notes" description="Notes cannot be edited or physically deleted by application users. Select a row to view the full note."><DataTable mobileCards={false} headers={["Category","Created","Author","Retention date"]} empty={!notes.length}>{notes.map(n=><tr key={n.student_note_id} onClick={()=>navigate(`/tenants/students/${studentId}/notes/${n.student_note_id}`)} tabIndex={0} role="link" style={{cursor:"pointer"}}><td>{n.note_type}</td><td>{new Date(n.created_at).toLocaleString()}</td><td>{n.added_by_user_id}</td><td>{n.delete_after??"Not scheduled"}</td></tr>)}</DataTable><AddNoteForm tenantId={tenantId!} studentId={studentId!} onSaved={()=>studentApi.notes(tenantId!,studentId!).then(r=>setNotes(r.data))}/></Panel>
    <Panel title="Legal holds" description="You can view legal holds here. Placing or releasing a hold is not available yet."><DataTable mobileCards={false} headers={["Hold","Reason","Placed","Status"]} empty={!holds.length}>{holds.map(h=><tr key={h.legalHoldId} onClick={()=>navigate(`/tenants/students/${studentId}/legal-holds/${h.legalHoldId}`)} tabIndex={0} role="link" style={{cursor:"pointer"}}><td>{h.legalHoldId}</td><td>{h.reason}</td><td>{new Date(h.placedAt).toLocaleString()}</td><td>{h.active?"ACTIVE":"RELEASED"}</td></tr>)}</DataTable></Panel>
  </div>;
}

function AddNoteForm({tenantId,studentId,onSaved}:{tenantId:string;studentId:string;onSaved:()=>void}){const [category,setCategory]=useState("ACADEMIC");const [body,setBody]=useState("");const [error,setError]=useState("");const [busy,setBusy]=useState(false);return <form className="app-form-grid" onSubmit={async e=>{e.preventDefault();setBusy(true);setError("");try{await studentApi.addNote(tenantId,studentId,{category,body});setBody("");onSaved();}catch(x){setError(x instanceof Error?x.message:"Could not add note");}finally{setBusy(false);}}}><SelectField id="student-note-category" label="Category" value={category} onChange={e=>setCategory(e.target.value)}>{["ACADEMIC","BEHAVIORAL","MEDICAL","COUNSELING"].map(c=><option key={c}>{c}</option>)}</SelectField><label className="eds-field"><span>Note</span><textarea required maxLength={5000} value={body} onChange={e=>setBody(e.target.value)}/></label>{error&&<Notice tone="danger">{error}</Notice>}<div><Button type="submit" busy={busy} disabled={!body.trim()}>Add immutable note</Button></div></form>;}

export function StudentSubrecordDetailPage(){const {studentId,recordId}=useParams();const [value,setValue]=useState<Record<string,unknown>|null>(null);const [error,setError]=useState("");const tenantId=useAppSelector(s=>s.auth.user?.tenantId);const path=window.location.pathname;useEffect(()=>{if(!tenantId||!studentId||!recordId)return;const kind=path.includes("/guardians/")?"guardian":path.includes("/notes/")?"note":"hold";const load=async()=>{if(kind==="guardian"){const r=await studentApi.guardians(tenantId,studentId);return r.data.find(x=>x.studentGuardianLinkId===recordId) as unknown as Record<string,unknown>;}if(kind==="note"){const r=await studentApi.notes(tenantId,studentId);return r.data.find(x=>x.student_note_id===recordId) as unknown as Record<string,unknown>;}const r=await studentApi.holds(tenantId,studentId);return r.data.find(x=>x.legalHoldId===recordId) as unknown as Record<string,unknown>;};load().then(v=>setValue(v??null)).catch(e=>setError(e instanceof Error?e.message:"Unable to load record"));},[tenantId,studentId,recordId,path]);return <div className="app-page"><PageHeader title="Student record detail" description="Read-only detail view." actions={<Link to={`/tenants/students/${studentId}`}>Back to student</Link>}/>{error&&<Notice tone="danger">{error}</Notice>}{value&&<Panel title="Record details"><dl className="app-definition-grid">{Object.entries(value).map(([k,v])=><div key={k}><dt>{k.replaceAll("_"," ")}</dt><dd>{v==null?"—":String(v)}</dd></div>)}</dl></Panel>}</div>;}
