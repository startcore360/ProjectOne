import { clearInstitutionsCache } from "../../../hooks";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { institutionService } from "../../institution-admin/api/institutionService";
import { staffService } from "../../institution-admin/api/staffService";
import { payrollService, type PayrollRunPreview } from "../api/payrollService";
import PayrollPage from "./PayrollPage";

vi.mock("../../institution-admin/api/institutionService",()=>({institutionService:{listInstitutions:vi.fn()}}));
vi.mock("../../institution-admin/api/staffService",()=>({staffService:{list:vi.fn()}}));
vi.mock("../api/payrollService",()=>({payrollService:{
  salaryComponents:vi.fn(),salaryTemplates:vi.fn(),salaryAssignments:vi.fn(),createSalaryTemplate:vi.fn(),
  saveSalaryComponent:vi.fn(),submitSalaryAssignment:vi.fn(),createDraft:vi.fn(),preview:vi.fn(),
  submit:vi.fn(),lock:vi.fn(),markPaid:vi.fn(),requestUnlock:vi.fn(),addAdjustment:vi.fn(),
  generatePayslips:vi.fn(),adminPayslips:vi.fn(),bankExport:vi.fn(),bankAccounts:vi.fn(),bankAccountsForRun:vi.fn(),downloadAdminPayslip:vi.fn(),
}}));

const institution={institutionId:"inst-1",institutionName:"Example School",institutionType:"SCHOOL"};
const run:PayrollRunPreview={
  payrollRunId:"run-1",institutionId:"inst-1",month:"2026-11",status:"DRAFT",
  grossTotal:42000,netTotal:40000,message:"Preview prepared",
  lines:[{payrollLineId:"line-1",staffProfileId:"staff-1",staffName:"Staff member",
    presentDays:20,halfDays:1,paidLeaveDays:1,lossOfPayDays:1,unpaidOffDays:0,workingDays:22,
    basic:30000,earnings:5000,deductions:1000,lossOfPay:1000,gross:35000,net:33000,
    plainBreakdown:"Pay is based on attendance and approved leave.",runCreatorPayee:false,currentViewerPayee:false,adjustments:[]}],
};

function renderPayroll(actions:string[]=["STAFF_RECORD_MANAGE","STAFF_RECORD_VIEW","SALARY_STRUCTURE_EDIT","SALARY_INDIVIDUAL_VIEW","PAYROLL_GENERATE","PAYROLL_VERIFY"]){
  const store=configureStore({reducer:{auth:authReducer,tenantPermissions:tenantPermissionsReducer}});
  store.dispatch(setUser({id:"user-1",displayName:"Admin",tenantId:"tenant-1",userType:"STAFF",
    platformRole:null,roleCode:"SCHOOL_ADMIN",roleName:"School Admin",photoUrl:null,mustChangePassword:false}));
  store.dispatch(setTenantPermissions({tenantId:"tenant-1",userAccountId:"user-1",
    activeRoleCode:"SCHOOL_ADMIN",activeRoleName:"School Admin",allowedActions:actions}));
  return render(<MemoryRouter initialEntries={["/admin/payroll"]}><Provider store={store}><PayrollPage/></Provider></MemoryRouter>);
}

