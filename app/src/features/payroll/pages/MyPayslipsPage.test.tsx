import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer,{setUser} from "../../../store/slices/authSlice";
import tenantPermissionsReducer,{setTenantPermissions} from "../../../store/slices/tenantPermissionsSlice";
import { payrollService } from "../api/payrollService";
import MyPayslipsPage from "./MyPayslipsPage";

vi.mock("../api/payrollService",()=>({payrollService:{myPayslips:vi.fn(),downloadMyPayslip:vi.fn(),myBankAccounts:vi.fn(),requestBankAccountChange:vi.fn()}}));

function renderPage(actions:string[]=["SELF_SERVICE_VIEW"]){
  const store=configureStore({reducer:{auth:authReducer,tenantPermissions:tenantPermissionsReducer}});
  store.dispatch(setUser({id:"staff-user",displayName:"Staff",tenantId:"tenant-1",userType:"STAFF",
    platformRole:null,roleCode:"STAFF",roleName:"Staff",photoUrl:null,mustChangePassword:false}));
  store.dispatch(setTenantPermissions({tenantId:"tenant-1",userAccountId:"staff-user",
    activeRoleCode:"STAFF",activeRoleName:"Staff",allowedActions:actions}));
  return render(<MemoryRouter><Provider store={store}><MyPayslipsPage/></Provider></MemoryRouter>);
}

describe("MyPayslipsPage",()=>{
  beforeEach(()=>{vi.clearAllMocks();vi.mocked(payrollService.myBankAccounts).mockResolvedValue([]);});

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
    expect(await screen.findByText("Staff member")).toBeInTheDocument();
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

  it("denies a role without self-service permission",async()=>{
    renderPage([]);
    expect(await screen.findByText(/does not have self-service access/i)).toBeInTheDocument();
    expect(payrollService.myPayslips).not.toHaveBeenCalled();
  });
});
