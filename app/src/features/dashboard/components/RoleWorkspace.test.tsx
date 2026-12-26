import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import notificationsReducer, { setPendingApprovalCount, setUnreadCount } from "../../../store/slices/notificationsSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { dashboardService } from "../api/dashboardService";
import { sharedGet } from "../api/sharedGet";
import { institutionService } from "../../institution-admin/api/institutionService";
import { clearInstitutionsCache } from "../../../hooks";
import { RoleWorkspace } from "./RoleWorkspace";

vi.mock("./EngagementPanels", () => ({
  EngagementFeatureSwitch: () => <div data-testid="engagement-feature-switch" />,
  EngagementLeadershipPanel: () => <div data-testid="engagement-leadership" />,
  EngagementTeacherPanel: () => <div data-testid="engagement-teacher" />,
}));

vi.mock("../api/sharedGet", () => ({ sharedGet: vi.fn() }));
vi.mock("../../notifications/api/notificationsApi", () => ({
  notificationsApi: { list: vi.fn().mockResolvedValue([]), summary: vi.fn().mockResolvedValue({ unreadCount: 0 }), pendingApprovalCount: vi.fn().mockResolvedValue(0) },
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
function renderWorkspace(roleCode: string, scopeType: "TENANT" | "INSTITUTION" | "DEPARTMENT" | null = "TENANT", { actions = [] as string[], approvals = 0 } = {}) {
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
      allowedActions: actions,
    })
  );
  store.dispatch(setPendingApprovalCount(approvals));
  store.dispatch(setUnreadCount(0));
  render(
    <Provider store={store}>
      <MemoryRouter>
        <RoleWorkspace name="Erappa" roleCode={roleCode} />
      </MemoryRouter>
    </Provider>
  );
}

const TEACHER_ACTIONS = ["ATTENDANCE_MARK", "ASSIGNMENT_EVALUATE", "MARKS_ENTER", "TIMETABLE_VIEW", "SELF_SERVICE_VIEW", "STAFF_ATTENDANCE_CHECKIN_SUBMIT"];
/** Card labels in the order they are shown. */
const cardLabels = () => [...document.querySelectorAll(".kpi-grid .kpi__label")].map((node) => node.textContent);
/** Answers each personal list by the end of its address. */
const answerLists = (lists: Record<string, unknown>) => vi.mocked(sharedGet).mockImplementation((endpoint) => {
  const key = Object.keys(lists).find((end) => endpoint.endsWith(end));
  return Promise.resolve({ status: 200, data: (key ? lists[key] : []) as never });
});

