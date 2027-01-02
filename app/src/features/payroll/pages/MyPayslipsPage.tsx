import { useCallback, useEffect, useState } from "react";
import { Button, DataTable, EmptyState, ErrorState, Notice, PageHeader, Panel, PermissionDeniedState, SkeletonPage } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { NoStaffProfileNotice } from "../../../components/feedback/NoStaffProfileNotice";
import { isNoStaffProfileError, isSchoolRoleCode } from "../../../components/feedback/noStaffProfile";
import { payrollService, type Payslip } from "../api/payrollService";
import MyBankAccountSection from "./MyBankAccountSection";
import MySalarySection from "./MySalarySection";

export default function MyPayslipsPage() {
  const tenantId=useAppSelector((state)=>state.auth.user?.tenantId);
  const {can,loading:permissionLoading}=useTenantAccess();
  const allowed=can("SELF_SERVICE_VIEW");
  const [rows,setRows]=useState<Payslip[]>([]);
  const [loading,setLoading]=useState(true);
  const [downloading,setDownloading]=useState("");
  const [error,setError]=useState("");
  const [noProfile,setNoProfile]=useState(false);
  const roleCode=useAppSelector((state)=>state.auth.user?.roleCode);

  const load=useCallback(async()=>{
    if(!tenantId || !allowed){setLoading(false);return;}
    setLoading(true);setError("");setNoProfile(false);
    try{setRows(await payrollService.myPayslips(tenantId));}
    catch(err){if(isNoStaffProfileError(err))setNoProfile(true);else setError(getApiErrorMessage(err));}
    finally{setLoading(false);}
  },[tenantId,allowed]);

  useEffect(()=>{void load();},[load]);

  const download=async(payslip:Payslip)=>{
    if(!tenantId)return;
    setDownloading(payslip.payslipId);setError("");
    try{
      const blob=await payrollService.downloadMyPayslip(tenantId,payslip.payslipId);
      const url=URL.createObjectURL(blob);
      const anchor=document.createElement("a");
      anchor.href=url;anchor.download=`payslip-${payslip.month}.pdf`;anchor.click();
      URL.revokeObjectURL(url);
    }catch(err){setError(getApiErrorMessage(err));}
    finally{setDownloading("");}
  };

  if(permissionLoading||loading&&!rows.length)return <SkeletonPage title="Loading your payslips" tableRows={4}/>;
  if(!allowed)return <div className="app-page"><PageHeader title="My payslips" description="Your private salary documents."/><PermissionDeniedState details={{reasonCode:null,actionCode:null,actionDescription:null,heldBy:[],message:"Your active staff role does not have self-service access. Contact your institution Admin."}} variant="page"/></div>;
  if(!tenantId)return <div className="app-page"><ErrorState title="Institution session unavailable" message="Sign in with your institution account to view your payslips."/></div>;
  if(noProfile)return <div className="app-page">
    <PageHeader title="My payslips" description="Only you can open payslips issued for your staff account."/>
    <NoStaffProfileNotice school={isSchoolRoleCode(roleCode)} feature="Your payslips"/>
  </div>;

  return <div className="app-page">
    <PageHeader title="My payslips" description="Only you can open payslips issued for your staff account."/>
    {error&&<ErrorState title="Payslip could not be opened" message={error} action={<Button variant="secondary" onClick={()=>void load()}>Try again</Button>}/>}
    <Notice tone="info" inline>Every salary and payslip view is recorded in the institution's salary-access audit. Institution Admins cannot change your personal payslip access.</Notice>
    <MySalarySection tenantId={tenantId}/>
    <MyBankAccountSection tenantId={tenantId}/>
    <Panel title="Your payslips" description="Payslips appear after the institution locks the relevant payroll month.">
      {rows.length===0?<EmptyState title="No payslips available" description="Your institution has not issued a locked-month payslip yet. Contact your institution Admin if you expected one."/>:
        <DataTable headers={["Month","Staff member","Payslip"]} pagination={false}>
          {rows.map((row)=><tr key={row.payslipId}>
            <td>{row.month}</td><td>{row.staffName}</td>
            <td><Button size="sm" variant="secondary" onClick={()=>void download(row)} busy={downloading===row.payslipId}>Download PDF</Button></td>
          </tr>)}
        </DataTable>}
    </Panel>
  </div>;
}
