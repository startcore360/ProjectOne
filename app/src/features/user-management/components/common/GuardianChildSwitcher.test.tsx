import { beforeEach, describe, expect, it, vi } from "vitest";
import type { ReactElement } from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../../store/slices/tenantPermissionsSlice";
import { GuardianChildSwitcher } from "./GuardianChildSwitcher";

const get = vi.hoisted(() => vi.fn());
vi.mock("../../../../services/axios", () => ({ default: { get } }));

function renderGuardian(element:ReactElement, allowedActions:string[] = ["ATTENDANCE_VIEW_OWN","RESULT_VIEW_OWN"], path = "/dashboard") {
  const store=configureStore({ reducer:{ tenantPermissions:tenantPermissionsReducer } });
  store.dispatch(setTenantPermissions({ tenantId:"tenant-1",userAccountId:"guardian-1",activeRoleCode:"PARENT",activeRoleName:"PARENT",scopeType:"INSTITUTION",institutionId:"i1",departmentId:null,allowedActions }));
  return render(<Provider store={store}><MemoryRouter initialEntries={[path]}>{element}</MemoryRouter></Provider>);
}

describe("GuardianChildSwitcher", () => {
  beforeEach(() => vi.clearAllMocks());

  it("displays active linked children and keeps the selected child read-only", async () => {
    get.mockResolvedValue({ data: [
      { studentProfileId: "active-child", institutionId: "i1", institutionType: "SCHOOL", studentCode: "STU-1", fullName: "Aarav Rao", status: "ACTIVE", primaryGuardian: true },
      { studentProfileId: "second-active-child", institutionId: "i2", institutionType: "COLLEGE", studentCode: "STU-2", fullName: "Mira Rao", status: "ACTIVE", primaryGuardian: true },
      { studentProfileId: "blocked-child", institutionId: "i3", institutionType: "SCHOOL", studentCode: "STU-3", fullName: "Blocked Child", status: "BLOCKED", primaryGuardian: false },
    ] });
    const onChange = vi.fn();
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="active-child" onChange={onChange} />);
    await waitFor(() => expect(screen.getByRole("option", { name: "Aarav Rao" })).toBeInTheDocument());
    expect(screen.getByRole("option", { name: "Mira Rao" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "Blocked Child" })).not.toBeInTheDocument();
    expect(screen.queryByText("active-child")).not.toBeInTheDocument();
    expect(screen.queryByText("STU-1")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Child"), { target: { value: "second-active-child" } });
    expect(onChange).toHaveBeenCalledWith("second-active-child");
    expect(screen.getByRole("heading", { name: "Aarav Rao" })).toBeInTheDocument();
    expect(screen.getByText("Attendance")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Published results" })).toBeInTheDocument();
    expect(screen.getByText("Class notices")).toBeInTheDocument();
    expect(screen.queryByText("Fees due")).not.toBeInTheDocument();
    expect(screen.queryByText(/leave for child/i)).not.toBeInTheDocument();
    expect(get).toHaveBeenCalledWith("/api/tenants/tenant-1/guardian/children");
  });

  it("offers retry when the guardian child request fails", async () => {
    get.mockRejectedValueOnce(new Error("network")).mockResolvedValueOnce({ data: [
      { studentProfileId: "active-child", institutionId: "i1", institutionType: "SCHOOL", studentCode: "STU-1", fullName: "Aarav Rao", status: "ACTIVE", primaryGuardian: true },
    ] }).mockResolvedValue({ data: [] });
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="active-child" onChange={vi.fn()} />);
    expect(await screen.findByRole("alert")).toHaveTextContent("Linked children could not be loaded");
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    await waitFor(() => expect(screen.getByRole("option", { name: "Aarav Rao" })).toBeInTheDocument());
    expect(get).toHaveBeenCalledWith("/api/tenants/tenant-1/guardian/children");
  });
  it("does not offer a retry when the server denies guardian access", async () => {
    get.mockRejectedValueOnce({ response: { status: 403 } });
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="" onChange={vi.fn()} />);
    expect(await screen.findByRole("alert")).toHaveTextContent(/not authorised to view linked children/i);
    expect(screen.queryByRole("button", { name: "Retry" })).not.toBeInTheDocument();
  });

  it("shows an explicit empty state when the guardian has no active linked children", async () => {
    get.mockResolvedValueOnce({ data: [] });
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="" onChange={vi.fn()} />);
    expect(await screen.findByText("No active linked children")).toBeInTheDocument();
    expect(document.querySelector('[data-feature-slot="C19"]')).toBeInTheDocument();
  });

  it("uses Program and Semester and Faculty wording for a college child", async () => {
    get.mockResolvedValue({ data: [
      { studentProfileId: "college-child", institutionId: "i2", institutionType: "COLLEGE", studentCode: "COL-1", fullName: "Mira Rao", status: "ACTIVE", primaryGuardian: true },
    ] });
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="college-child" onChange={vi.fn()} />);
    expect(await screen.findByRole("heading", { name: "Mira Rao" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Program notices" })).toBeInTheDocument();
    expect(screen.getByText(/FOR THIS CHILD'S PROGRAM AND SEMESTER/i)).toBeInTheDocument();
  });

  it("shows the parent's headline figures on the overview (retest 22 Dec)", async () => {
    get.mockImplementation((url:string) => {
      if (url.endsWith("/guardian/children")) return Promise.resolve({ data: [
        { studentProfileId:"linked",institutionId:"i1",institutionType:"SCHOOL",studentCode:"S1",fullName:"Aarav Rao",status:"ACTIVE",primaryGuardian:true },
      ] });
      if (url.endsWith("/attendance")) return Promise.resolve({ data: { marked_sessions: 4, present_sessions: 3, attendance_percentage: 75 } });
      if (url.endsWith("/fees")) return Promise.resolve({ data: [
        { item_key:"a",installment_no:1,billed_amount:12666.66,due_date:"2026-06-01",status:"UNPAID" },
        { item_key:"b",installment_no:2,billed_amount:12666.66,due_date:"2026-09-01",status:"UNPAID" },
      ] });
      return Promise.resolve({ data: [] });
    });
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />,
      ["ATTENDANCE_VIEW_OWN","RESULT_VIEW_OWN","FEE_VIEW_OWN"]);
    expect(await screen.findByText("75%")).toBeInTheDocument();
    expect(screen.getByText("3 of 4 days present")).toBeInTheDocument();
    expect(await screen.findByText("₹25,333")).toBeInTheDocument();
    expect(screen.getByText("Next due 1 Jun 2026")).toBeInTheDocument();
  });

  it("opens only the chosen menu section (?view=attendance)", async () => {
    get.mockImplementation((url:string) => url.endsWith("/guardian/children")
      ? Promise.resolve({ data: [{ studentProfileId:"linked",institutionId:"i1",institutionType:"SCHOOL",studentCode:"S1",fullName:"Aarav Rao",status:"ACTIVE",primaryGuardian:true }] })
      : Promise.resolve({ data: [] }));
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />,
      ["ATTENDANCE_VIEW_OWN","RESULT_VIEW_OWN","FEE_VIEW_OWN"], "/guardian/portal?view=attendance");
    expect(await screen.findByRole("heading", { name: "Attendance" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Published results" })).not.toBeInTheDocument();
    expect(screen.queryByText("Fees due")).not.toBeInTheDocument();
    expect(screen.queryByText("Class notices")).not.toBeInTheDocument();
  });

  it("links to C8 payment and receipt screens only when payment permission exists", async () => {
    get.mockImplementation((url:string) => {
      if (url.endsWith("/guardian/children")) return Promise.resolve({ data: [
        { studentProfileId:"linked",institutionId:"i1",institutionType:"SCHOOL",studentCode:"S1",fullName:"Aarav Rao",status:"ACTIVE",primaryGuardian:true },
      ] });
      if (url.endsWith("/fees")) return Promise.resolve({ data: [
        { item_key:"fee-key",installment_no:1,billed_amount:500,status:"UNPAID" },
      ] });
      if (url.endsWith("/receipts")) return Promise.resolve({ data: [
        { item_key:"receipt-key",payment_key:"payment-123",receipt_label:"RCPT-2026-1",amount:500,status:"ISSUED" },
      ] });
      return Promise.resolve({ data: [] });
    });
    renderGuardian(
      <GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />,
      ["ATTENDANCE_VIEW_OWN","RESULT_VIEW_OWN","FEE_VIEW_OWN","FEE_PAY_ONLINE"],
    );
    expect(await screen.findByRole("link", { name: "Pay fees" })).toHaveAttribute("href", "/guardian/payments");
    expect(await screen.findByRole("link", { name: "Open receipt" })).toHaveAttribute("href", "/guardian/payments?paymentId=payment-123");
  });

  it("hides fees and receipts for an active but non-primary guardian link", async () => {
    get.mockImplementation((url:string) => {
      if (url.endsWith("/guardian/children")) return Promise.resolve({ data: [
        { studentProfileId:"linked",institutionId:"i1",institutionType:"SCHOOL",studentCode:"S1",fullName:"Aarav Rao",status:"ACTIVE",primaryGuardian:false },
      ] });
      return Promise.resolve({ data: [] });
    });
    renderGuardian(
      <GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />,
      ["ATTENDANCE_VIEW_OWN","RESULT_VIEW_OWN","FEE_VIEW_OWN","FEE_PAY_ONLINE"],
    );
    expect(await screen.findByRole("heading", { name: "Aarav Rao" })).toBeInTheDocument();
    expect(screen.queryByText("Fees due")).not.toBeInTheDocument();
    expect(screen.queryByText("Receipts")).not.toBeInTheDocument();
  });

  it("hides fee and receipt tiles for a secondary guardian even when FEE_VIEW_OWN is granted", async () => {
    get.mockResolvedValue({ data: [
      { studentProfileId:"linked",institutionId:"i1",institutionType:"SCHOOL",studentCode:"S1",fullName:"Aarav Rao",status:"ACTIVE",primaryGuardian:false },
    ] });
    renderGuardian(
      <GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />,
      ["ATTENDANCE_VIEW_OWN","RESULT_VIEW_OWN","FEE_VIEW_OWN","FEE_PAY_ONLINE"],
    );
    expect(await screen.findByRole("heading", { name: "Aarav Rao" })).toBeInTheDocument();
    expect(screen.queryByText("Fees due")).not.toBeInTheDocument();
    expect(screen.queryByText("Receipts")).not.toBeInTheDocument();
  });

});