describe("RoleWorkspace", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearInstitutionsCache();
    vi.mocked(sharedGet).mockResolvedValue({ status: 200, data: [] });
    vi.mocked(dashboardService.getSummary).mockResolvedValue({ data: { metrics: {} } } as never);
  });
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

  it.each([["SCHOOL_ADMIN", "Get your school ready"], ["COLLEGE_ADMIN", "Get your college ready"]])("shows four cards and the setup guide to a new institution (%s)", async (roleCode, guide) => {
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
    renderWorkspace(roleCode);
    expect(await screen.findByText(guide)).toBeInTheDocument();
    expect(screen.getByText("Create the current academic year.")).toBeInTheDocument();
    expect(screen.queryByText("No institution activity yet")).not.toBeInTheDocument();
    // User decision 25 Dec 2026: every dashboard shows exactly four cards, also on day one.
    expect(document.querySelectorAll(".kpi-grid article")).toHaveLength(4);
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

  it("orders the Principal's cards and moves the rest to 'To do today'", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: { institutionId: "institution-1", metrics: {
      studentAttendanceToday: { status: "SUCCESS", value: { present: 48, absent: 4, onLeave: 1, marked: 53 } },
      marksAwaitingApproval: { status: "SUCCESS", value: 3 },
      resultsAwaitingApproval: { status: "SUCCESS", value: 6 },
      feesCollectedThisMonth: { status: "SUCCESS", value: 50000 },
      staffOnLeave: { status: "SUCCESS", value: 2 },
      studentsAtRisk: { status: "SUCCESS", value: { attendance: 0, academic: 0 } },
      overdueFees: { status: "SUCCESS", value: { invoices: 2, amount: 1000 } },
    } } } as never);
    renderWorkspace("PRINCIPAL_COLLEGE", "TENANT", { approvals: 3, actions: ["APPROVAL_DELEGATE", "ATTENDANCE_VIEW", "RESULT_PUBLISH", "LEDGER_VIEW", "STAFF_RECORD_VIEW"] });
    expect(await screen.findByRole("link", { name: /Attendance today: 48 present/ })).toHaveAttribute("href", "/academic/attendance");
    expect(cardLabels()).toEqual(["Approvals waiting", "Attendance today", "Marks to approve", "Collected this month"]);
    // BLK-06 (retest 22 Dec): marks to approve and results to publish are counted apart.
    expect(screen.getByRole("link", { name: /Marks to approve: 3/ })).toHaveAttribute("href", "/approvals");
    expect(screen.getByRole("link", { name: "Publish: 6 results ready to publish" })).toHaveAttribute("href", "/academic/results");
    expect(screen.getByRole("link", { name: "View: Staff on leave: 2" })).toHaveAttribute("href", "/admin/institutions/institution-1/leave-calendar");
    expect(screen.getByRole("link", { name: "View invoices: Some fees are overdue" })).toHaveAttribute("href", "/finance/invoices");
    // A figure that is zero is not work, so it is not listed.
    expect(screen.queryByText(/Students at risk/)).not.toBeInTheDocument();
    // The banner names the first job, and the text-only "work areas" are gone.
    expect(screen.getByRole("region", { name: "Most important now" })).toHaveTextContent("3 approvals waiting for you");
    expect(screen.queryByText("Academic pulse")).not.toBeInTheDocument();
  });

  it("orders Management's cards, and fills the gap when money may not be seen", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      institutionScope: "ALL",
      metrics: {
        studentAttendanceToday: { status: "SUCCESS", value: { present: 120, absent: 8, onLeave: 2, marked: 130 } },
        resultsAwaitingApproval: { status: "SUCCESS", value: 4 },
      },
    } } as never);
    renderWorkspace("MANAGEMENT", "TENANT", { approvals: 5 });
    expect(await screen.findByText("120 present")).toBeInTheDocument();
    expect(cardLabels()).toEqual(["Approvals waiting", "Attendance today", "Results to publish", "Unread notifications"]);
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
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: { totalStudents: 900, totalStaff: 70, metrics: {} } } as never);
    renderWorkspace("UNIVERSITY_ADMIN", "TENANT", { actions: ["INSTITUTION_CREATE_DRAFT", "USER_VIEW"] });
    expect(await screen.findByRole("link", { name: /Institutions: 3/ })).toHaveAttribute("href", "/admin/institutions");
    expect(screen.getByText("2 active")).toBeInTheDocument();
    expect(cardLabels().slice(0, 3)).toEqual(["Institutions", "Students", "Staff"]);
    expect(screen.queryByText("College North")).not.toBeInTheDocument();
  });

  it("places leadership engagement in the shared C19 extension slot, below the work", () => {
    renderWorkspace("SCHOOL_PRINCIPAL", "INSTITUTION", { actions: ["ATTENDANCE_VIEW"] });
    const slot=document.querySelector('[data-feature-slot="C19"]');
    expect(slot).toBeInTheDocument();
    expect(slot).toContainElement(screen.getByTestId("engagement-leadership"));
    expect(slot?.compareDocumentPosition(screen.getByText("Quick actions"))).toBe(Node.DOCUMENT_POSITION_PRECEDING);
  });

  it("shows a Professor their own work, with no school totals", async () => {
    renderWorkspace("PROFESSOR", "TENANT", { actions: TEACHER_ACTIONS });
    expect(await screen.findByRole("heading", { name: "Today's classes" })).toBeInTheDocument();
    await waitFor(() => expect(cardLabels()).toEqual(["Attendance to mark", "Today's classes", "Homework to check", "Marks due"]));
    expect(screen.getByText("You are all caught up")).toBeInTheDocument();
    expect(screen.getByTestId("school-leadership")).toBeInTheDocument();
    expect(screen.getByTestId("class-parent-contacts")).toBeInTheDocument();
    expect(screen.getByTestId("engagement-teacher")).toBeInTheDocument();
    expect(document.querySelector('[data-feature-slot="C19"]')).not.toBeInTheDocument();
  });
  it("gives a teacher the leave page, with the days left, and the C13 check-in", async () => {
    answerLists({ "/me/leave-balances": [{ leaveYear: 2026, remainingDays: 8 }, { leaveYear: 2026, remainingDays: 4 }, { leaveYear: 2025, remainingDays: 9 }] });
    renderWorkspace("CLASS_TEACHER", "INSTITUTION", { actions: TEACHER_ACTIONS });
    expect(await screen.findByRole("link", { name: /Leave and requests.*12 days of leave left/ })).toHaveAttribute("href", "/self-service");
    expect(screen.getByRole("link", { name: /My check-in/i })).toHaveAttribute(
      "href", "/admin/institutions/inst-1/staff-attendance/check-in"
    );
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
    expect(await screen.findByText("48 present")).toBeInTheDocument();
    expect(cardLabels()).toContain("Results to publish");
    expect(screen.queryByText(/overdue/i)).not.toBeInTheDocument();
    expect(screen.getByText(/4 absent/)).toBeInTheDocument();
  });

  it("counts a teacher's work in the cards and lists it below, with classes in time order", async () => {
    answerLists({
      "/attendance-to-mark": [{ section_id: "s1", period_no: 2, start_time: "10:00:00", end_time: "10:45:00", class_or_program: "Class 6", section_name: "A" }],
      "/timetable": [
        { slot_key: "b", start_time: "11:00:00", end_time: "11:45:00", subject_name: "Science", class_or_program: "Class 7", section_name: "B" },
        { slot_key: "a", start_time: "09:00:00", end_time: "09:45:00", subject_name: "Maths", class_or_program: "Class 6", section_name: "A" },
      ],
      "/homework-to-check": Array.from({ length: 6 }, (_, index) => ({ item_key: `h${index}`, title: `Sheet ${index}`, awaiting_check: 2 })),
      "/marks-due": [{ item_key: "m1", exam_name: "Term 1", status: "REJECTED", class_or_program: "Class 6", section_name: "A" }],
    });
    renderWorkspace("CLASS_TEACHER", "INSTITUTION", { actions: TEACHER_ACTIONS });
    expect(await screen.findByRole("link", { name: /Attendance to mark: 1/ })).toHaveAttribute("href", "/academic/attendance");
    expect(await screen.findByRole("link", { name: /Homework to check: 6/ })).toHaveAttribute("href", "/academic/assignments/review");
    expect(screen.getByRole("link", { name: /Marks due: 1/ })).toHaveAttribute("href", "/academic/marks");
    expect(screen.getByRole("link", { name: /Today's classes: 2/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Mark: Mark attendance: Class 6 · A" })).toHaveAttribute("href", "/academic/attendance");
    expect(screen.getByText("2 more homework tasks to check")).toBeInTheDocument();
    expect(screen.getByText("Class 6 · A · Sent back to you")).toBeInTheDocument();
    const maths = screen.getByText("Maths · Class 6 · A");
    expect(maths.compareDocumentPosition(screen.getByText("Science · Class 7 · B"))).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
    expect(screen.getByRole("region", { name: "Most important now" })).toHaveTextContent("1 class to mark");
  });

  it("does not say 'all caught up' when a list failed, and retries only that list", async () => {
    vi.mocked(sharedGet).mockImplementation((endpoint) => endpoint.endsWith("/marks-due") ? Promise.reject(new Error("offline")) : Promise.resolve({ status: 200, data: [] as never }));
    renderWorkspace("SUBJECT_TEACHER", "INSTITUTION", { actions: TEACHER_ACTIONS });
    const retry = await screen.findByRole("button", { name: "Try again: Marks due" });
    expect(screen.queryByText("You are all caught up")).not.toBeInTheDocument();
    vi.mocked(sharedGet).mockClear();
    vi.mocked(sharedGet).mockResolvedValue({ status: 200, data: [] });
    fireEvent.click(retry);
    expect(await screen.findByText("You are all caught up")).toBeInTheDocument();
    expect(vi.mocked(sharedGet).mock.calls.map(([endpoint]) => endpoint)).toEqual(["/api/tenants/tenant-1/portal/teacher/marks-due"]);
  });

  it("CI-018: gives the Accountant money figures and working finance pages", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: { metrics: {
      paymentsPending: { status: "SUCCESS", value: { amount: 0, count: 0 } },
      overdueFees: { status: "SUCCESS", value: { amount: 1000, invoices: 2 } },
      feesCollectedToday: { status: "ERROR" },
      feesCollectedThisMonth: { status: "SUCCESS", value: 50000 },
      payrollStatus: { status: "SUCCESS", value: { month: "2026-12", status: "DRAFT" } },
    } } } as never);
    vi.mocked(dashboardService.getMetric).mockResolvedValueOnce({ data: { status: "SUCCESS", value: { amount: 700, count: 1 } } } as never);
    renderWorkspace("SCHOOL_ACCOUNTANT", "INSTITUTION", { actions: ["PAYMENT_OFFLINE_RECORD", "LEDGER_VIEW", "FEE_STRUCTURE_CREATE", "PAYROLL_GENERATE"] });
    expect(await screen.findByText("Payroll: Draft")).toBeInTheDocument();
    expect(cardLabels()).toEqual(["Payments pending", "Overdue fees", "Collected today", "Collected this month"]);
    expect(screen.getByRole("region", { name: "Most important now" })).toHaveTextContent("Some fees are overdue");
    expect(screen.getByRole("link", { name: /Collect fees/i })).toHaveAttribute("href", "/finance/collect");
    expect(screen.getByRole("link", { name: /Fee invoices/i })).toHaveAttribute("href", "/finance/invoices");
    expect(screen.getByRole("link", { name: /Fee structures/i })).toHaveAttribute("href", "/finance/structures");
    fireEvent.click(screen.getByRole("button", { name: "Try again: Collected today" }));
    expect(await screen.findByRole("link", { name: /Collected today: ₹700/ })).toBeInTheDocument();
    expect(dashboardService.getMetric).toHaveBeenCalledWith("tenant-1", "feesCollectedToday");
  });

  it("keeps money cards away before the first fee structure, and still shows four cards", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValueOnce({ data: {
      setup: [{ key: "fees", label: "Fees", done: false, path: "/finance/structures", hint: "Create the first fee structure." }],
      metrics: { feesCollectedThisMonth: { status: "SUCCESS", value: 0 }, overdueFees: { status: "SUCCESS", value: { amount: 0, invoices: 0 } } },
    } } as never);
    renderWorkspace("SCHOOL_PRINCIPAL", "INSTITUTION");
    await waitFor(() => expect(cardLabels()).toEqual(["Approvals waiting", "Unread notifications", "My leave balance", "My leave requests"]));
  });

  it("still shows four cards and one Try again when the summary cannot be read", async () => {
    vi.mocked(dashboardService.getSummary).mockRejectedValueOnce({ response: { status: 503 } });
    renderWorkspace("LIBRARIAN", "INSTITUTION");
    expect(await screen.findByText("Could not load your work figures")).toBeInTheDocument();
    expect(cardLabels()).toHaveLength(4);
    expect(screen.queryByText("You are all caught up")).not.toBeInTheDocument();
  });

  it("shows the Governing Body Approver only their leave requests and own notifications", async () => {
    answerLists({ "/approvals/inbox": { items: [
      { subjectType: "LEAVE_REQUEST", requestedAt: new Date(Date.now() - 3 * 86_400_000 - 1000).toISOString() },
      { subjectType: "FEE_STRUCTURE", requestedAt: "2020-01-01T00:00:00Z" },
    ] } });
    renderWorkspace("GOVERNING_BODY_APPROVER", "TENANT", { actions: ["LEDGER_VIEW", "SELF_SERVICE_VIEW", "FEE_STRUCTURE_APPROVE"], approvals: 2 });
    expect(await screen.findByRole("link", { name: /Leave requests waiting: 1/ })).toHaveAttribute("href", "/approvals");
    expect(cardLabels()).toEqual(["Leave requests waiting", "Longest wait", "Unread notifications", "Notifications this week"]);
    expect(screen.getByText("3 days")).toBeInTheDocument();
    expect(screen.queryByText("Latest notices")).not.toBeInTheDocument();
    expect(dashboardService.getSummary).not.toHaveBeenCalled();
  });

});

