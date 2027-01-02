import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../store/slices/authSlice";
import platformPermissionsReducer, { setPlatformPermissions } from "../store/slices/platformPermissionsSlice";
import type { SupportSessionState } from "../features/support/useSupportSession";
import AppLayout from "./AppLayout";
import { useTenantBranding } from "../features/branding/useTenantBranding";

vi.setConfig({ testTimeout: 15000, hookTimeout: 15000 });

vi.mock("../services/axios", () => ({
  default: {
    get: vi.fn().mockResolvedValue({ data: {} }),
    post: vi.fn().mockResolvedValue({ data: {} }),
  },
}));

vi.mock("../services/authManager", () => ({
  logout: vi.fn(),
  idleLogout: vi.fn(),
}));

vi.mock("../services/inactivityTracker", () => ({
  SESSION_IDLE_LIMIT_MS: 1800000,
  startInactivityTracker: vi.fn(() => () => {}),
}));

vi.mock("../features/live/liveSocket", () => ({
  LIVE_EVENT_NAME: "edu360:live-event",
  useLiveSocket: vi.fn(),
}));

vi.mock("../features/branding/useTenantBranding", () => ({
  useTenantBranding: vi.fn(() => ({ logoUrl: null, primaryColor: null })),
}));

vi.mock("../features/profile/hooks/useProfilePhoto", () => ({
  useProfilePhoto: vi.fn(() => null),
}));

const mockCanTenantAny = vi.fn();
vi.mock("../features/profile/hooks/useTenantAccess", () => ({
  useTenantAccess: () => ({
    canAny: mockCanTenantAny,
    loading: false,
    error: null,
    permissions: null,
  }),
}));

const mockSupportSession: { isSupportSession: boolean; session: SupportSessionState | null } = {
  isSupportSession: false,
  session: null,
};
vi.mock("../features/support/useSupportSession", () => ({
  useSupportSession: () => mockSupportSession,
}));

