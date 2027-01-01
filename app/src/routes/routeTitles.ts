import { personalNavigation, platformNavigation, tenantNavigation } from "../layout/navigationConfig";

const APP_NAME = "EDU 360";

/** Pages that are not in any menu. A page in a menu takes its menu name, so the two can never differ. */
const ROUTE_TITLES: Array<{ pattern: RegExp; title: string }> = [
  // Auth
  { pattern: /^\/login\/?$/, title: "Sign In" },
  { pattern: /^\/change-password\/?$/, title: "Change Password" },

  // Platform console
  { pattern: /^\/platform\/?$/, title: "Platform Overview" },
  // FE-ROUTE-001: the detail pages (one record) have their own titles.
  { pattern: /^\/platform\/tenants\/[^/]+\/?$/, title: "Tenant Details" },
  { pattern: /^\/platform\/invoices\/[^/]+\/?$/, title: "Invoice Details" },
  { pattern: /^\/platform\/tickets\/[^/]+\/?$/, title: "Ticket Details" },
  { pattern: /^\/platform\/users\/[^/]+\/?$/, title: "Platform User Details" },

  // University Admin
  { pattern: /^\/admin\/institutions\/[^/]+\/appraisals\/?$/, title: "Staff Appraisals" },
  { pattern: /^\/admin\/institutions\/[^/]+\/?$/, title: "Institution Details" },
  { pattern: /^\/admin\/setup\/hierarchy\/?$/, title: "Institution Hierarchy" },
  { pattern: /^\/admin\/setup\/structure\/[^/]+\/departments\/[^/]+\/?$/, title: "Department Details" },
  { pattern: /^\/admin\/setup\/structure\/[^/]+\/programs\/[^/]+\/?$/, title: "Program Details" },
  { pattern: /^\/admin\/setup\/structure\/[^/]+\/sections\/[^/]+\/?$/, title: "Section Details" },
  { pattern: /^\/admin\/setup\/structure\/[^/]+\/academic-sessions\/[^/]+\/?$/, title: "Academic Session Details" },
  { pattern: /^\/admin\/staff\/[^/]+\/?$/, title: "Staff Profile" },
  { pattern: /^\/admin\/setup\/calendar-events\/?$/, title: "Academic Calendar Events" },
  { pattern: /^\/admin\/setup\/weekly-off\/?$/, title: "Weekly Off Rules" },
  { pattern: /^\/admin\/setup\/delegations\/?$/, title: "Delegations & Approvals" },

  // Tenants & Students
  { pattern: /^\/tenants\/users\/[^/]+\/?$/, title: "Tenant User Details" },
  { pattern: /^\/tenants\/users\/?$/, title: "Tenant Users" },
  { pattern: /^\/tenants\/students\/[^/]+\/guardians\/[^/]+\/?$/, title: "Student Guardian Details" },
  { pattern: /^\/tenants\/students\/[^/]+\/notes\/[^/]+\/?$/, title: "Student Note Details" },
  { pattern: /^\/tenants\/students\/[^/]+\/legal-holds\/[^/]+\/?$/, title: "Student Legal Hold Details" },
  { pattern: /^\/tenants\/students\/[^/]+\/?$/, title: "Student Profile" },
  { pattern: /^\/tenants\/students\/?$/, title: "Student Directory" },

  // Common Tenant Views
  { pattern: /^\/role-previews?\/?/, title: "Role Preview" },
  { pattern: /^\/profile\/?$/, title: "Profile" },

  // Detail pages and pages opened from another page
  { pattern: /^\/verify\/certificate\/?$/, title: "Check a certificate" },
  { pattern: /^\/verify\/id-card\/?$/, title: "Check an ID card" },
  { pattern: /^\/student\/portal\/?$/, title: "Student space" },
  { pattern: /^\/guardian\/portal\/?$/, title: "Your child" },
  { pattern: /^\/student\/payments\/?$/, title: "Pay fees" },
  { pattern: /^\/guardian\/payments\/?$/, title: "Pay fees" },
  { pattern: /^\/student\/medical-exemptions\/?$/, title: "Medical exemption" },
  { pattern: /^\/self-service\/leave-requests\/?$/, title: "Leave requests" },
  { pattern: /^\/my-requests\/?$/, title: "My requests" },
  { pattern: /^\/engagement\/?$/, title: "Engagement" },
  { pattern: /^\/academic\/assignments\/review\/?$/, title: "Homework to check" },
  { pattern: /^\/academic\/timetable\/grid\/?$/, title: "Timetable" },
  { pattern: /^\/academic\/attendance\/uploads\/?$/, title: "Upload attendance" },
  { pattern: /^\/academic\/attendance\/shortage\/?$/, title: "Attendance shortage" },
  { pattern: /^\/academic\/attendance\/daily\/?$/, title: "Daily attendance sheet" },
  { pattern: /^\/admin\/students\/[^/]+\/?$/, title: "Student profile" },
  { pattern: /^\/admin\/users\/[^/]+\/?$/, title: "User details" },
  { pattern: /^\/admin\/students\/[^/]+\/guardians\/[^/]+\/?$/, title: "Guardian details" },
  { pattern: /^\/admin\/students\/[^/]+\/notes\/[^/]+\/?$/, title: "Student note" },
  { pattern: /^\/admin\/students\/[^/]+\/legal-holds\/[^/]+\/?$/, title: "Legal hold" },
  { pattern: /^\/admin\/institutions\/[^/]+\/leave-calendar\/?$/, title: "Staff leave calendar" },
  { pattern: /^\/admin\/institutions\/[^/]+\/leave-policy\/?$/, title: "Leave policy" },
  { pattern: /^\/admin\/institutions\/[^/]+\/people-readiness\/?$/, title: "Staff readiness" },
  { pattern: /^\/admin\/institutions\/[^/]+\/staff-attendance\/check-in\/?$/, title: "Staff check-in" },
  { pattern: /^\/admin\/institutions\/[^/]+\/staff-attendance\/register\/?$/, title: "Staff attendance register" },
  { pattern: /^\/admin\/institutions\/[^/]+\/staff-attendance\/approvals\/?$/, title: "Approvals" },
  { pattern: /^\/admin\/institutions\/[^/]+\/staff-attendance\/monthly-report\/?$/, title: "Monthly staff attendance" },
  { pattern: /^\/admin\/institutions\/[^/]+\/staff-attendance\/rules\/?$/, title: "Staff attendance rules" },
];

const MENU_TITLES = new Map<string, string>();
for (const item of [
  ...platformNavigation,
  ...tenantNavigation("workspace"),
  ...tenantNavigation("university"),
  ...tenantNavigation("school"),
  ...personalNavigation,
]) {
  // "/platform" is "Overview" in its menu, which says too little in a browser tab.
  if (!item.to.includes("?") && item.to !== "/platform" && !MENU_TITLES.has(item.to)) MENU_TITLES.set(item.to, item.label);
}

/** The page's own name, or undefined for an address we do not know. */
export function getPageTitle(pathname: string): string | undefined {
  const path = pathname.length > 1 ? pathname.replace(/\/$/, "") : pathname;
  return MENU_TITLES.get(path) ?? ROUTE_TITLES.find((route) => route.pattern.test(pathname))?.title;
}

/** The browser tab title. */
export function getTitleForPath(pathname: string): string {
  const title = getPageTitle(pathname);
  return title ? `${title} — ${APP_NAME}` : APP_NAME;
}
