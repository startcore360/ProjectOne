import { render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import notificationsReducer, { setPendingApprovalCount, setUnreadCount } from "../../../store/slices/notificationsSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { TENANT_ROUTE_ACTIONS } from "../../../routes/tenantRouteActions";
import { clearInstitutionsCache } from "../../../hooks";
import { institutionService } from "../../institution-admin/api/institutionService";
import { roleDashboardCatalog } from "../../role-previews/roleDashboardCatalog";
import { dashboardService } from "../api/dashboardService";
import { sharedGet } from "../api/sharedGet";
import { RoleWorkspace } from "./RoleWorkspace";
import { arrangeFigures, canOpen, isZero, type FigureInput } from "./roleWorkspaceConfig";
import { FIGURES } from "./roleWorkspaceFigures";

vi.mock("./EngagementPanels", () => ({ EngagementFeatureSwitch: () => null, EngagementLeadershipPanel: () => null, EngagementTeacherPanel: () => null }));
vi.mock("./SchoolLeadershipPanel", () => ({ SchoolLeadershipPanel: () => null }));
vi.mock("./ClassParentContactsPanel", () => ({ ClassParentContactsPanel: () => null }));
vi.mock("../api/sharedGet", () => ({ sharedGet: vi.fn() }));
vi.mock("../api/dashboardService", () => ({ dashboardService: { getSummary: vi.fn(), getMetric: vi.fn() } }));
vi.mock("../../institution-admin/api/institutionService", () => ({ institutionService: { listInstitutions: vi.fn(), listMasterCalendarEvents: vi.fn().mockResolvedValue([]) } }));
vi.mock("../../campus-operations/api/campusOperationsApi", () => ({ campusOperationsApi: { notices: vi.fn().mockResolvedValue([]) } }));

const NOT_STAFF = ["STUDENT_COLLEGE", "STUDENT_SCHOOL", "PARENT_COLLEGE", "PARENT_SCHOOL", "APPLICANT"];
const STAFF_ROLES = roleDashboardCatalog.filter((role) => role.level !== "Platform" && !NOT_STAFF.includes(role.code)).map((role) => role.code);

/** A real-looking value for every server figure. 10 on purpose: it must never count as zero. */
const COUNTS = { present: 10, absent: 1, onLeave: 0, marked: 11 };
const MONEY = { amount: 10, count: 10, invoices: 10 };
const VALUES: Record<string, unknown> = {
  studentAttendanceToday: COUNTS, departmentAttendanceToday: COUNTS, staffAttendanceToday: COUNTS,
  paymentsPending: MONEY, overdueFees: MONEY, feesCollectedToday: MONEY, libraryFinesDue: MONEY,
  payrollStatus: { month: "2026-12", status: "DRAFT" }, upcomingExams: { count: 10, nextName: "Term 1", nextDate: "2027-01-10" },
  transportSeats: { allocated: 10, capacity: 40 }, studentsAtRisk: { attendance: 10, academic: 10 },
};
const allMetrics = Object.fromEntries([...Object.keys(FIGURES), "departmentSubjects"].map((key) => [key, { status: "SUCCESS" as const, value: VALUES[key] ?? 10 }]));
const deniedMetrics = Object.fromEntries(Object.keys(allMetrics).map((key) => [key, { status: "DENIED" as const }]));
const ALL_ACTIONS = [...new Set<string>([...Object.values(TENANT_ROUTE_ACTIONS).flat(), "ASSIGNMENT_EVALUATE", "HALL_TICKET_GENERATE", "STUDENT_SEARCH", "RESULT_PUBLISH"])];

function renderRole(roleCode: string, allowedActions: string[]) {
  const store = configureStore({ reducer: { auth: authReducer, notifications: notificationsReducer, tenantPermissions: tenantPermissionsReducer } });
  store.dispatch(setUser({ id: "u1", displayName: "Asha", tenantId: "tenant-1", userType: "STAFF", platformRole: null, roleCode, roleName: roleCode, photoUrl: null, mustChangePassword: false }));
  store.dispatch(setTenantPermissions({ tenantId: "tenant-1", userAccountId: "u1", activeRoleCode: roleCode, activeRoleName: roleCode, scopeType: "INSTITUTION", institutionId: "inst-1", departmentId: null, allowedActions }));
  store.dispatch(setPendingApprovalCount(0));
  store.dispatch(setUnreadCount(0));
  return render(<Provider store={store}><MemoryRouter><RoleWorkspace name="Asha" roleCode={roleCode} /></MemoryRouter></Provider>);
}
const cards = () => [...document.querySelectorAll(".kpi-grid article")];
const settled = () => waitFor(() => {
  expect(cards()).toHaveLength(4);
  expect(screen.queryByText("Loading…")).not.toBeInTheDocument();
});
const hrefs = () => [...document.querySelectorAll("a[href]")].map((link) => link.getAttribute("href")!);
const isAdmin = (roleCode: string) => roleCode === "SCHOOL_ADMIN" || roleCode === "COLLEGE_ADMIN";

describe("every staff role", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearInstitutionsCache();
    vi.mocked(sharedGet).mockResolvedValue({ status: 200, data: [] });
  });

  it("covers the whole staff catalogue", () => expect(STAFF_ROLES.length).toBeGreaterThan(50));

  it.each(STAFF_ROLES)("%s shows exactly four cards when every optional figure is denied", async (roleCode) => {
    const denied = { response: { status: 403 } };
    vi.mocked(sharedGet).mockRejectedValue(denied);
    vi.mocked(institutionService.listInstitutions).mockRejectedValue(denied);
    vi.mocked(dashboardService.getSummary).mockResolvedValue({ data: { institutionId: "inst-1", metrics: deniedMetrics } } as never);
    renderRole(roleCode, []);
    await settled();
    // Nobody is sent to a page they may not open. (School and College Admin are drawn by AdminOverview.)
    if (!isAdmin(roleCode)) expect(hrefs().filter((href) => !canOpen(href, []))).toEqual([]);
  });

  it.each(STAFF_ROLES)("%s shows exactly four cards when every figure is allowed", async (roleCode) => {
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({ total: 1, items: [{ institutionId: "i1", name: "North", status: "ACTIVE" }] } as never);
    vi.mocked(dashboardService.getSummary).mockResolvedValue({ data: { institutionId: "inst-1", totalStudents: 10, totalStaff: 10, metrics: allMetrics } } as never);
    renderRole(roleCode, ALL_ACTIONS);
    await settled();
    const labels = cards().map((card) => card.querySelector(".kpi__label")?.textContent);
    expect(new Set(labels).size).toBe(4);
    if (!isAdmin(roleCode)) expect(hrefs().filter((href) => !canOpen(href, ALL_ACTIONS))).toEqual([]);
  });
});