function renderLayout(userConfig: Parameters<typeof setUser>[0], initialRoute = "/dashboard") {
  const store = configureStore({
    reducer: {
      auth: authReducer,
      platformPermissions: platformPermissionsReducer,
    },
  });
  store.dispatch(setUser(userConfig));
  if (userConfig?.platformRole) {
    store.dispatch(
      setPlatformPermissions({
        userId: userConfig.id,
        actions: [
          "PLATFORM_USER_MANAGE",
          "TENANT_MANAGE",
          "SECURITY_POLICY_VIEW",
          "INTEGRATION_MANAGE",
          "RELEASE_VIEW",
          "TENANT_EXPORT_APPROVE",
          "LANDING_MANAGE",
        ],
        customRoleName: null,
        stepInRequired: [],
        steppedIn: [],
      })
    );
  }

  return render(
    <Provider store={store}>
      <MemoryRouter initialEntries={[initialRoute]}>
        <Routes>
          <Route element={<AppLayout />}>
            <Route path="*" element={<div>Page Content</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </Provider>
  );
}

const UNIVERSITY_ADMIN = {
  id: "u1",
  displayName: "University Admin",
  tenantId: "tenant-1",
  userType: "STAFF" as const,
  platformRole: null,
  roleCode: "UNIVERSITY_ADMIN",
  roleName: "University Admin",
  photoUrl: null,
  mustChangePassword: false,
};

function sidebar() {
  return screen.getByRole("navigation", { name: "Main navigation" });
}

describe("AppLayout navigation (one grouped menu for every role)", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    // Desktop width: at 1024px or less the app collapses the sidebar to an icon rail (no group headings).
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 1280 });
    localStorage.setItem("edu360-sidebar-collapsed", "false");
    localStorage.removeItem("edu360-nav-closed-groups-v2");
    localStorage.removeItem("edu360-nav-closed-groups-short");
    mockSupportSession.isSupportSession = false;
    mockSupportSession.session = null;
    mockCanTenantAny.mockReturnValue(false);
  });

  it("groups a University Admin's menu under headings, folds the rarely used groups, and keeps personal links", () => {
    mockCanTenantAny.mockReturnValue(true);
    renderLayout(UNIVERSITY_ADMIN);
    const nav = sidebar();

    for (const heading of ["People", "Classes & teaching", "Exams & results", "Money", "Documents", "Communication", "Campus", "Setup", "Governance", "Reports & help", "My space"]) {
      expect(within(nav).getByRole("button", { name: heading })).toBeInTheDocument();
    }

    // Everyday groups are open: Roles & permissions keeps its shield icon.
    const rolesLink = within(nav).getByRole("link", { name: /Roles & permissions/i });
    expect(rolesLink.querySelector('svg[data-icon="shield"]')).toBeInTheDocument();

    // Setup is folded by default, so Term lock only appears once the person opens it.
    expect(within(nav).getByRole("button", { name: "Setup" })).toHaveAttribute("aria-expanded", "false");
    expect(within(nav).queryByRole("link", { name: /Term lock/i })).not.toBeInTheDocument();
    fireEvent.click(within(nav).getByRole("button", { name: "Setup" }));
    const termLockLink = within(nav).getByRole("link", { name: /Term lock/i });
    expect(termLockLink.querySelector('svg[data-icon="lock"]')).toBeInTheDocument();

    // Data protection keeps the key icon (not lock, not shield).
    fireEvent.click(within(nav).getByRole("button", { name: "Reports & help" }));
    const dataProtectionLink = within(nav).getByRole("link", { name: /Data protection/i });
    expect(dataProtectionLink.querySelector('svg[data-icon="key"]')).toBeInTheDocument();
    expect(dataProtectionLink.querySelector('svg[data-icon="lock"]')).toBeNull();

    // Self-service and My sessions stay one click away, under "My space".
    expect(within(nav).getByRole("link", { name: /Self-service/i })).toBeInTheDocument();
    const mySessionsLink = within(nav).getByRole("link", { name: /My sessions/i });
    expect(mySessionsLink.querySelector('svg[data-icon="clock"]')).toBeInTheDocument();
  });

  it("shows only the pages the active role may use, and drops a group that has nothing left", () => {
    mockCanTenantAny.mockImplementation((actions: readonly string[]) => actions.includes("STUDENT_SEARCH"));
    renderLayout(UNIVERSITY_ADMIN);
    const nav = sidebar();

    expect(within(nav).getByRole("link", { name: /Students/i })).toBeInTheDocument();
    expect(within(nav).queryByRole("link", { name: /Users & roles/i })).not.toBeInTheDocument();
    expect(within(nav).queryByRole("link", { name: /Timetable/i })).not.toBeInTheDocument();
    // The calendar is for everyone, so Setup stays but holds only the Calendar.
    expect(within(nav).getByRole("link", { name: /Calendar/i })).toBeInTheDocument();
    expect(within(nav).queryByRole("link", { name: /Term lock/i })).not.toBeInTheDocument();
    // Overview needs no permission, so a role with almost nothing still has a way home.
    expect(within(nav).getByRole("link", { name: /Overview/i })).toBeInTheDocument();
  });

  it("gives a parent the Family space menu (D10): Your child sections, filtered by the parent's actions", () => {
    const parentActions = ["ATTENDANCE_VIEW_OWN", "RESULT_VIEW_OWN", "FEE_VIEW_OWN", "STUDENT_LEAVE_APPLY"];
    mockCanTenantAny.mockImplementation((actions: readonly string[]) => actions.some((a) => parentActions.includes(a)));
    renderLayout({ ...UNIVERSITY_ADMIN, id: "g1", displayName: "Ravi", userType: "GUARDIAN", roleCode: "PARENT_SCHOOL", roleName: "Parent (School)" },
      "/guardian/portal?view=fees");
    const nav = sidebar();
    expect(within(nav).getByRole("link", { name: /Overview/i })).toBeInTheDocument();
    expect(within(nav).getByRole("link", { name: /Attendance/i })).toHaveAttribute("href", "/guardian/portal?view=attendance");
    expect(within(nav).getByRole("link", { name: /Results/i })).toHaveAttribute("href", "/guardian/portal?view=results");
    expect(within(nav).getByRole("link", { name: /Medical exemption/i })).toBeInTheDocument();
    // A parent cannot open the notice board (no notice action), so it is not offered.
    expect(within(nav).queryByRole("link", { name: /Notices/i })).not.toBeInTheDocument();
    // Only the section being viewed is marked current.
    expect(within(nav).getByRole("link", { name: /Fees & receipts/i })).toHaveClass("is-active");
    expect(within(nav).getByRole("link", { name: /Attendance/i })).not.toHaveClass("is-active");
  });

  it("names the structure page for the level: classes for a school, academic structure for a college", () => {
    mockCanTenantAny.mockReturnValue(true);
    const school = renderLayout({ ...UNIVERSITY_ADMIN, roleCode: "SCHOOL_ADMIN", roleName: "School Admin" });
    expect(within(sidebar()).getByRole("link", { name: /Classes & structure/i })).toBeInTheDocument();
    // A standalone school still needs its institution page (for example to name the Principal's leave approver).
    fireEvent.click(within(sidebar()).getByRole("button", { name: "Setup" }));
    expect(within(sidebar()).getByRole("link", { name: /^Institution$/i })).toBeInTheDocument();
    school.unmount();

    renderLayout({ ...UNIVERSITY_ADMIN, roleCode: "COLLEGE_ADMIN", roleName: "College Admin" });
    expect(within(sidebar()).getByRole("link", { name: /Academic structure/i })).toBeInTheDocument();
    expect(within(sidebar()).queryByRole("link", { name: /Classes & structure/i })).not.toBeInTheDocument();
  });

  it("remembers which groups a person folded", () => {
    mockCanTenantAny.mockReturnValue(true);
    renderLayout(UNIVERSITY_ADMIN);
    const nav = sidebar();

    fireEvent.click(within(nav).getByRole("button", { name: "Setup" }));
    expect(JSON.parse(localStorage.getItem("edu360-nav-closed-groups-v2") ?? "[]")).not.toContain("Setup");
    fireEvent.click(within(nav).getByRole("button", { name: "People" }));
    expect(JSON.parse(localStorage.getItem("edu360-nav-closed-groups-v2") ?? "[]")).toContain("People");
    expect(within(nav).queryByRole("link", { name: /Roles & permissions/i })).not.toBeInTheDocument();
  });

  it("shows a short menu in full, even when a long menu was folded on this computer", () => {
    mockCanTenantAny.mockImplementation((actions: readonly string[]) => actions.includes("BOOK_ISSUE_RETURN"));
    localStorage.setItem("edu360-nav-closed-groups-v2", JSON.stringify(["Setup", "Campus"]));
    renderLayout(UNIVERSITY_ADMIN);
    const nav = sidebar();
    expect(within(nav).getByRole("link", { name: /Library/i })).toBeInTheDocument();

    fireEvent.click(within(nav).getByRole("button", { name: "Campus" }));
    expect(within(nav).queryByRole("link", { name: /Library/i })).not.toBeInTheDocument();
    expect(JSON.parse(localStorage.getItem("edu360-nav-closed-groups-v2") ?? "[]")).toEqual(["Setup", "Campus"]);
  });

  it("never folds away the group that holds the page the person is on", () => {
    mockCanTenantAny.mockReturnValue(true);
    localStorage.setItem("edu360-nav-closed-groups-v2", JSON.stringify(["Setup"]));
    renderLayout(UNIVERSITY_ADMIN, "/admin/setup/term-lock");
    expect(within(sidebar()).getByRole("link", { name: /Term lock/i })).toBeInTheDocument();
  });

  it("scrolls a searched destination into view inside the sidebar", async () => {
    mockCanTenantAny.mockReturnValue(true);
    renderLayout(UNIVERSITY_ADMIN);
    const nav = sidebar();
    Object.defineProperty(nav, "clientHeight", { configurable: true, value: 120 });
    Object.defineProperty(nav, "scrollHeight", { configurable: true, value: 600 });
    vi.spyOn(nav, "getBoundingClientRect").mockReturnValue({
      x: 0, y: 10, top: 10, right: 220, bottom: 130, left: 0, width: 220, height: 120, toJSON: () => ({}),
    });
    const scrollTo = vi.fn();
    Object.defineProperty(nav, "scrollTo", { configurable: true, value: scrollTo });

    fireEvent.change(screen.getByRole("combobox"), { target: { value: "Term lock" } });
    fireEvent.click(within(screen.getByRole("listbox")).getAllByRole("option")[0]);
    const activeLink = await within(nav).findByRole("link", { name: /Term lock/i });
    vi.spyOn(activeLink, "getBoundingClientRect").mockReturnValue({
      x: 0, y: 160, top: 160, right: 200, bottom: 204, left: 0, width: 200, height: 44, toJSON: () => ({}),
    });

    await waitFor(() => {
      expect(scrollTo).toHaveBeenCalledWith(expect.objectContaining({ behavior: "instant", top: expect.any(Number) }));
    });
  });

  it("does not expose Role Preview to support sessions", () => {
    mockSupportSession.isSupportSession = true;
    mockSupportSession.session = {
      ticketNumber: "T-100",
      token: "mock-token",
      tenantId: "tenant-1",
      expiresAt: null,
    };

    renderLayout({
      id: "sup-1",
      displayName: "Support Engineer",
      tenantId: "tenant-1",
      userType: "STAFF",
      platformRole: null,
      roleCode: "SUPPORT_OPERATOR",
      roleName: "Support Operator",
      photoUrl: null,
      mustChangePassword: false,
    });

    expect(screen.queryByRole("link", { name: /Role Previews/i })).not.toBeInTheDocument();
  });

  it("keeps Role Preview available to the Product Owner", () => {
    renderLayout({
      id: "owner-1",
      displayName: "Product Owner",
      tenantId: null,
      userType: null,
      platformRole: "PRODUCT_OWNER",
      roleCode: null,
      roleName: "Product Owner",
      photoUrl: null,
      mustChangePassword: false,
    });

    const rolePreviewsLink = screen.getByRole("link", { name: /Role previews/i });
    expect(rolePreviewsLink.querySelector('svg[data-icon="eye"]')).toBeInTheDocument();
  });

  it("groups the platform console the same way, with Data protection under Insight & governance", () => {
    renderLayout({
      id: "plt-1",
      displayName: "Platform Admin",
      tenantId: null,
      userType: null,
      platformRole: "PLATFORM_ADMIN",
      roleCode: null,
      roleName: null,
      photoUrl: null,
      mustChangePassword: false,
    });
    const nav = sidebar();

    expect(within(nav).getByRole("button", { name: "People & access" })).toBeInTheDocument();
    // Nothing in the platform menu is folded away: Data protection and Security policy are visible straight away.
    expect(within(nav).getByRole("button", { name: "Insight & governance" })).toHaveAttribute("aria-expanded", "true");

    const dataProtectionLink = within(nav).getByRole("link", { name: /Data protection/i });
    expect(dataProtectionLink.querySelector('svg[data-icon="key"]')).toBeInTheDocument();
    expect(dataProtectionLink.querySelector('svg[data-icon="shield"]')).toBeNull();
    // The platform console has no tenant "My space" group.
    expect(within(nav).queryByRole("button", { name: "My space" })).not.toBeInTheDocument();
  });

  it("has a Skip to content link that moves focus to the main area", () => {
    mockCanTenantAny.mockReturnValue(true);
    renderLayout(UNIVERSITY_ADMIN);
    const skip = screen.getByRole("link", { name: "Skip to content" });
    expect(skip).toHaveAttribute("href", "#main-content");
    fireEvent.click(skip);
    expect(screen.getByRole("main")).toHaveFocus();
  });

  it("UX-21: labels the scope from the tenant kind, so a school's Management sees School, not University", () => {
    mockCanTenantAny.mockReturnValue(true);
    vi.mocked(useTenantBranding).mockReturnValue({
      logoUrl: null,
      tenantName: "Claude Institution",
      tenantType: "STANDALONE_SCHOOL",
      loading: false,
    });
    try {
      renderLayout({
        ...UNIVERSITY_ADMIN,
        roleCode: "MANAGEMENT",
        roleName: "Management",
      });
      const context = document.querySelector(".app-topbar__context");
      expect(context?.textContent).toContain("School");
      expect(context?.textContent).not.toContain("University");
    } finally {
      vi.mocked(useTenantBranding).mockReturnValue({ logoUrl: null, primaryColor: null } as never);
    }
  });
});

