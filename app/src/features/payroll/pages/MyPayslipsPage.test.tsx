import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer,{setUser} from "../../../store/slices/authSlice";
import tenantPermissionsReducer,{setTenantPermissions} from "../../../store/slices/tenantPermissionsSlice";
import { payrollService } from "../api/payrollService";
import MyPayslipsPage from "./MyPayslipsPage";

vi.mock("../api/payrollService",()=>({payrollService:{mySalary:vi.fn(),myPayslips:vi.fn(),downloadMyPayslip:vi.fn(),myBankAccounts:vi.fn(),requestBankAccountChange:vi.fn()}}));

function renderPage(actions:string[]=["SELF_SERVICE_VIEW"]){
  const store=configureStore({reducer:{auth:authReducer,tenantPermissions:tenantPermissionsReducer}});
  store.dispatch(setUser({id:"staff-user",displayName:"Staff",tenantId:"tenant-1",userType:"STAFF",
    platformRole:null,roleCode:"STAFF",roleName:"Staff",photoUrl:null,mustChangePassword:false}));
  store.dispatch(setTenantPermissions({tenantId:"tenant-1",userAccountId:"staff-user",
    activeRoleCode:"STAFF",activeRoleName:"Staff",allowedActions:actions}));
  return render(<MemoryRouter><Provider store={store}><MyPayslipsPage/></Provider></MemoryRouter>);
}

describe("MyPayslipsPage",()=>{
  beforeEach(()=>{vi.clearAllMocks();vi.mocked(payrollService.myBankAccounts).mockResolvedValue([]);vi.mocked(payrollService.mySalary).mockResolvedValue([]);});

  it("shows a loading skeleton while the staff payslip list is pending",()=>{
    vi.mocked(payrollService.myPayslips).mockReturnValue(new Promise(()=>{}));
    renderPage();
    expect(screen.getByText("Loading your payslips")).toBeInTheDocument();
  });

  it("shows only the signed-in staff member's returned payslip rows",async()=>{
    vi.mocked(payrollService.myPayslips).mockResolvedValue([{
      payslipId:"slip-1",fileId:"file-1",staffProfileId:"staff-1",staffCode:"hidden",
      staffName:"Staff member",month:"2026-11",institutionId:"inst-1",
    }]);
    renderPage();
    expect(await screen.findByRole("cell",{name:"Staff member"})).toBeInTheDocument();
    expect(screen.getByRole("button",{name:"Download PDF"})).toBeInTheDocument();
  });

  it("shows an empty state when no payslips have been issued",async()=>{
    vi.mocked(payrollService.myPayslips).mockResolvedValue([]);
    renderPage();
    expect(await screen.findByText("No payslips available")).toBeInTheDocument();
  });

  it("shows a readable error when the payslip service is unavailable",async()=>{
    vi.mocked(payrollService.myPayslips).mockRejectedValue(new Error("The payslip service is unavailable."));
    renderPage();
    expect(await screen.findByText("Payslip could not be opened")).toBeInTheDocument();
  });

  it("shows the staff member's own payout account and records the My bank account section",async()=>{
    vi.mocked(payrollService.myBankAccounts).mockResolvedValue([{
      institutionId:"inst-1",institutionName:"Example School",accountHolderName:"Staff member",
      bankName:"Example Bank",accountNumber:"123456789012",ifscCode:"ABCD0123456",
      effectiveFrom:"2026-01-01",status:"AVAILABLE",changePending:false,
    }]);
    renderPage();
    expect(await screen.findByText("My bank account")).toBeInTheDocument();
    expect(await screen.findByText("123456789012")).toBeInTheDocument();
    expect(screen.getByText("Example Bank")).toBeInTheDocument();
  });

  it("shows missing bank details and submits a change request for approval",async()=>{
    vi.mocked(payrollService.myBankAccounts).mockResolvedValue([{
      institutionId:"inst-1",institutionName:"Example School",accountHolderName:null,
      bankName:null,accountNumber:null,ifscCode:null,effectiveFrom:null,status:"MISSING",changePending:false,
    }]);
    vi.mocked(payrollService.requestBankAccountChange).mockResolvedValue({approvalStatus:"PENDING",message:"Sent"});
    renderPage();
    expect(await screen.findByText(/No approved payout account is on file/i)).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Account holder name/i),{target:{value:"Staff member"}});
    fireEvent.change(screen.getByLabelText(/Bank name/i),{target:{value:"Example Bank"}});
    fireEvent.change(screen.getByLabelText(/Account number/i),{target:{value:"123456789012"}});
    fireEvent.change(screen.getByLabelText(/Type the number again/i),{target:{value:"123456789012"}});
    fireEvent.change(screen.getByLabelText(/IFSC code/i),{target:{value:"ABCD0123456"}});
    fireEvent.click(screen.getByRole("button",{name:"Send for approval"}));
    expect(await screen.findByText(/sent for approval/i)).toBeInTheDocument();
    expect(payrollService.requestBankAccountChange).toHaveBeenCalledWith("tenant-1","inst-1",expect.objectContaining({
      accountNumber:"123456789012",ifscCode:"ABCD0123456",
    }));
  });

  it("denies a role without self-service permission",async()=>{
    renderPage([]);
    expect(await screen.findByText(/does not have self-service access/i)).toBeInTheDocument();
    expect(payrollService.myPayslips).not.toHaveBeenCalled();
  });

  it("BC-12: shows the staff member's own approved salary and its start date",async()=>{
    vi.mocked(payrollService.myPayslips).mockResolvedValue([]);
    vi.mocked(payrollService.mySalary).mockResolvedValue([{institutionId:"inst-1",institutionName:"Example School",
      effectiveFrom:"2026-12-01",basicAmount:80000,monthlyEarnings:90000}]);
    renderPage();
    expect(await screen.findByRole("cell",{name:/80,000/})).toBeInTheDocument();
    expect(screen.getByRole("cell",{name:/90,000/})).toBeInTheDocument();
    expect(screen.getByRole("cell",{name:/Dec 2026/})).toBeInTheDocument();
  });

  it("BC-12: keeps the payslips on screen when the salary cannot be loaded",async()=>{
    vi.mocked(payrollService.myPayslips).mockResolvedValue([]);
    vi.mocked(payrollService.mySalary).mockRejectedValue(new Error("down"));
    renderPage();
    expect(await screen.findByText("Your salary could not be loaded")).toBeInTheDocument();
    expect(await screen.findByText("No payslips available")).toBeInTheDocument();
  });
});
