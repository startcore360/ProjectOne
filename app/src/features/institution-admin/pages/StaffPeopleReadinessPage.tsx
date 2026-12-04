import { useEffect,useState } from "react";
import { useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import { institutionService } from "../api/institutionService";
import { Link } from "react-router-dom";
import { Badge,DataTable,Kpi,Notice,PageHeader,Panel,SkeletonTable } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { staffReadinessService,type StaffReadiness } from "../api/staffReadinessService";

export function StaffPeopleReadinessPage({tenantId,institutionId,institutionType}:{tenantId:string;institutionId:string;institutionType:"SCHOOL"|"COLLEGE"}) {
  const [data,setData]=useState<StaffReadiness|null>(null);const [loading,setLoading]=useState(true);
  const [error,setError]=useState("");const [denied,setDenied]=useState(false);
  useEffect(()=>{let live=true;setLoading(true);staffReadinessService.get(tenantId,institutionId).then(r=>{if(live)setData(r.data);})
    .catch(e=>{if(live){setDenied((e as {response?:{status?:number}})?.response?.status===403);setError(getApiErrorMessage(e));}})
    .finally(()=>{if(live)setLoading(false);});return()=>{live=false;};},[tenantId,institutionId]);
  const readableCode=(code:string)=>code.replaceAll("_"," ").toLowerCase().replace(/^./,c=>c.toUpperCase());
  return <div className="app-page">
    <PageHeader title="People readiness" description={institutionType==="COLLEGE"?"What is still missing for staff, joining tasks and department heads.":"What is still missing for staff, joining tasks and class and subject cover."}
      actions={<><Link className="eds-button eds-button--secondary" to="/university/staff">Back to staff</Link><Link className="eds-button eds-button--secondary" to={`/university/institutions/${institutionId}/leave-policy`}>Manage leave policy</Link><Link className="eds-button eds-button--secondary" to={`/university/institutions/${institutionId}/leave-calendar`}>Staff away calendar</Link></>}/>
    {loading?<SkeletonTable rows={4}/>:denied?<Notice tone="danger" inline>Access denied. Your role cannot view People readiness. Contact your Admin if you need access.</Notice>:error?<Notice tone="danger" inline>{error}</Notice>:!data?<Notice tone="info" inline>People readiness is not available yet. Refresh this page or contact your Admin.</Notice>:
      <>
        <div className="kpi-grid">
          <Kpi label="Staff" value={data.staffCount} icon="users" showSparkline={false} />
          <Kpi label="Joining tasks pending" value={data.onboardingPending} icon="clock" showSparkline={false} />
          <Kpi label="Gaps to fix" value={data.gapCount} icon="alert" showSparkline={false} />
        </div>
        <Panel title="What to fix" description="Fix these one at a time. Each button opens the right screen.">
          {data.gaps.length===0?<Notice tone="success" inline>No People readiness gaps were found. Keep staff records and academic assignments up to date.</Notice>:
            <DataTable headers={["Area","What is missing","Action"]} ariaLabel="People readiness gaps">
              {data.gaps.map((gap,index)=><tr key={gap.code+"-"+index}><td><Badge tone="warning">{readableCode(gap.code)}</Badge></td><td>{gap.message}</td><td><Link className="eds-button eds-button--secondary eds-button--sm" to={gap.route}>Fix this gap</Link></td></tr>)}
            </DataTable>}
        </Panel>
      </>}
  </div>;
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
