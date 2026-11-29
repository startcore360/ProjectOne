import { useEffect,useState } from "react";
import { useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import { institutionService } from "../api/institutionService";
import { Link } from "react-router-dom";
import { Badge,Notice,Panel,SkeletonTable } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { staffReadinessService,type StaffReadiness } from "../../api/staffReadinessService";

export function StaffPeopleReadinessPage({tenantId,institutionId,institutionType}:{tenantId:string;institutionId:string;institutionType:"SCHOOL"|"COLLEGE"}) {
  const [data,setData]=useState<StaffReadiness|null>(null);const [loading,setLoading]=useState(true);
  const [error,setError]=useState("");const [denied,setDenied]=useState(false);
  useEffect(()=>{let live=true;setLoading(true);staffReadinessService.get(tenantId,institutionId).then(r=>{if(live)setData(r.data);})
    .catch(e=>{if(live){setDenied((e as {response?:{status?:number}})?.response?.status===403);setError(getApiErrorMessage(e));}})
    .finally(()=>{if(live)setLoading(false);});return()=>{live=false;};},[tenantId,institutionId]);
  return <Panel title="People readiness" description={institutionType==="COLLEGE"?"Staff, onboarding and department leadership gaps.":"Staff, onboarding and class and subject coverage."}>
    <div className="app-inline-form"><Link to={`/university/institutions/${institutionId}/leave-policy`}>Manage leave policy</Link><Link to={`/university/institutions/${institutionId}/leave-calendar`}>Staff away calendar</Link></div>
    {loading?<SkeletonTable rows={4}/>:denied?<Notice tone="danger" inline>Access denied. Your role cannot view People readiness. Contact your Admin if you need access.</Notice>:error?<Notice tone="danger" inline>{error}</Notice>:!data?<Notice tone="info" inline>People readiness is not available yet. Refresh this page or contact your Admin.</Notice>:
      <>
        <div style={{display:"grid",gridTemplateColumns:"repeat(3,minmax(0,1fr))",gap:"var(--space-3)",marginBottom:"var(--space-4)"}}>
          <div><div style={{fontSize:".8rem",color:"var(--color-text-muted)"}}>Staff</div><strong>{data.staffCount}</strong></div>
          <div><div style={{fontSize:".8rem",color:"var(--color-text-muted)"}}>Onboarding pending</div><strong>{data.onboardingPending}</strong></div>
          <div><div style={{fontSize:".8rem",color:"var(--color-text-muted)"}}>Gaps to fix</div><strong>{data.gapCount}</strong></div>
        </div>
        {data.gaps.length===0?<Notice tone="success" inline>No People readiness gaps were found. Keep staff records and academic assignments up to date.</Notice>:
          <div style={{display:"grid",gap:"var(--space-3)"}}>{data.gaps.map((gap,index)=><div key={gap.code+"-"+index} style={{display:"flex",justifyContent:"space-between",alignItems:"center",gap:"var(--space-3)",padding:"var(--space-2) 0",borderBottom:"1px solid var(--color-border-divider)"}}>
            <div><Badge tone="warning">{gap.code.replaceAll("_"," ")}</Badge><p>{gap.message}</p></div>
            <Link to={gap.route}>Fix this gap</Link>
          </div>)}</div>}
      </>}
  </Panel>;
}

export default function StaffPeopleReadinessRoutePage() {
  const tenantId=useAppSelector(state=>state.auth.user?.tenantId??"");
  const {institutionId=""}=useParams<{institutionId:string}>();
  const [institutionType,setInstitutionType]=useState<"SCHOOL"|"COLLEGE"|null>(null);
  const [error,setError]=useState("");
  useEffect(()=>{let live=true;if(!tenantId||!institutionId)return;
    institutionService.listInstitutions(tenantId).then(result=>{if(!live)return;const found=result.items.find(item=>item.institutionId===institutionId);if(found)setInstitutionType(found.institutionType);else setError("This institution is not available in your current access scope. Contact your Admin if this is unexpected.");})
      .catch(()=>{if(live)setError("Institution details could not be loaded. Refresh the page or contact your Admin.");});
    return()=>{live=false;};
  },[tenantId,institutionId]);
  if(error)return <Notice tone="danger" inline>{error}</Notice>;
  if(!tenantId||!institutionId||!institutionType)return <Panel title="People readiness"><Notice tone="info" inline>Loading institution details…</Notice></Panel>;
  return <StaffPeopleReadinessPage tenantId={tenantId} institutionId={institutionId} institutionType={institutionType}/>;
}