describe("AppLayout search (CT-18)", () => {
  beforeEach(() => {
    mockSupportSession.isSupportSession = false;
    mockSupportSession.session = null;
  });

  it.each([[true], [false]])("offers Publish report cards only with RESULT_PUBLISH (has it: %s)", (has) => {
    mockCanTenantAny.mockImplementation((actions: string[]) => has || !actions.includes("RESULT_PUBLISH") || actions.length > 1);
    renderLayout(UNIVERSITY_ADMIN);
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "publish results" } });
    // The report-card action shows only to a role that can publish.
    expect(screen.queryAllByRole("option", { name: /Publish report cards/ })).toHaveLength(has ? 1 : 0);
  });
});

describe("AppLayout: personal and phone entries", () => {
  const mobile = () => screen.getByRole("navigation", { name: "Mobile navigation" });

  beforeEach(() => {
    vi.clearAllMocks();
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 1280 });
    localStorage.setItem("edu360-sidebar-collapsed", "false");
    mockSupportSession.isSupportSession = false;
    mockSupportSession.session = null;
    mockCanTenantAny.mockReturnValue(false);
  });

  it("gives staff My leave, and My requests only when they have no Approvals page", () => {
    renderLayout({ ...UNIVERSITY_ADMIN, userType: "STAFF" as const });
    expect(within(sidebar()).getByRole("link", { name: "My leave" })).toHaveAttribute("href", "/self-service?tab=leaves");
    expect(within(sidebar()).getByRole("link", { name: "My requests" })).toHaveAttribute("href", "/my-requests?view=mine");
    cleanup();
    mockCanTenantAny.mockReturnValue(true);
    renderLayout({ ...UNIVERSITY_ADMIN, userType: "STAFF" as const });
    expect(within(sidebar()).queryByRole("link", { name: "My requests" })).not.toBeInTheDocument();
  });

  it("hides Medical exemption from a student who may not apply for leave", () => {
    const student = { ...UNIVERSITY_ADMIN, userType: "STUDENT" as const, roleCode: "STUDENT_SCHOOL", roleName: "Student" };
    renderLayout(student);
    expect(within(sidebar()).queryByRole("link", { name: /Medical exemption/i })).not.toBeInTheDocument();
    cleanup();
    mockCanTenantAny.mockImplementation((actions: readonly string[]) => actions.includes("STUDENT_LEAVE_APPLY"));
    renderLayout(student);
    expect(within(sidebar()).getByRole("link", { name: /Medical exemption/i })).toBeInTheDocument();
  });

  it("fills the phone bar with four pages, the daily work first", () => {
    mockCanTenantAny.mockImplementation((actions: readonly string[]) => actions.includes("PAYMENT_OFFLINE_RECORD"));
    renderLayout({ ...UNIVERSITY_ADMIN, userType: "STAFF" as const });
    const links = within(mobile()).getAllByRole("link");
    expect(links).toHaveLength(4);
    expect(links[1]).toHaveTextContent("Collect fees");
  });
});
