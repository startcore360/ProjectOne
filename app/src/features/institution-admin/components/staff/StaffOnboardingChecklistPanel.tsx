import { useEffect, useState } from "react";
import { Button, Notice, Panel, SkeletonTable, useReasonDialog } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { staffService, type StaffOnboardingChecklistItem } from "../../api/staffService";

export function StaffOnboardingChecklistPanel({tenantId,institutionId,staffId}:{tenantId:string;institutionId:string;staffId:string}) {
  const [items,setItems]=useState<StaffOnboardingChecklistItem[]>([]);const [loading,setLoading]=useState(true);
  const [saving,setSaving]=useState<string|null>(null);const [error,setError]=useState("");const [success,setSuccess]=useState("");const [denied,setDenied]=useState(false);
  const {ask,dialog}=useReasonDialog();
  const load=async()=>{setLoading(true);setError("");setDenied(false);try{setItems(await staffService.getOnboardingChecklist(tenantId,institutionId,staffId));}catch(e){setDenied((e as {response?:{status?:number}})?.response?.status===403);setError(getApiErrorMessage(e));}finally{setLoading(false);}};
  useEffect(()=>{void load();},[tenantId,institutionId,staffId]);
  const update=async(item:StaffOnboardingChecklistItem,status:"PENDING"|"DONE"|"WAIVED")=>{let waivedReason:string|undefined;if(status==="WAIVED"){waivedReason=(await ask({title:"Waive this item",description:"The item is marked as not needed. The reason is kept in the staff record.",label:"Reason for waiving",confirmLabel:"Waive item"}))??undefined;if(!waivedReason){setError("A reason is required before an item can be waived.");return;}}
    setSaving(item.itemId);setError("");setSuccess("");try{const updated=await staffService.updateOnboardingChecklistItem(tenantId,institutionId,staffId,item.itemId,{status,waivedReason});setItems(old=>old.map(x=>x.itemId===updated.itemId?updated:x));setSuccess("The onboarding checklist was updated. Contact your Admin if the item status looks incorrect.");}catch(e){setDenied((e as {response?:{status?:number}})?.response?.status===403);setError(getApiErrorMessage(e));}finally{setSaving(null);}};
  return <><Panel title="Staff onboarding checklist" description="Track documents and setup tasks for this staff member. Leave and salary items remain waiting until their setup is available.">
    {loading?<SkeletonTable rows={4}/>:denied?<Notice tone="danger" inline>Access denied. Your role cannot view this staff checklist. Contact your Admin if you need access.</Notice>:error?<Notice tone="danger" inline>{error}</Notice>:items.length===0?<Notice tone="info" inline>No checklist items are configured for this institution. Ask your Admin to set the checklist template.</Notice>:
      <>{success&&<Notice tone="success" inline>{success}</Notice>}<div style={{display:"grid",gap:"var(--space-2)"}}>{items.map(item=><div key={item.itemId} style={{display:"flex",justifyContent:"space-between",gap:"var(--space-3)",alignItems:"center",borderBottom:"1px solid var(--color-border-divider)",padding:"var(--space-2) 0"}}>
        <div><strong>{item.label}</strong><div style={{fontSize:".8rem",color:"var(--color-text-muted)"}}>{item.owner} · {item.displayStatus.replaceAll("_"," ").toLowerCase()}{item.dueDate?" · Due "+item.dueDate:""}{item.waivedReason?" · Reason: "+item.waivedReason:""}</div></div>
        <div style={{display:"flex",gap:"var(--space-1)",flexWrap:"wrap"}}><Button size="sm" variant="secondary" disabled={!!saving} busy={saving===item.itemId} onClick={()=>void update(item,"DONE")}>Done</Button><Button size="sm" variant="tertiary" disabled={!!saving} onClick={()=>void update(item,"WAIVED")}>Waive</Button></div>
      </div>)}</div></>}
  </Panel>{dialog}</>;
}
