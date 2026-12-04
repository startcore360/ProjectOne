import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Button, DateField, EmptyState, ErrorState, Notice, Panel, SkeletonPage, StatusBadge, TextField } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { payrollService, type OwnBankAccount } from "../api/payrollService";
import { isNoStaffProfileError } from "../../../components/feedback/noStaffProfile";

type Props = { tenantId: string };

export default function MyBankAccountSection({ tenantId }: Props) {
  const [rows,setRows]=useState<OwnBankAccount[]>([]);
  const [loading,setLoading]=useState(true);
  const [saving,setSaving]=useState(false);
  const [error,setError]=useState("");
  const [noStaffProfile,setNoStaffProfile]=useState(false);
  const [message,setMessage]=useState("");
  const [selectedInstitution,setSelectedInstitution]=useState("");
  const [draft,setDraft]=useState({accountHolderName:"",bankName:"",accountNumber:"",ifscCode:"",effectiveFrom:new Date().toISOString().slice(0,10)});

  const load=useCallback(async()=>{
    setLoading(true);setError("");
    try {
      const result=await payrollService.myBankAccounts(tenantId);
      setRows(result);
      setSelectedInstitution((current)=>current || result[0]?.institutionId || "");
    } catch(err) { if(isNoStaffProfileError(err)) setNoStaffProfile(true); else setError(getApiErrorMessage(err)); }
    finally { setLoading(false); }
  },[tenantId]);

  useEffect(()=>{void load();},[load]);

  const submit=async(event:FormEvent<HTMLFormElement>)=>{
    event.preventDefault();
    if(!selectedInstitution)return;
    setSaving(true);setError("");setMessage("");
    try {
      await payrollService.requestBankAccountChange(tenantId,selectedInstitution,draft);
      setMessage("Your bank account change was sent for approval. It will be used only after an authorised approver accepts it and the effective date arrives.");
      setDraft({accountHolderName:"",bankName:"",accountNumber:"",ifscCode:"",effectiveFrom:new Date().toISOString().slice(0,10)});
      await load();
    } catch(err) { setError(getApiErrorMessage(err)); }
    finally { setSaving(false); }
  };

  if(loading && rows.length===0)return <Panel title="My bank account"><SkeletonPage title="Loading your bank account" tableRows={2}/></Panel>;

  // The payslip page already explains that no staff profile is linked.
  if(noStaffProfile)return null;

  return <Panel title="My bank account" description="Your payout details are private. Every time the full account number is shown, the access is recorded. Changes need institution approval.">
    {error&&<ErrorState title="Bank details could not be loaded or saved" message={error} action={<Button variant="secondary" onClick={()=>void load()}>Try again</Button>}/>}
    {message&&<Notice tone="success" inline>{message}</Notice>}
    {rows.length===0&&!loading?<EmptyState title="No institution linked" description="Your staff account is not linked to an active school or college. Contact your institution Admin."/>:
      <div className="payroll-self-bank-list">
        {rows.map((row)=><section className="payroll-self-bank-card" key={row.institutionId}>
          <div className="payroll-self-bank-heading"><strong>{row.institutionName}</strong>
            <StatusBadge status={row.changePending?"PENDING":row.status==="AVAILABLE"?"ACTIVE":"MISSING"}/>
          </div>
          {row.status==="AVAILABLE"?<>
            <p><strong>Account holder:</strong> {row.accountHolderName}</p>
            <p><strong>Bank:</strong> {row.bankName}</p>
            <p><strong>Account number:</strong> {row.accountNumber}</p>
            <p><strong>IFSC:</strong> {row.ifscCode}</p>
            <p><strong>Effective from:</strong> {row.effectiveFrom}</p>
          </>:<Notice tone="warning" inline>No approved payout account is on file for this institution. Add your account below to request approval.</Notice>}
          {row.changePending&&<Notice tone="info" inline>A bank account change is awaiting an independent approver. Your current approved account remains in use until the new revision is approved and effective.</Notice>}
          <Button size="sm" variant="secondary" onClick={()=>setSelectedInstitution(row.institutionId)}>Request a change for this institution</Button>
        </section>)}
      </div>}
    {rows.length>0&&<form className="payroll-self-bank-form" onSubmit={(event)=>void submit(event)}>
      <h3>Request bank account change</h3>
      <Notice tone="info" inline>Do not share these details outside your institution. Your request is reviewed through the existing approval inbox; you cannot approve your own request.</Notice>
      <label className="app-field"><span>Institution</span><select value={selectedInstitution} onChange={(event)=>setSelectedInstitution(event.target.value)} required>
        {rows.map((row)=><option key={row.institutionId} value={row.institutionId}>{row.institutionName}</option>)}
      </select></label>
      <TextField id="bank-account-holder" label="Account holder name" required value={draft.accountHolderName} onChange={(event)=>setDraft((current)=>({...current,accountHolderName:event.target.value}))}/>
      <TextField id="bank-name" label="Bank name" required value={draft.bankName} onChange={(event)=>setDraft((current)=>({...current,bankName:event.target.value}))}/>
      <TextField id="bank-account-number" label="Account number" required value={draft.accountNumber} onChange={(event)=>setDraft((current)=>({...current,accountNumber:event.target.value}))}/>
      <TextField id="bank-ifsc" label="IFSC code" required value={draft.ifscCode} onChange={(event)=>setDraft((current)=>({...current,ifscCode:event.target.value.toUpperCase()}))}/>
      <DateField id="bank-effective-from" label="Effective from" required value={draft.effectiveFrom} onChange={(event)=>setDraft((current)=>({...current,effectiveFrom:event.target.value}))}/>
      <Button type="submit" busy={saving} disabled={saving||rows.some((row)=>row.institutionId===selectedInstitution&&row.changePending)}>Send for approval</Button>
    </form>}
  </Panel>;
}
