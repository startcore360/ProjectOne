import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import api from "../../../services/axios";
import { StudentDashboard } from "./StudentDashboard";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn().mockResolvedValue({ data: [] }) } }));

function renderStudent(roleCode="STUDENT_SCHOOL", allowedActions:string[] = []) {
  const store=configureStore({ reducer:{ tenantPermissions:tenantPermissionsReducer } });
  store.dispatch(setTenantPermissions({
    tenantId:"tenant-1",userAccountId:"student-1",activeRoleCode:roleCode,activeRoleName:roleCode,
    scopeType:"INSTITUTION",institutionId:"institution-1",departmentId:null,allowedActions,
  }));
  return render(<Provider store={store}><MemoryRouter><StudentDashboard name="Asha" tenantId="tenant-1" roleCode={roleCode} /></MemoryRouter></Provider>);
}

describe("StudentDashboard", () => {
  beforeEach(() => vi.clearAllMocks());

  it("loads own timetable, homework, attendance and published results independently", async () => {
    renderStudent();
    expect(await screen.findByText("No published periods today")).toBeInTheDocument();
    expect(await screen.findByText("No homework due today")).toBeInTheDocument();
    expect(screen.getByText("Class notices are not available yet")).toBeInTheDocument();
    expect(await screen.findByText("Attendance not recorded yet")).toBeInTheDocument();
    expect(await screen.findByText("No published results yet")).toBeInTheDocument();
    expect(api.get).toHaveBeenCalledWith("/api/tenants/tenant-1/portal/student/timetable");
    expect(api.get).toHaveBeenCalledWith("/api/tenants/tenant-1/portal/student/homework");
    expect(api.get).toHaveBeenCalledWith("/api/tenants/tenant-1/portal/student/attendance");
    expect(api.get).toHaveBeenCalledWith("/api/tenants/tenant-1/portal/student/results");
  });

  it("hides own-fees tile when FEE_VIEW_OWN is absent", () => {
    renderStudent();
    expect(screen.queryByText("Fees due")).not.toBeInTheDocument();
    expect(screen.queryByText("My leave balance")).not.toBeInTheDocument();
  });

  it("shows fees only when FEE_VIEW_OWN is present", async () => {
    renderStudent("STUDENT_COLLEGE",["FEE_VIEW_OWN"]);
    expect(await screen.findByText("No fees due")).toBeInTheDocument();
    expect(api.get).toHaveBeenCalledWith("/api/tenants/tenant-1/portal/student/fees");
  });

  it("shows the C8 pay link only when FEE_PAY_ONLINE is also granted", async () => {
    vi.mocked(api.get).mockImplementation((url:string) => Promise.resolve({ data: url.endsWith("/fees") ? [{ item_key:"fee-1", installment_no:1, billed_amount:500, status:"UNPAID" }] : [] } as never));
    renderStudent("STUDENT_COLLEGE",["FEE_VIEW_OWN","FEE_PAY_ONLINE"]);
    expect(await screen.findByRole("link", { name: "Pay fees" })).toHaveAttribute("href", "/student/payments");
  });

  it("keeps the C19 engagement slot empty when engagement is disabled for the institution", async () => {
    renderStudent();
    expect(document.querySelector('[data-feature-slot="C19"]')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText(/streaks and badges/i)).not.toBeInTheDocument());
    expect(screen.queryByText(/streak/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/badge/i)).not.toBeInTheDocument();
  });

  it("uses Program and Semester wording for a college student", async () => {
    renderStudent("STUDENT_COLLEGE");
    expect(await screen.findByText(/PUBLISHED TO YOUR PROGRAM AND SEMESTER/i)).toBeInTheDocument();
    expect(screen.getAllByText(/your Program and Semester/i).length).toBeGreaterThan(0);
    expect(screen.queryByText(/Class and Section/i)).not.toBeInTheDocument();
  });
});