describe("order of the cards", () => {
  const input: FigureInput = {
    summary: { metrics: allMetrics }, overrides: {}, allowedActions: ALL_ACTIONS, institutionId: "inst-1",
    local: { approvals: { status: "SUCCESS", value: 10 }, attendanceToMark: { status: "SUCCESS", value: 0 }, classesToday: { status: "SUCCESS", value: 0 }, homeworkToCheck: { status: "SUCCESS", value: 0 }, marksDue: { status: "SUCCESS", value: 0 } },
  };
  it.each([
    ["SCHOOL_PRINCIPAL", ["approvals", "studentAttendanceToday", "marksAwaitingApproval", "feesCollectedThisMonth"], ["resultsAwaitingApproval", "studentsAtRisk", "staffOnLeave", "overdueFees"]],
    ["SCHOOL_ACCOUNTANT", ["paymentsPending", "overdueFees", "feesCollectedToday", "feesCollectedThisMonth"], ["payrollStatus", "approvals"]],
    ["SCHOOL_LIBRARIAN", ["booksOverdue", "bookReservations", "booksIssuedToday", "libraryFinesDue"], ["approvals"]],
    ["HR_MANAGER", ["leaveToVerify", "staffDocumentsToVerify", "staff", "staffOnLeave"], ["approvals"]],
    ["HEAD_OF_DEPARTMENT", ["approvals", "departmentAttendanceToday", "departmentMarksToApprove", "departmentFaculty"], []],
    ["CLASS_TEACHER", ["attendanceToMark", "classesToday", "homeworkToCheck", "marksDue"], ["approvals"]],
  ])("%s", (roleCode, expectedCards, expectedExtras) => {
    const { cards: main, extras } = arrangeFigures(roleCode, input);
    expect(main.map((figure) => figure.key)).toEqual(expectedCards);
    expect(extras.map((figure) => figure.key)).toEqual(expectedExtras);
  });

  it("moves the next figure up when one is denied", () => {
    const metrics = { ...allMetrics, feesCollectedThisMonth: { status: "DENIED" as const } };
    expect(arrangeFigures("SCHOOL_PRINCIPAL", { ...input, summary: { metrics } }).cards.map((figure) => figure.key))
      .toEqual(["approvals", "studentAttendanceToday", "marksAwaitingApproval", "studentsAtRisk"]);
  });

  it("gives the shared place to results when no marks are waiting", () => {
    const metrics = { ...allMetrics, marksAwaitingApproval: { status: "SUCCESS" as const, value: 0 } };
    expect(arrangeFigures("SCHOOL_PRINCIPAL", { ...input, summary: { metrics } }).cards[2].key).toBe("resultsAwaitingApproval");
  });
});

describe("isZero", () => {
  it.each([[0, true], [NaN, true], [10, false], [100, false], [1, false]])("%s -> %s", (value, expected) => expect(isZero(value)).toBe(expected));

  it("treats 10 waiting items as work", () => {
    const { cards: main } = arrangeFigures("LIBRARIAN", { summary: { metrics: allMetrics }, overrides: {}, local: {}, allowedActions: [], institutionId: "" });
    expect(main[0].task?.title).toBe("10 books overdue");
  });
});
