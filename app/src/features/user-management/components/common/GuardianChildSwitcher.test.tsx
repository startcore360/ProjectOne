import { beforeEach, describe, expect, it, vi } from "vitest";
import type { ReactElement } from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../../store/slices/tenantPermissionsSlice";
import { GuardianChildSwitcher } from "./GuardianChildSwitcher";
import { clearSharedGet } from "../../../dashboard/api/sharedGet";

const get = vi.hoisted(() => vi.fn());
vi.mock("../../../../services/axios", () => ({ default: { get } }));

function renderGuardian(element:ReactElement, allowedActions:string[] = ["ATTENDANCE_VIEW_OWN","RESULT_VIEW_OWN"], path = "/dashboard") {
  const store=configureStore({ reducer:{ tenantPermissions:tenantPermissionsReducer } });
  store.dispatch(setTenantPermissions({ tenantId:"tenant-1",userAccountId:"guardian-1",activeRoleCode:"PARENT",activeRoleName:"PARENT",scopeType:"INSTITUTION",institutionId:"i1",departmentId:null,allowedActions }));
  return render(<Provider store={store}><MemoryRouter initialEntries={[path]}>{element}</MemoryRouter></Provider>);
}

describe("GuardianChildSwitcher", () => {
  beforeEach(() => { vi.clearAllMocks(); clearSharedGet(); });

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
    expect(screen.getByRole("region", { name: "Aarav Rao" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Attendance" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Published results" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Latest notices" })).toBeInTheDocument();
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
    expect(await screen.findByRole("region", { name: "Aarav Rao" })).toBeInTheDocument();
    expect(screen.queryByLabelText("Child")).not.toBeInTheDocument();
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
    expect(document.querySelectorAll(".kpi")).toHaveLength(4);
    expect(document.querySelector('[data-feature-slot="C19"]')).toBeInTheDocument();
  });

  it("uses Faculty wording for a college child", async () => {
    get.mockImplementation((url:string) => Promise.resolve({ data: url.endsWith("/guardian/children") ? [
      { studentProfileId: "college-child", institutionId: "i2", institutionType: "COLLEGE", studentCode: "COL-1", fullName: "Mira Rao", status: "ACTIVE", primaryGuardian: true },
    ] : [] }));
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="college-child" onChange={vi.fn()} />);
    expect(await screen.findByRole("region", { name: "Mira Rao" })).toBeInTheDocument();
    expect(await screen.findByText(/Contact the Faculty for an update/)).toBeInTheDocument();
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
    expect(screen.getByText("Overdue since 1 Jun 2026")).toBeInTheDocument();
  });

  it("TPA-25: a parent can download the PDF of the chosen child's published result", async () => {
    get.mockImplementation((url:string) => url.endsWith("/guardian/children")
      ? Promise.resolve({ data: [{ studentProfileId:"linked",institutionId:"i1",institutionType:"SCHOOL",studentCode:"S1",fullName:"Aarav Rao",status:"ACTIVE",primaryGuardian:false }] })
      : Promise.resolve({ data: url.endsWith("/linked/results") ? [{ item_key:"r-1",exam_name:"Mid-term",kind:"EXAM",published_at:"2026-12-20T09:00:00Z",lines:[] }] : [] }));
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />,
      ["RESULT_VIEW_OWN"], "/guardian/portal?view=results");
    fireEvent.click(await screen.findByRole("button", { name: "Download PDF of Mid-term" }));
    await waitFor(() => expect(get).toHaveBeenCalledWith(
      "/api/tenants/tenant-1/portal/guardian/children/linked/results/r-1/pdf", { responseType: "blob" }));
  });

  it("shows progress and shared notes of the chosen child (?view=support), and points to it from the overview", async () => {
    get.mockImplementation((url:string) => url.endsWith("/guardian/children")
      ? Promise.resolve({ data: [{ studentProfileId:"linked",institutionId:"i1",institutionType:"SCHOOL",studentCode:"S1",fullName:"Aarav Rao",status:"ACTIVE",primaryGuardian:true }] })
      : url.endsWith("/risk") ? Promise.resolve({ data: { attendance_level: "NORMAL", academic_risk: true } })
      : url.endsWith("/risk/children/linked") ? Promise.resolve({ data: { ready:true,attendancePercent:92,level:"NORMAL",reasons:["LOW_MARKS"],lowMarkSubjects:"Maths",remarks:[] } })
      : Promise.resolve({ data: [] }));
    const { unmount } = renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />,
      ["RISK_VIEW_OWN"], "/guardian/portal?view=support");
    expect(await screen.findByText("Marks were below the pass mark in Maths.")).toBeInTheDocument();
    unmount();
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />, ["RISK_VIEW_OWN"]);
    expect(await screen.findByText("A little support could help")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "View progress" })).toHaveAttribute("href", "/guardian/portal?view=support");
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
    expect(screen.queryByText("Latest notices")).not.toBeInTheDocument();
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
    expect(await screen.findByRole("link", { name: "Pay fees" })).toHaveAttribute("href", "/guardian/payments?student=linked&instalment=fee-key");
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
    expect(await screen.findByRole("region", { name: "Aarav Rao" })).toBeInTheDocument();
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
    expect(await screen.findByRole("region", { name: "Aarav Rao" })).toBeInTheDocument();
    expect(screen.queryByText("Fees due")).not.toBeInTheDocument();
    expect(screen.queryByText("Receipts")).not.toBeInTheDocument();
  });

  const child = (studentProfileId: string, fullName: string, primaryGuardian = true) =>
    ({ studentProfileId, institutionId: "i1", institutionType: "SCHOOL", studentCode: studentProfileId, fullName, status: "ACTIVE", primaryGuardian });

  it("never shows the previous child's figures after the child changes", async () => {
    get.mockImplementation((url:string) => {
      if (url.endsWith("/guardian/children")) return Promise.resolve({ data: [child("one", "Aarav Rao"), child("two", "Mira Rao")] });
      if (url.includes("/children/two/")) return new Promise(() => {});
      if (url.endsWith("/attendance")) return Promise.resolve({ data: { marked_sessions: 4, present_sessions: 3, attendance_percentage: 75 } });
      if (url.endsWith("/risk")) return Promise.resolve({ data: { attendance_level: "WARNING" } });
      if (url.endsWith("/leave")) return Promise.resolve({ data: { pending: 2 } });
      return Promise.resolve({ data: [] });
    });
    const store = configureStore({ reducer: { tenantPermissions: tenantPermissionsReducer } });
    store.dispatch(setTenantPermissions({ tenantId:"tenant-1",userAccountId:"guardian-1",activeRoleCode:"PARENT",activeRoleName:"PARENT",scopeType:"INSTITUTION",institutionId:"i1",departmentId:null,allowedActions:[] }));
    const view = (id: string) => <Provider store={store}><MemoryRouter><GuardianChildSwitcher tenantId="tenant-1" value={id} onChange={vi.fn()} /></MemoryRouter></Provider>;
    const { rerender } = render(view("one"));
    expect(await screen.findByText("75%")).toBeInTheDocument();
    expect(await screen.findByText("Attendance could use a little support")).toBeInTheDocument();
    expect(screen.getByText("3 of 4 days present · Needs attention")).toBeInTheDocument();
    rerender(view("two"));
    expect(screen.getByRole("region", { name: "Mira Rao" })).toBeInTheDocument();
    expect(screen.queryByText("75%")).not.toBeInTheDocument();
    expect(screen.queryByText("Attendance could use a little support")).not.toBeInTheDocument();
    expect(screen.queryByText(/days present/)).not.toBeInTheDocument();
  });

  it("asks for no fee figures and shows none to a non-primary guardian", async () => {
    get.mockImplementation((url:string) => Promise.resolve({ data: url.endsWith("/guardian/children") ? [child("linked", "Aarav Rao", false)] : [] }));
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />, ["FEE_VIEW_OWN"]);
    expect(await screen.findByText("All looks well")).toBeInTheDocument();
    expect(screen.queryByText("Fees due")).not.toBeInTheDocument();
    expect(get.mock.calls.some(([url]) => String(url).endsWith("/fees"))).toBe(false);
  });

  it("hides what a 404 or 403 endpoint would have shown and keeps the rest", async () => {
    get.mockImplementation((url:string) => {
      if (url.endsWith("/guardian/children")) return Promise.resolve({ data: [child("linked", "Aarav Rao")] });
      if (url.endsWith("/risk") || url.endsWith("/exams")) return Promise.reject({ response: { status: 404 } });
      if (url.endsWith("/leave")) return Promise.reject({ response: { status: 403 } });
      if (url.endsWith("/attendance")) return Promise.resolve({ data: { marked_sessions: 4, present_sessions: 4, attendance_percentage: 100 } });
      return Promise.resolve({ data: [] });
    });
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />);
    expect(await screen.findByText("All looks well")).toBeInTheDocument();
    expect(screen.getByText("100%")).toBeInTheDocument();
    expect(screen.queryByText("Pending leave")).not.toBeInTheDocument();
    expect(screen.queryByText(/Next exam/)).not.toBeInTheDocument();
    expect(cardLabels()).toEqual(["Attendance this term", "Latest result", "Homework due", "Unread notifications"]);
  });

  const cardLabels = () => screen.getAllByRole("article").map((item) => item.querySelector(".kpi__label")?.textContent);
  const denied = () => Promise.reject({ response: { status: 403 } });

  it("shows exactly four cards to a non-primary guardian", async () => {
    get.mockImplementation((url:string) => Promise.resolve({ data: url.endsWith("/guardian/children") ? [child("linked", "Aarav Rao", false)] : url.endsWith("/leave") ? { pending: 0 } : [] }));
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />, ["FEE_VIEW_OWN"]);
    await screen.findByText("Pending leave");
    expect(cardLabels()).toEqual(["Attendance this term", "Latest result", "Pending leave", "Homework due"]);
  });

  it("shows exactly four cards to a college parent who is denied exams, risk and leave", async () => {
    get.mockImplementation((url:string) => {
      if (url.endsWith("/guardian/children")) return Promise.resolve({ data: [{ ...child("linked", "Mira Rao"), institutionType: "COLLEGE" }] });
      if (url.endsWith("/risk") || url.endsWith("/exams") || url.endsWith("/leave")) return denied();
      return Promise.resolve({ data: [] });
    });
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />, ["FEE_VIEW_OWN"]);
    await screen.findByText("Homework due");
    expect(cardLabels()).toEqual(["Attendance this term", "Fees due", "Latest result", "Homework due"]);
  });

  it("still shows four cards when every child figure is denied", async () => {
    get.mockImplementation((url:string) => url.endsWith("/guardian/children") ? Promise.resolve({ data: [child("linked", "Aarav Rao", false)] }) : denied());
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />);
    await screen.findByText("Unread notifications");
    expect(cardLabels()).toEqual(["Unread notifications", "My children", "Approvals waiting", "Student record"]);
  });

  it("offers a retry on a figure that failed to load", async () => {
    get.mockImplementation((url:string) => {
      if (url.endsWith("/guardian/children")) return Promise.resolve({ data: [child("linked", "Aarav Rao")] });
      if (url.endsWith("/leave")) return Promise.reject(new Error("down"));
      return Promise.resolve({ data: [] });
    });
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="linked" onChange={vi.fn()} />);
    expect(await screen.findByRole("button", { name: "Try again: Pending leave" })).toBeInTheDocument();
  });

  it.each([
    ["materials", "STUDY_MATERIAL_VIEW", "Study material", "study-materials"],
    ["syllabus", "SYLLABUS_VIEW", "Syllabus", "syllabus"],
  ])("shows the child's %s only when allowed", async (view, action, heading, path) => {
    const child = { studentProfileId: "c1", institutionId: "i1", institutionType: "SCHOOL", studentCode: "S", fullName: "Aarav Rao", status: "ACTIVE", primaryGuardian: true };
    get.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith("/guardian/children") ? [child] : [] }));
    const { unmount } = renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="c1" onChange={vi.fn()} />, [action], `/guardian/portal?view=${view}`);
    expect(await screen.findByRole("heading", { name: heading })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith(`/api/tenants/tenant-1/portal/guardian/children/c1/${path}`);
    unmount();
    get.mockClear();
    renderGuardian(<GuardianChildSwitcher tenantId="tenant-1" value="c1" onChange={vi.fn()} />, [], `/guardian/portal?view=${view}`);
    expect(await screen.findByText(/not available for your account/)).toBeInTheDocument();
    expect(get).toHaveBeenCalledTimes(1);
  });
});