describe("PayrollPage",()=>{
  beforeEach(()=>{
    vi.clearAllMocks(); clearInstitutionsCache();
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({items:[institution]} as never);
    vi.mocked(payrollService.salaryComponents).mockResolvedValue([]);
    vi.mocked(payrollService.salaryTemplates).mockResolvedValue([]);
    vi.mocked(payrollService.bankAccounts).mockResolvedValue([]);
    vi.mocked(payrollService.bankAccountsForRun).mockResolvedValue([]);
    vi.mocked(payrollService.adminPayslips).mockResolvedValue([]);
    vi.mocked(staffService.list).mockResolvedValue({items:[],page:{limit:100,nextCursor:null,hasMore:false,totalCount:0}});
  });

  it("shows a loading skeleton while institution data is pending",()=>{
    vi.mocked(institutionService.listInstitutions).mockReturnValue(new Promise(()=>{}));
    renderPayroll();
    expect(screen.getByText("Loading salary and payroll")).toBeInTheDocument();
  });

  it("denies a role without payroll or staff-record access",async()=>{
    renderPayroll([]);
    expect(await screen.findByText(/open Approvals in the menu/i)).toBeInTheDocument();
    expect(institutionService.listInstitutions).not.toHaveBeenCalled();
    expect(payrollService.createDraft).not.toHaveBeenCalled();
  });

  it("hides salary setup from a payroll operator who can view and run but cannot edit salary structure",async()=>{
    renderPayroll(["SALARY_INDIVIDUAL_VIEW","PAYROLL_GENERATE","STAFF_RECORD_VIEW"]);
    expect(await screen.findByRole("tab",{name:"Payroll run"})).toBeInTheDocument();
    expect(screen.queryByRole("tab",{name:"Salary setup"})).not.toBeInTheDocument();
    expect(payrollService.salaryComponents).not.toHaveBeenCalled();
    expect(payrollService.salaryTemplates).not.toHaveBeenCalled();
  });

  it("shows the empty staff/template state without presenting a false payroll result",async()=>{
    renderPayroll();
    expect(await screen.findByText("No salary templates yet")).toBeInTheDocument();
    expect(screen.getByText("No salary components yet")).toBeInTheDocument();
    expect(screen.queryByText("Payroll is ready")).not.toBeInTheDocument();
  });

  it("renders a readable error state when institution data cannot be loaded",async()=>{
    vi.mocked(institutionService.listInstitutions).mockRejectedValue(new Error("The institution service is unavailable."));
    renderPayroll();
    expect(await screen.findByText("Payroll could not be loaded")).toBeInTheDocument();
  });

  it("lists missing staff payout details and links to the staff record without showing account numbers",async()=>{
    vi.mocked(payrollService.bankAccounts).mockResolvedValue([{
      staffProfileId:"staff-1",staffCode:"ST-1",staffName:"Staff member",
      accountHolderName:null,bankName:null,maskedAccountNumber:null,ifscCode:null,effectiveFrom:null,status:"MISSING",
    }]);
    renderPayroll();
    fireEvent.click(await screen.findByRole("tab",{name:"Bank export"}));
    expect((await screen.findAllByText("Bank details missing")).length).toBeGreaterThan(0);
    expect(screen.getByRole("link",{name:"Open staff record"})).toHaveAttribute("href","/school/staff/staff-1");
  });

  it("uses the selected payroll run to list missing bank details for its exact staff lines",async()=>{
    vi.mocked(payrollService.createDraft).mockResolvedValue({...run,status:"LOCKED"});
    vi.mocked(payrollService.adminPayslips).mockResolvedValue([]);
    vi.mocked(payrollService.bankAccountsForRun).mockResolvedValue([{
      staffProfileId:"former-staff",staffCode:"FORMER-1",staffName:"Former staff member",
      accountHolderName:null,bankName:null,maskedAccountNumber:null,ifscCode:null,effectiveFrom:null,status:"MISSING",
    }]);
    renderPayroll();
    fireEvent.click(await screen.findByRole("tab",{name:"Payroll run"}));
    fireEvent.click(screen.getByRole("button",{name:"Create draft preview"}));
    expect(await screen.findByText(/Payroll draft prepared/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("tab",{name:"Bank export"}));
    expect((await screen.findAllByText("Bank details missing")).length).toBeGreaterThan(0);
    expect((await screen.findAllByText("Former staff member")).length).toBeGreaterThan(0);
    expect(screen.getByRole("link",{name:"Open staff record"})).toHaveAttribute("href","/school/staff/former-staff");
  });

  it("shows only the masked last four digits in the Admin bank details table",async()=>{
    vi.mocked(payrollService.bankAccounts).mockResolvedValue([{
      staffProfileId:"staff-1",staffCode:"ST-1",staffName:"Staff member",
      accountHolderName:"Staff member",bankName:"Example Bank",maskedAccountNumber:"•••• 9012",
      ifscCode:"ABCD0123456",effectiveFrom:"2026-01-01",status:"AVAILABLE",
    }]);
    renderPayroll();
    fireEvent.click(await screen.findByRole("tab",{name:"Bank export"}));
    expect(await screen.findByText("•••• 9012")).toBeInTheDocument();
    expect(screen.queryByText("123456789012")).not.toBeInTheDocument();
  });

  it("flags a run creator or staff payee line so a second approver is required",async()=>{
    vi.mocked(payrollService.createDraft).mockResolvedValue({
      ...run,
      lines:[{...run.lines[0],runCreatorPayee:true,currentViewerPayee:true}],
    });
    renderPayroll();
    fireEvent.click(await screen.findByRole("tab",{name:"Payroll run"}));
    fireEvent.click(screen.getByRole("button",{name:"Create draft preview"}));
    expect(await screen.findByText(/A different approver must approve the run/i)).toBeInTheDocument();
  });

  it("UD-59: says how many unpaid days are off days, only when there are some",async()=>{
    vi.mocked(payrollService.createDraft).mockResolvedValue({
      ...run,
      lines:[{...run.lines[0],lossOfPayDays:4,unpaidOffDays:2},{...run.lines[0],payrollLineId:"line-2",lossOfPayDays:3,unpaidOffDays:1},{...run.lines[0],payrollLineId:"line-3"}],
    });
    renderPayroll();
    fireEvent.click(await screen.findByRole("tab",{name:"Payroll run"}));
    fireEvent.click(screen.getByRole("button",{name:"Create draft preview"}));
    expect(await screen.findByText(/4 unpaid \(2 off days between leave days\)$/)).toBeInTheDocument();
    expect(screen.getByText(/3 unpaid \(1 off day between leave days\)$/)).toBeInTheDocument();
    expect(screen.getByText(/1 unpaid$/)).toBeInTheDocument();
  });

  it("creates an idempotent draft preview and exposes the independent approval action",async()=>{
    vi.mocked(payrollService.createDraft).mockResolvedValue(run);
    renderPayroll();
    fireEvent.click(await screen.findByRole("tab",{name:"Payroll run"}));
    fireEvent.click(screen.getByRole("button",{name:"Create draft preview"}));
    expect(await screen.findByText("Staff member",{selector:"strong"})).toBeInTheDocument();
    expect(await screen.findByRole("button",{name:"Submit for approval"})).toBeInTheDocument();
    expect(payrollService.createDraft).toHaveBeenCalledWith("tenant-1","inst-1",expect.any(String));
  });

  it("adds a salary component from its name alone: no code is asked for, and one is made from the name",async()=>{
    vi.mocked(payrollService.saveSalaryComponent).mockResolvedValue({} as never);
    renderPayroll();
    fireEvent.click(await screen.findByRole("button",{name:"Add component"}));
    expect(screen.queryByLabelText(/Component code/i)).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Component name/i),{target:{value:"House rent allowance"}});
    fireEvent.change(screen.getByLabelText(/Amount/i),{target:{value:"5000"}});
    fireEvent.click(screen.getByRole("button",{name:"Save component"}));
    await vi.waitFor(()=>expect(payrollService.saveSalaryComponent).toHaveBeenCalled());
    const sent=vi.mocked(payrollService.saveSalaryComponent).mock.calls[0][2] as {componentCode:string;componentName?:string;amount:number|null};
    expect(sent.componentCode).toBe("HOUSE_RENT_ALLOWANCE");
    expect(sent.componentName).toBe("House rent allowance");
    expect(sent.amount).toBe(5000);
  });
  it("NEW-08: offers to send the salary without the component that repeats the basic",async()=>{
    vi.mocked(payrollService.salaryComponents).mockResolvedValue([
      {componentId:"c-basic",componentName:"Basic Pay",componentKind:"EARNING",calculationBasis:"FIXED",amount:25000,percentage:null,statutory:false},{componentId:"c-hra",componentName:"HRA",componentKind:"EARNING",calculationBasis:"PERCENTAGE_OF_BASIC",amount:null,percentage:40,statutory:false},
    ] as never);
    vi.mocked(payrollService.salaryTemplates).mockResolvedValue([{templateId:"t1",staffCategory:"TEACHING",templateName:"Teaching staff standard",basicAmount:25000,
      components:[{componentId:"c-basic",amount:25000,percentage:null},{componentId:"c-hra",amount:null,percentage:40}]}]);
    vi.mocked(payrollService.salaryAssignments).mockResolvedValue([]);
    vi.mocked(staffService.list).mockResolvedValue({items:[{id:"s1",fullName:"Asha Rao"}],page:{limit:100,nextCursor:null,hasMore:false,totalCount:1}} as never);
    vi.mocked(payrollService.submitSalaryAssignment)
      .mockRejectedValueOnce({isAxiosError:true,response:{status:422,data:{status:422,code:"SALARY_BASIC_DUPLICATED",error:"This salary already pays a monthly basic of 25000."}}})
      .mockResolvedValueOnce({} as never);
    renderPayroll();
    fireEvent.click(await screen.findByRole("button",{name:"Set salary"}));
    fireEvent.change(screen.getByLabelText(/Staff member/),{target:{value:"s1"}});
    fireEvent.change(screen.getByLabelText(/Salary template/),{target:{value:"t1"}});
    fireEvent.change(screen.getByLabelText(/Reason for salary change/),{target:{value:"New joiner salary"}});
    fireEvent.click(screen.getByRole("button",{name:"Submit for approval"}));

    const fix=await screen.findByRole("button",{name:"Leave out the repeated basic and submit"});
    expect(screen.getByText(/also adds Basic Pay, which\s+pays basic a second time/)).toBeInTheDocument();
    fireEvent.click(fix);
    await vi.waitFor(()=>expect(payrollService.submitSalaryAssignment).toHaveBeenCalledTimes(2));
    const second=vi.mocked(payrollService.submitSalaryAssignment).mock.calls[1][2] as {components:{componentId:string}[]};
    expect(second.components.map((c)=>c.componentId)).toEqual(["c-hra"]);
  });
  it("FN-49: the template form warns that a 'basic' line pays basic twice and shows the monthly total",async()=>{
    vi.mocked(payrollService.salaryComponents).mockResolvedValue([
      {componentId:"c-basic",componentCode:"BP",componentName:"Basic Pay",componentKind:"EARNING",calculationBasis:"FIXED",amount:25000,percentage:null,statutory:false},
      {componentId:"c-hra",componentCode:"HRA",componentName:"HRA",componentKind:"EARNING",calculationBasis:"PERCENTAGE_OF_BASIC",amount:null,percentage:40,statutory:false},
    ] as never);
    vi.mocked(payrollService.salaryTemplates).mockResolvedValue([]);
    vi.mocked(payrollService.salaryAssignments).mockResolvedValue([]);
    vi.mocked(staffService.list).mockResolvedValue({items:[],page:{limit:100,nextCursor:null,hasMore:false,totalCount:0}} as never);
    renderPayroll();
    fireEvent.click(await screen.findByRole("button",{name:"New template"}));
    fireEvent.change(screen.getByLabelText(/Monthly basic salary/),{target:{value:"26000"}});
    fireEvent.click(screen.getByLabelText("HRA"));
    expect(screen.getByText(/Monthly earnings before deductions: ₹36,400/)).toBeInTheDocument();
    expect(screen.queryByText(/pays basic a second time/)).toBeNull();
    fireEvent.click(screen.getByLabelText("Basic Pay"));
    expect(screen.getByText(/Basic Pay pays basic a second time/)).toBeInTheDocument();
  });

  it("submits payroll only after the confirm step, and payslips can show another month",async()=>{
    vi.mocked(payrollService.createDraft).mockResolvedValue(run);
    vi.mocked(payrollService.submit).mockResolvedValue({...run,status:"SUBMITTED"} as never);
    renderPayroll();
    fireEvent.click(await screen.findByRole("tab",{name:"Payroll run"}));
    fireEvent.click(screen.getByRole("button",{name:"Create draft preview"}));
    fireEvent.click(await screen.findByRole("button",{name:"Submit for approval"}));
    const yes=await screen.findByRole("button",{name:"Yes, submit"});
    expect(payrollService.submit).not.toHaveBeenCalled();
    fireEvent.click(yes);
    await vi.waitFor(()=>expect(payrollService.submit).toHaveBeenCalledTimes(1));
    fireEvent.click(screen.getByRole("tab",{name:"Payslips"}));
    expect(screen.getByRole("button",{name:"Show month"})).toBeInTheDocument();
  });
});
