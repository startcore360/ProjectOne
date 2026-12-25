import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import notificationsReducer from "../../../store/slices/notificationsSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { dashboardService } from "../api/dashboardService";
import { institutionService } from "../../institution-admin/api/institutionService";
import { clearInstitutionsCache } from "../../../hooks";
import { RoleWorkspace } from "./RoleWorkspace";

vi.mock("./EngagementPanels", () => ({
  EngagementFeatureSwitch: () => <div data-testid="engagement-feature-switch" />,
  EngagementLeadershipPanel: () => <div data-testid="engagement-leadership" />,
  EngagementTeacherPanel: () => <div data-testid="engagement-teacher" />,
}));

vi.mock("./RolePortalFeed", () => ({
  RolePortalFeed: ({ title, actionHref, actionLabel }: { title:string; actionHref?:string; actionLabel?:string }) => (
    <div><h3>{title}</h3>{actionHref && <a href={actionHref}>{actionLabel ?? "Open"}</a>}</div>
  ),
}));

vi.mock("./SchoolLeadershipPanel", () => ({
  SchoolLeadershipPanel: () => <div data-testid="school-leadership" />,
}));

vi.mock("./ClassParentContactsPanel", () => ({
  ClassParentContactsPanel: () => <div data-testid="class-parent-contacts" />,
}));

vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: { listInstitutions: vi.fn() },
}));

vi.mock("../../campus-operations/api/campusOperationsApi", () => ({
  campusOperationsApi: { notices: vi.fn().mockResolvedValue([]) },
}));

vi.mock("../api/dashboardService", () => ({
  dashboardService: {
    getSummary: vi.fn(),
    getMetric: vi.fn(),
  },
}));

// Every existing role here is the sole, tenant-scoped admin of their own tenant - "TENANT" is the
// default so those tests need not care about this. The scope-mismatch test below overrides it.
function renderWorkspace(roleCode: string, scopeType: "TENANT" | "INSTITUTION" | "DEPARTMENT" | null = "TENANT") {
  const store = configureStore({
    reducer: { auth: authReducer, notifications: notificationsReducer, tenantPermissions: tenantPermissionsReducer },
  });
  store.dispatch(
    setUser({
      id: "u1",
      displayName: "Dr. Erappa",
      tenantId: "tenant-1",
      userType: "STAFF",
      platformRole: null,
      roleCode,
      roleName: roleCode,
      photoUrl: null,
      mustChangePassword: false,
    })
  );
  store.dispatch(
    setTenantPermissions({
      tenantId: "tenant-1",
      userAccountId: "u1",
      activeRoleCode: roleCode,
      activeRoleName: roleCode,
      scopeType,
      institutionId: scopeType === "TENANT" ? null : "inst-1",
      departmentId: null,
      allowedActions: [],
    })
  );
  render(
    <Provider store={store}>
      <MemoryRouter>
        <RoleWorkspace name="Erappa" roleCode={roleCode} />
      </MemoryRouter>
    </Provider>
  );
}

