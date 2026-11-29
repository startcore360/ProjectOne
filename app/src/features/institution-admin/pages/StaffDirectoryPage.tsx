import { useCallback,useEffect,useState } from "react";
import { Badge,Button,Notice,Panel,SkeletonTable } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { staffService,type StaffProfile } from "../api/staffService";
import { StaffImportModal } from "../components/staff/StaffImportModal";
import { StaffOnboardingChecklistPanel } from "../components/staff/StaffOnboardingChecklistPanel";

/** Small staff directory surface created because the previously referenced StaffDirectoryPage path was absent. */
export function StaffDirectoryPage({tenantId,institutionId}:{tenantId:string;institutionId:string}) {
  const [items,setItems]=useState<StaffProfile[]>([]);const [loading,setLoading]=useState(true);
  const [error,setError]=useState("");const [denied,setDenied]=useState(false);const [selected,setSelected]=useState<StaffProfile|null>(null);
  const [importOpen,setImportOpen]=useState(false);const [success,setSuccess]=useState("");
  const load=useCallback(async()=>{setLoading(true);setError("");setDenied(false);try{const result=await staffService.list(tenantId);setItems(result.items);setSelected(current=>current?result.items.find(x=>x.id===current.id)??null:result.items[0]??null);}catch(e){setDenied((e as {response?:{status?:number}})?.response?.status===403);setError(getApiErrorMessage(e));}finally{setLoading(false);}},[tenantId]);
  useEffect(()=>{void load();},[load]);
  return <div style={{display:"grid",gap:"var(--space-4)"}}>
    <Panel title="Staff" description="Manage staff records and complete onboarding tasks.">
      <div style={{display:"flex",justifyContent:"space-between",alignItems:"center",marginBottom:"var(--space-3)"}}>
        <Badge tone="neutral">{items.length} staff members</Badge>
        <Button onClick={()=>{setImportOpen(true);setSuccess("");}}>Import staff CSV</Button>
      </div>
      {loading?<SkeletonTable rows={5}/>:denied?<Notice tone="danger" inline>Access denied. Your role cannot view staff records. Contact your Admin if you need access.</Notice>:error?<Notice tone="danger" inline>{error}</Notice>:items.length===0?<Notice tone="info" inline>No staff members are listed for this institution yet. Add a staff member or import a staff CSV.</Notice>:
        <div style={{display:"grid",gridTemplateColumns:"minmax(180px,1fr) minmax(0,2fr)",gap:"var(--space-3)"}}>
          <div>{items.map(item=><button type="button" key={item.id} onClick={()=>setSelected(item)} style={{display:"block",width:"100%",textAlign:"left",padding:"var(--space-2)",border:0,background:selected?.id===item.id?"var(--color-bg-subtle)":"transparent",cursor:"pointer"}}><strong>{item.fullName}</strong><div style={{fontSize:".8rem",color:"var(--color-text-muted)"}}>{item.staffCode}</div></button>)}</div>
          <div>{selected?<><h3>{selected.fullName}</h3><p>Staff code: {selected.staffCode} · Status: {selected.employmentStatus}</p><StaffOnboardingChecklistPanel tenantId={tenantId} institutionId={institutionId} staffId={selected.id}/></>:<Notice tone="info" inline>Select a staff member to view onboarding.</Notice>}</div>
        </div>}
      {success&&<Notice tone="success" inline>{success}</Notice>}
    </Panel>
    <StaffImportModal tenantId={tenantId} institutionId={institutionId} isOpen={importOpen} onClose={()=>setImportOpen(false)} onComplete={()=>{setSuccess("Staff import completed. The directory has been refreshed.");void load();}}/>
  </div>;
}