describe("RoleWorkspace refresh behaviour", () => {
  beforeEach(() => { vi.clearAllMocks(); vi.mocked(sharedGet).mockResolvedValue({ status: 200, data: [] }); });
  it("keeps showing the figures while refreshing and ignores quick tab switches", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValue({ data: {
      institutionId: "institution-1",
      metrics: { pendingApprovals: { status: "SUCCESS", value: 3 }, studentAttendanceToday: { status: "SUCCESS", value: { present: 1, absent: 0, onLeave: 0, marked: 1 } } },
    } } as never);
    renderWorkspace("SCHOOL_PRINCIPAL", "INSTITUTION");
    expect(await screen.findByText("1 present")).toBeInTheDocument();
    expect(dashboardService.getSummary).toHaveBeenCalledTimes(1);
    // Returning to the tab straight away must not fetch again.
    document.dispatchEvent(new Event("visibilitychange"));
    expect(dashboardService.getSummary).toHaveBeenCalledTimes(1);
    // A manual refresh keeps the cards on screen (no skeleton) while it loads.
    vi.mocked(dashboardService.getSummary).mockReturnValueOnce(new Promise(() => {}) as never);
    fireEvent.click(screen.getByRole("button", { name: "Refresh dashboard" }));
    expect(dashboardService.getSummary).toHaveBeenCalledTimes(2);
    expect(screen.getByText("1 present")).toBeInTheDocument();
    expect(screen.queryByLabelText("Loading dashboard figures")).not.toBeInTheDocument();
  });
});