describe("RoleWorkspace", () => {
  beforeEach(() => { vi.clearAllMocks(); clearInstitutionsCache(); });
  it("shows the School Admin cards, today, waiting items and their links", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({
      data: {
        institutionId: "institution-1",
        totalStudents: 80, totalStaff: 14,
        metrics: {
          pendingAdmissions: { status: "SUCCESS", value: 3 },
          documentsPending: { status: "SUCCESS", value: 5 },
          staffAttendanceToday: { status: "SUCCESS", value: { present: 10, late: 1, absent: 2, onLeave: 1, notYetIn: 3 } },
          studentAttendanceToday: { status: "SUCCESS", value: { present: 70, absent: 10, onLeave: 0, marked: 80 } },
          pendingApprovals: { status: "SUCCESS", value: 2 },
          feesCollectedThisMonth: { status: "SUCCESS", value: 50000 },
          feesDueToday: { status: "SUCCESS", value: { invoices: 5, amount: 2000 } },
          overdueFees: { status: "SUCCESS", value: { invoices: 2, amount: 1000 } },
          revenueTrend: { status: "SUCCESS", value: [{ month: "Jun 2026", amount: 50000 }] },
        },
      },
    } as never);

    renderWorkspace("SCHOOL_ADMIN");

    await waitFor(() => {
      expect(screen.getByRole("link", { name: /Staff: 14/ })).toBeInTheDocument();
      expect(screen.getByRole("link", { name: /Staff in today: 10 of 14/ })).toBeInTheDocument();
    });
    expect(screen.getByRole("link", { name: /Pending admissions: 3/ })).toHaveAttribute("href", "/admissions/scrutiny");
    expect(screen.getByRole("link", { name: /Documents pending: 5/ })).toHaveAttribute("href", "/admissions/scrutiny");
    expect(screen.getByRole("link", { name: /Staff in today/ })).toHaveAttribute("href", "/admin/institutions/institution-1/staff-attendance/register");
    expect(screen.getByRole("link", { name: /Staff: 14/ })).toHaveAttribute("href", "/admin/staff");
    expect(screen.queryByText("institution-1")).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Overdue fees/ })).toHaveAttribute("href", "/finance/invoices");
    expect(screen.getByRole("link", { name: /Pending approvals: 2/ })).toHaveAttribute("href", "/approvals");
    expect(screen.getByText("To do today")).toBeInTheDocument();
  });



  it("keeps other metrics available when one metric fails and retries only that metric", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      totalStudents: 20, totalStaff: 5,
      metrics: {
        pendingAdmissions: { status: "ERROR", message: "Could not load this. Try again, or contact your Admin." },
        documentsPending: { status: "SUCCESS", value: 4 },
        staffAttendanceToday: { status: "SUCCESS", value: { present: 4, late: 1, absent: 0, onLeave: 0, notYetIn: 0 } },
        studentAttendanceToday: { status: "SUCCESS", value: { present: 18, absent: 2, onLeave: 0, marked: 20 } },
        pendingApprovals: { status: "SUCCESS", value: 1 },
      },
    } } as never);
    vi.mocked(dashboardService.getMetric).mockResolvedValueOnce({ data: { status: "SUCCESS", value: 2 } } as never);
    renderWorkspace("SCHOOL_ADMIN");
    expect(await screen.findByRole("link", { name: /Documents pending: 4/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Pending admissions: —/ })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    await waitFor(() => expect(screen.getByRole("link", { name: /Pending admissions: 2/ })).toBeInTheDocument());
    expect(dashboardService.getMetric).toHaveBeenCalledWith("tenant-1", "pendingAdmissions");
  });

  it("does not render money tiles when the fee view action is absent", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      totalStudents: 2, totalStaff: 1,
      metrics: {
        pendingAdmissions: { status: "SUCCESS", value: 0 },
        documentsPending: { status: "SUCCESS", value: 0 },
        staffAttendanceToday: { status: "SUCCESS", value: { present: 1, late: 0, absent: 0, onLeave: 0, notYetIn: 0 } },
        studentAttendanceToday: { status: "SUCCESS", value: { present: 2, absent: 0, onLeave: 0, marked: 2 } },
        pendingApprovals: { status: "SUCCESS", value: 0 },
      },
    } } as never);
    renderWorkspace("SCHOOL_ADMIN");
    await screen.findByRole("link", { name: /Staff: 1/ });
    expect(screen.queryByText("Fees collected this month")).not.toBeInTheDocument();
    expect(screen.queryByText("Fees due today")).not.toBeInTheDocument();
    expect(screen.queryByText("Overdue fees")).not.toBeInTheDocument();
    expect(screen.queryByText("Six-month revenue")).not.toBeInTheDocument();
  });

  it("shows a loading skeleton while the dashboard request is pending", () => {
    vi.mocked(dashboardService.getSummary).mockReturnValueOnce(new Promise(() => {}) as never);
    renderWorkspace("SCHOOL_ADMIN");
    expect(screen.getByLabelText("Loading dashboard metrics")).toBeInTheDocument();
  });

  it("hides a card the role may not read", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      totalStudents: 2, totalStaff: 1,
      metrics: {
        pendingAdmissions: { status: "DENIED", message: "You don't have access to this information. Contact your Admin if you need access." },
        documentsPending: { status: "SUCCESS", value: 0 },
        staffAttendanceToday: { status: "SUCCESS", value: { present: 1, late: 0, absent: 0, onLeave: 0, notYetIn: 0 } },
        studentAttendanceToday: { status: "SUCCESS", value: { present: 2, absent: 0, onLeave: 0, marked: 2 } },
        pendingApprovals: { status: "SUCCESS", value: 0 },
      },
    } } as never);
    renderWorkspace("SCHOOL_ADMIN");
    expect(await screen.findByRole("link", { name: /Staff: 1/ })).toBeInTheDocument();
    expect(screen.queryByText(/You don.t have access to this information/)).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Try again/ })).not.toBeInTheDocument();
  });

  it("puts the setup guide first for a new institution with no students or staff", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      totalStudents: 0, totalStaff: 0,
      setup: [{ key: "year", label: "Academic year", done: false, path: "/admin/setup/structure", hint: "Create the current academic year." }],
      metrics: {
        pendingAdmissions: { status: "SUCCESS", value: 0 },
        documentsPending: { status: "SUCCESS", value: 0 },
        staffAttendanceToday: { status: "SUCCESS", value: { present: 0, late: 0, absent: 0, onLeave: 0, notYetIn: 0 } },
        studentAttendanceToday: { status: "SUCCESS", value: { present: 0, absent: 0, onLeave: 0, marked: 0 } },
        pendingApprovals: { status: "SUCCESS", value: 0 },
      },
    } } as never);
    renderWorkspace("SCHOOL_ADMIN");
    expect(await screen.findByText("Get your school ready")).toBeInTheDocument();
    expect(screen.getByText("Create the current academic year.")).toBeInTheDocument();
    // The empty metrics are hidden on day one so the guide is the only thing to do.
    expect(screen.queryByText("No institution activity yet")).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /Students:/ })).not.toBeInTheDocument();
  });

  it("hides money cards until fees are set up and lists open items under 'To do today'", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      totalStudents: 25, totalStaff: 8,
      setup: [{ key: "fees", label: "Fees", done: false, path: "/finance/structures", hint: "Create the first fee structure." }],
      metrics: {
        pendingAdmissions: { status: "SUCCESS", value: 3 },
        documentsPending: { status: "SUCCESS", value: 0 },
        feesCollectedThisMonth: { status: "SUCCESS", value: 0 },
        overdueFees: { status: "SUCCESS", value: { amount: 0, invoices: 0 } },
        pendingApprovals: { status: "SUCCESS", value: 0 },
      },
    } } as never);
    renderWorkspace("SCHOOL_ADMIN");
    expect(await screen.findByText("To do today")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Pending admissions: 3/ })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /Fees collected this month/ })).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Do this now" })).toHaveAttribute("href", "/finance/structures");
  });

  it("shows one setup line, not the full guide, for an established institution", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      totalStudents: 25, totalStaff: 8,
      setup: [{ key: "year", label: "Academic year", done: false, path: "/admin/setup/structure", hint: "Create the current academic year." }],
      metrics: {
        pendingAdmissions: { status: "SUCCESS", value: 2 },
        documentsPending: { status: "SUCCESS", value: 1 },
        staffAttendanceToday: { status: "SUCCESS", value: { present: 7, late: 1, absent: 0, onLeave: 0, notYetIn: 0 } },
        studentAttendanceToday: { status: "SUCCESS", value: { present: 20, absent: 2, onLeave: 1, marked: 23 } },
        pendingApprovals: { status: "SUCCESS", value: 0 },
      },
    } } as never);
    renderWorkspace("SCHOOL_ADMIN");
    expect(await screen.findByRole("link", { name: /Staff: 8/ })).toBeInTheDocument();
    expect(await screen.findByText("Get your school ready")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Do this now" })).toHaveAttribute("href", "/admin/setup/structure");
  });

  it("shows a plain page error and retries the dashboard request", async () => {
    vi.mocked(dashboardService.getSummary)
      .mockRejectedValueOnce({ response: { status: 503 } })
      .mockResolvedValueOnce({ data: { totalStudents: 4, totalStaff: 2, metrics: {} } } as never);
    renderWorkspace("SCHOOL_ADMIN");
    expect(await screen.findByText("Could not load this. Try again, or contact your Admin.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Try again/i }));
    await waitFor(() => expect(screen.getByRole("link", { name: /Students: 4/ })).toBeInTheDocument());
  });

  it("shows a denied page state without offering a futile retry", async () => {
    vi.mocked(dashboardService.getSummary).mockRejectedValueOnce({ response: { status: 403 } });
    renderWorkspace("SCHOOL_ADMIN");
    expect(await screen.findByText("You don't have access to these dashboard figures. Contact your Admin if you need access.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Try again/ })).not.toBeInTheDocument();
  });

  it("loads institution-scoped metrics for College Admin", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      totalStudents: 27, totalStaff: 9,
      metrics: { pendingAdmissions: { status: "SUCCESS", value: 4 }, documentsPending: { status: "SUCCESS", value: 2 } },
    } } as never);
    renderWorkspace("COLLEGE_ADMIN");
    await waitFor(() => { expect(screen.getByRole("link", { name: /Students: 27/ })).toBeInTheDocument(); expect(screen.getByRole("link", { name: /Faculty and staff: 9/ })).toBeInTheDocument(); });
    expect(screen.getByRole("link", { name: /Academic setup/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Users & roles/ })).toBeInTheDocument();
  });

  it("loads principal oversight metrics and role panels", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: { institutionId: "institution-1", metrics: {
      studentAttendanceToday: { status: "SUCCESS", value: { present: 48, absent: 4, onLeave: 1, marked: 53 } },
      marksAwaitingApproval: { status: "SUCCESS", value: 3 },
      resultsAwaitingApproval: { status: "SUCCESS", value: 6 },
      staffOnLeave: { status: "SUCCESS", value: 2 },
      pendingApprovals: { status: "SUCCESS", value: 3 },
      substitutesNeededToday: { status: "SUCCESS", value: 1 },
    } } } as never);
    renderWorkspace("PRINCIPAL_COLLEGE");
    await waitFor(() => { expect(screen.getByRole("link", { name: /Attendance today: 48 present/ })).toBeInTheDocument(); expect(screen.getByRole("link", { name: /Results ready to publish: 6/ })).toHaveAttribute("href", "/academic/results"); });
    // BLK-06 (retest 22 Dec): marks waiting for the Principal are counted on their own tile and open the Marks page.
    expect(screen.getByRole("link", { name: /Marks papers awaiting approval: 3/ })).toHaveAttribute("href", "/approvals");
    expect(screen.getByText("Approval desk")).toBeInTheDocument();
    // TC-19: the approval card opens Approvals; description-only cards are not links.
    expect(screen.getByRole("link", { name: /Approval desk/ })).toHaveAttribute("href", "/approvals");
    expect(screen.queryByRole("link", { name: /Academic pulse/ })).not.toBeInTheDocument();
    expect(screen.getByText("Academic pulse")).toBeInTheDocument();
    expect(screen.getByText("College oversight")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Pending approvals: 3/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Staff on leave: 2/ })).toHaveAttribute("href", "/admin/institutions/institution-1/leave-calendar");
    expect(screen.getByRole("link", { name: /Staff absent or on leave today: 1/ })).toHaveAttribute("href", "/admin/institutions/institution-1/staff-attendance/register");
  });

  it("uses Principal and Management oversight metrics for Management", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      institutionScope: "ALL",
      metrics: {
        studentAttendanceToday: { status: "SUCCESS", value: { present: 120, absent: 8, onLeave: 2, marked: 130 } },
        resultsAwaitingApproval: { status: "SUCCESS", value: 4 },
        staffOnLeave: { status: "SUCCESS", value: 3 },
        pendingApprovals: { status: "SUCCESS", value: 5 },
        substitutesNeededToday: { status: "SUCCESS", value: 2 },
      },
    } } as never);
    renderWorkspace("MANAGEMENT");
    expect(await screen.findByRole("link", { name: /Attendance today: 120 present/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Results ready to publish: 4/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Staff on leave: 3/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Pending approvals: 5/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Staff absent or on leave today: 2/ })).toBeInTheDocument();
    expect(screen.queryByText("Overdue fees")).not.toBeInTheDocument();
  });

  it("loads the active institution's figures for a College Admin in a university group", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      totalStudents: 12, totalStaff: 3,
      metrics: { pendingAdmissions: { status: "SUCCESS", value: 1 } },
    } } as never);
    renderWorkspace("COLLEGE_ADMIN", "INSTITUTION");
    await waitFor(() => expect(screen.getByRole("link", { name: /Students: 12/ })).toBeInTheDocument());
    expect(dashboardService.getSummary).toHaveBeenCalledWith("tenant-1");
  });

  it("loads the institution portfolio for University Admin", async () => {
    vi.mocked(institutionService.listInstitutions).mockResolvedValueOnce({ total: 3, items: [ { institutionId: "i1", name: "College North", status: "ACTIVE" }, { institutionId: "i2", name: "College South", status: "ACTIVE" }, { institutionId: "i3", name: "College West", status: "DRAFT" } ] } as never);
    renderWorkspace("UNIVERSITY_ADMIN");
    await waitFor(() => { expect(screen.getByText("3")).toBeInTheDocument(); expect(screen.getByText("2")).toBeInTheDocument(); });
    expect(screen.getByText("Institution setup")).toBeInTheDocument();
    expect(screen.getByText("Users and roles")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /All colleges: 3/ })).toHaveAttribute("href", "/admin/institutions");
    expect(screen.getByText(/These are tenant-wide totals for all colleges, not per-college figures/)).toBeInTheDocument();
    expect(screen.queryByText("College North")).not.toBeInTheDocument();
    expect(screen.queryByText("College South")).not.toBeInTheDocument();
  });

  it("places leadership engagement in the shared C19 extension slot", () => {
    renderWorkspace("SCHOOL_PRINCIPAL", "INSTITUTION");
    const slot=document.querySelector('[data-feature-slot="C19"]');
    expect(slot).toBeInTheDocument();
    expect(slot).toContainElement(screen.getByTestId("engagement-leadership"));
  });

  it("shows Professor Today personal feeds without generic tenant metrics", () => {
    renderWorkspace("PROFESSOR");

    expect(screen.getByRole("heading", { name: "My leave balance" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Today’s timetable" })).toBeInTheDocument();
    expect(screen.queryByText("Live data not connected for this metric")).not.toBeInTheDocument();
    expect(screen.queryByText("Leave balance")).not.toBeInTheDocument();
    expect(document.querySelector('[data-feature-slot="C19"]')).not.toBeInTheDocument();
    expect(dashboardService.getSummary).not.toHaveBeenCalled();
  });
  it("shows only the teacher's personal leave and C13 check-in destinations", async () => {
    renderWorkspace("CLASS_TEACHER", "INSTITUTION");
    expect(screen.getByRole("link", { name: /Leave and requests/i })).toHaveAttribute("href", "/self-service");
    expect(screen.getByRole("link", { name: /My check-in/i })).toHaveAttribute(
      "href", "/admin/institutions/inst-1/staff-attendance/check-in"
    );
    expect(screen.queryByRole("link", { name: /^student attendance/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /homework to check/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /marks due/i })).not.toBeInTheDocument();
    expect(document.querySelector('[data-feature-slot="C19"]')).not.toBeInTheDocument();
  });

  it("hides the Principal overdue-fees tile when the fee view action is denied", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      institutionId: "institution-1",
      metrics: {
        studentAttendanceToday: { status: "SUCCESS", value: { present: 48, absent: 4, onLeave: 1, marked: 53 } },
        resultsAwaitingApproval: { status: "SUCCESS", value: 6 },
        overdueFees: { status: "DENIED", message: "You don't have access to fee information." },
        pendingApprovals: { status: "SUCCESS", value: 3 },
        substitutesNeededToday: { status: "SUCCESS", value: 1 },
      },
    } } as never);
    renderWorkspace("SCHOOL_PRINCIPAL", "INSTITUTION");
    expect(await screen.findByRole("link", { name: /Attendance today: 48 present/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Results ready to publish: 6/ })).toBeInTheDocument();
    expect(screen.queryByText("Overdue fees")).not.toBeInTheDocument();
    expect(screen.getByText(/4 absent/)).toBeInTheDocument();
  });

  it("renders the five independently-fed Teacher Today work areas and direct marking link", () => {
    renderWorkspace("CLASS_TEACHER", "INSTITUTION");
    expect(screen.getByRole("heading", { name: "Today’s timetable" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "My leave balance" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Classes needing attendance" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Homework to check" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Marks due" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open marking screen" })).toHaveAttribute("href", "/academic/attendance");
    expect(screen.getByRole("link", { name: "Open submissions to check" })).toHaveAttribute("href", "/academic/assignments/review");
    expect(screen.getByRole("link", { name: "Open marks entry" })).toHaveAttribute("href", "/academic/marks");
  });

  it("CI-018: gives the Accountant working finance tasks, not dead placeholder tiles", () => {
    renderWorkspace("SCHOOL_ACCOUNTANT", "INSTITUTION");
    // The dead placeholder metric cards that only linked back to /dashboard are gone.
    expect(screen.queryByText("Live data not connected for this metric")).not.toBeInTheDocument();
    // The accountant leads with real, clickable finance actions instead.
    expect(screen.getByRole("link", { name: /Collect fees/i })).toHaveAttribute("href", "/finance/collect");
    expect(screen.getByRole("link", { name: /Fee invoices/i })).toHaveAttribute("href", "/finance/invoices");
    expect(screen.getByRole("link", { name: /Fee structures/i })).toHaveAttribute("href", "/finance/structures");
    expect(dashboardService.getSummary).not.toHaveBeenCalled();
  });

});

