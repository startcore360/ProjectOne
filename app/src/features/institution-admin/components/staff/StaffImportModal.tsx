import { useState, type FormEvent } from "react";
import { Badge, Button, DataTable, Modal, Notice } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { staffImportService } from "../../api/staffImportService";
import type { ImportJobResponse, ImportRowErrorResponse } from "../../../user-management/api/userManagementService";

type State = "idle" | "loading" | "validation" | "error" | "denied" | "success" | "empty";
export function StaffImportModal({tenantId,institutionId,isOpen,onClose,onComplete}:{tenantId:string;institutionId:string;isOpen:boolean;onClose:()=>void;onComplete:()=>void}) {
  const [csv,setCsv]=useState(""); const [job,setJob]=useState<ImportJobResponse|null>(null);
  const [errors,setErrors]=useState<ImportRowErrorResponse[]>([]); const [state,setState]=useState<State>("idle");
  const [message,setMessage]=useState(""); const [starting,setStarting]=useState(false);
  const download=(name:string,data:string)=>{const url=URL.createObjectURL(new Blob([data],{type:"text/csv;charset=utf-8"}));const a=document.createElement("a");a.href=url;a.download=name;a.click();URL.revokeObjectURL(url);};
  const template=async()=>{setState("loading");try{const r=await staffImportService.template(tenantId,institutionId);download(r.data.filename,r.data.csvTemplate);setState("success");setMessage("The institution staff template was downloaded. Fill the rows and upload the completed CSV.");}catch(e){setState((e as {response?:{status?:number}})?.response?.status===403?"denied":"error");setMessage(getApiErrorMessage(e));}};
  const file=(e:React.ChangeEvent<HTMLInputElement>)=>{const f=e.target.files?.[0];if(!f)return;const reader=new FileReader();reader.onload=ev=>setCsv(String(ev.target?.result??""));reader.onerror=()=>{setState("error");setMessage("The CSV file could not be read. Save it as UTF-8 CSV and try again.");};reader.readAsText(f);};
  const check=async(e:FormEvent)=>{e.preventDefault();if(!csv.trim()){setState("validation");setMessage("Choose a staff CSV file before checking it.");return;}setState("loading");setMessage("");setJob(null);setErrors([]);try{const r=await staffImportService.check(tenantId,institutionId,csv);setJob(r.data);if(r.data.errorRows){const er=await staffImportService.errors(tenantId,r.data.importJobId);setErrors(er.data);}setState(r.data.validRows===0?"empty":"success");setMessage(r.data.errorRows? "The file was checked. Review the row messages, correct them, or import only the valid rows.":"The file was checked and all staff rows are ready to import.");}catch(e){setState((e as {response?:{status?:number}})?.response?.status===403?"denied":"error");setMessage(getApiErrorMessage(e));}};
  const start=async(mode:"CLEAN_ONLY"|"GOOD_ROWS_ONLY")=>{if(!job)return;setStarting(true);setState("loading");try{const r=await staffImportService.start(tenantId,job.importJobId,mode);setJob(r.data);setState("success");setMessage(`Staff import completed. ${r.data.validRows} staff members were added; ${r.data.errorRows} rows need attention.`);onComplete();}catch(e){setState((e as {response?:{status?:number}})?.response?.status===403?"denied":"error");setMessage(getApiErrorMessage(e));}finally{setStarting(false);}};
  const sheet=async()=>{if(!job)return;setState("loading");try{const r=await staffImportService.signInSheet(tenantId,job.importJobId);const url=URL.createObjectURL(r.data);const a=document.createElement("a");a.href=url;a.download="edu360-staff-sign-in-sheet.pdf";a.click();URL.revokeObjectURL(url);setState("success");setMessage("The one-time sign-in sheet was downloaded. Hand each row only to the person named; do not forward the full sheet.");}catch(e){setState((e as {response?:{status?:number}})?.response?.status===403?"denied":"error");setMessage(getApiErrorMessage(e));}};
  return <Modal isOpen={isOpen} onClose={onClose} kicker="STAFF ONBOARDING" title="Import staff from CSV" size="lg">
    <div style={{display:"grid",gap:"var(--space-3)"}}>
      <Notice tone="info" inline>Use the institution-specific template. Required columns include full name, sign-in email, mobile, role, joining date and employment type. Use semicolons for multiple subjects or classes. School classes: Class/Section (for example, Class 8/A). College classes: Program/Semester/Section (for example, BSc Computer Science/Semester 1/A). The optional academicYear column selects a year; leave it blank to use the current active academic year.</Notice>
      <div style={{display:"flex",gap:"var(--space-2)",flexWrap:"wrap"}}><Button variant="secondary" onClick={template}>Download school/college template</Button><label>Choose CSV <input type="file" accept=".csv,text/csv" onChange={file}/></label></div>
      <form onSubmit={check}><textarea value={csv} onChange={e=>setCsv(e.target.value)} rows={6} placeholder="Upload a CSV or paste CSV content" style={{width:"100%"}}/><div style={{display:"flex",justifyContent:"flex-end"}}><Button type="submit" busy={state==="loading"}>Check staff file</Button></div></form>
      {state==="loading"&&<Notice tone="info" inline>Checking or importing staff. Please wait.</Notice>}
      {message&&<Notice tone={state==="success"?"success":state==="validation"?"warning":"danger"} inline>{message}</Notice>}
      {state==="denied"&&<Notice tone="danger" inline>Access denied. Your role cannot import staff in this institution. Contact your Admin if this is unexpected.</Notice>}
      {job&&<><div style={{display:"flex",gap:"var(--space-3)"}}><Badge tone="neutral">{job.validRows} ready</Badge><Badge tone={job.errorRows?"danger":"success"}>{job.errorRows} errors</Badge></div>
        {errors.length>0&&<DataTable headers={["Row","Field","Message"]}>{errors.map(e=><tr key={e.id}><td>{e.rowNumber}</td><td>{e.fieldName||"Row"}</td><td>{e.errorMessage}</td></tr>)}</DataTable>}
        {job.status!=="COMPLETED"&&<div style={{display:"flex",gap:"var(--space-2)",justifyContent:"flex-end"}}><Button variant="secondary" disabled={starting||job.errorRows>0} onClick={()=>void start("CLEAN_ONLY")}>Import clean file</Button><Button disabled={starting||job.validRows===0} onClick={()=>void start("GOOD_ROWS_ONLY")}>Import {job.validRows} valid rows</Button></div>}
        {job.status==="COMPLETED"&&job.signInSheetAvailable&&<Button onClick={sheet} busy={state==="loading"}>Download C1 sign-in sheet</Button>}
      </>}
      {state==="empty"&&<Notice tone="warning" inline>No staff rows are ready. Correct the listed errors and check the file again.</Notice>}
    </div>
  </Modal>;
}