describe("RoleWorkspace refresh behaviour", () => {
  it("keeps showing the figures while refreshing and ignores quick tab switches", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValue({ data: {
      institutionId: "institution-1",
      metrics: { pendingApprovals: { status: "SUCCESS", value: 3 }, studentAttendanceToday: { status: "SUCCESS", value: { present: 1, absent: 0, onLeave: 0, marked: 1 } } },
    } } as never);
    renderWorkspace("SCHOOL_PRINCIPAL", "INSTITUTION");
    expect(await screen.findByRole("link", { name: /Pending approvals: 3/ })).toBeInTheDocument();
    expect(dashboardService.getSummary).toHaveBeenCalledTimes(1);
    // Returning to the tab straight away must not fetch again.
    document.dispatchEvent(new Event("visibilitychange"));
    expect(dashboardService.getSummary).toHaveBeenCalledTimes(1);
    // A manual refresh keeps the cards on screen (no skeleton) while it loads.
    vi.mocked(dashboardService.getSummary).mockReturnValueOnce(new Promise(() => {}) as never);
    fireEvent.click(screen.getByRole("button", { name: /Refresh all|Refreshing/ }));
    expect(screen.getByRole("link", { name: /Pending approvals: 3/ })).toBeInTheDocument();
    expect(screen.queryByLabelText("Loading dashboard metrics")).not.toBeInTheDocument();
  });
});
