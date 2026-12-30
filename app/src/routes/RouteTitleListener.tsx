import { useEffect } from "react";
import { useLocation } from "react-router-dom";

const APP_NAME = "EDU 360";

const ROUTE_TITLES: Array<{ pattern: RegExp; title: string }> = [
  // Auth
  { pattern: /^\/login\/?$/, title: "Sign In" },
  { pattern: /^\/change-password\/?$/, title: "Change Password" },

  // Platform console
  { pattern: /^\/platform\/?$/, title: "Platform Overview" },
  { pattern: /^\/platform\/tenants\/?$/, title: "Tenants" },
  { pattern: /^\/platform\/plans\/?$/, title: "Plans & Packages" },
  { pattern: /^\/platform\/invoices\/?$/, title: "Invoices & Billing" },
  { pattern: /^\/platform\/releases\/?$/, title: "Releases & Deployments" },
  { pattern: /^\/platform\/reports\/?$/, title: "Reports" },
  { pattern: /^\/platform\/security-policy\/?$/, title: "Security Policy" },
  { pattern: /^\/platform\/tickets\/?$/, title: "Support Tickets" },
  { pattern: /^\/platform\/users\/?$/, title: "Platform Users" },
  { pattern: /^\/platform\/roles\/?$/, title: "Platform Roles" },
  { pattern: /^\/platform\/role-templates\/?$/, title: "Role Templates" },
  { pattern: /^\/platform\/support\/?$/, title: "Support Access" },
  { pattern: /^\/platform\/audit\/?$/, title: "Audit Log" },
  { pattern: /^\/platform\/usage-counts\/?$/, title: "Usage Counts" },
  { pattern: /^\/platform\/backup-status\/?$/, title: "Backup Status" },
  { pattern: /^\/platform\/integration-types\/?$/, title: "Integration Types" },
  { pattern: /^\/platform\/data-protection\/?$/, title: "Platform Data Protection" },
  { pattern: /^\/platform\/landing\/?$/, title: "Landing & Enquiries" },
  // FE-ROUTE-001: the detail pages (one record) have their own titles.
  { pattern: /^\/platform\/tenants\/[^/]+\/?$/, title: "Tenant Details" },
  { pattern: /^\/platform\/invoices\/[^/]+\/?$/, title: "Invoice Details" },
  { pattern: /^\/platform\/tickets\/[^/]+\/?$/, title: "Ticket Details" },
  { pattern: /^\/platform\/users\/[^/]+\/?$/, title: "Platform User Details" },
  // The combined screens (tabs inside one page).
  { pattern: /^\/approvals\/?$/, title: "Approvals" },
  { pattern: /^\/calendar\/?$/, title: "Calendar" },
  { pattern: /^\/governance\/?$/, title: "Governance" },

  // University Admin
  { pattern: /^\/admin\/institutions\/[^/]+\/appraisals\/?$/, title: "Staff Appraisals" },
  { pattern: /^\/admin\/institutions\/[^/]+\/?$/, title: "Institution Details" },
  { pattern: /^\/admin\/institutions\/?$/, title: "Institutions" },
  { pattern: /^\/admin\/setup\/hierarchy\/?$/, title: "Institution Hierarchy" },
  { pattern: /^\/admin\/setup\/structure\/[^/]+\/departments\/[^/]+\/?$/, title: "Department Details" },
  { pattern: /^\/admin\/setup\/structure\/[^/]+\/programs\/[^/]+\/?$/, title: "Program Details" },
  { pattern: /^\/admin\/setup\/structure\/[^/]+\/sections\/[^/]+\/?$/, title: "Section Details" },
  { pattern: /^\/admin\/setup\/structure\/[^/]+\/academic-sessions\/[^/]+\/?$/, title: "Academic Session Details" },
  { pattern: /^\/admin\/setup\/structure\/?$/, title: "Academic Structure" },
  { pattern: /^\/admin\/staff\/[^/]+\/?$/, title: "Staff Profile" },
  { pattern: /^\/admin\/staff\/?$/, title: "Staff Directory" },
  { pattern: /^\/admin\/users\/?$/, title: "User Management" },
  { pattern: /^\/admin\/roles\/?$/, title: "Roles & Permissions" },
  { pattern: /^\/admin\/missing-roles\/?$/, title: "Missing Roles" },
  { pattern: /^\/admin\/setup\/mentor\/?$/, title: "Mentor Assignment" },
  { pattern: /^\/admin\/setup\/class-teacher\/?$/, title: "Class Teacher Assignment" },
  { pattern: /^\/admin\/setup\/student-login\/?$/, title: "Student Login Switch" },
  { pattern: /^\/admin\/setup\/calendar-events\/?$/, title: "Academic Calendar Events" },
  { pattern: /^\/admin\/setup\/attendance-rules\/?$/, title: "Attendance Rules" },
  { pattern: /^\/admin\/setup\/weekly-off\/?$/, title: "Weekly Off Rules" },
  { pattern: /^\/admin\/setup\/term-lock\/?$/, title: "Term Lock" },
  { pattern: /^\/admin\/setup\/delegations\/?$/, title: "Delegations & Approvals" },
  { pattern: /^\/admin\/setup\/academic-governance\/?$/, title: "Academic Governance" },

  // Tenants & Students
  { pattern: /^\/tenants\/users\/[^/]+\/?$/, title: "Tenant User Details" },
  { pattern: /^\/tenants\/users\/?$/, title: "Tenant Users" },
  { pattern: /^\/tenants\/students\/[^/]+\/guardians\/[^/]+\/?$/, title: "Student Guardian Details" },
  { pattern: /^\/tenants\/students\/[^/]+\/notes\/[^/]+\/?$/, title: "Student Note Details" },
  { pattern: /^\/tenants\/students\/[^/]+\/legal-holds\/[^/]+\/?$/, title: "Student Legal Hold Details" },
  { pattern: /^\/tenants\/students\/[^/]+\/?$/, title: "Student Profile" },
  { pattern: /^\/tenants\/students\/?$/, title: "Student Directory" },
  { pattern: /^\/tenant\/data-protection\/?$/, title: "Data Protection" },

  // Common Tenant Views
  { pattern: /^\/dashboard\/?$/, title: "Dashboard" },
  { pattern: /^\/admissions\/apply\/?$/, title: "Admissions Application" },
  { pattern: /^\/admissions\/cycles\/?$/, title: "Admission Cycles" },
  { pattern: /^\/admissions\/scrutiny\/?$/, title: "Application Scrutiny" },
  { pattern: /^\/admissions\/merit\/?$/, title: "Merit Lists" },
  { pattern: /^\/support\/?$/, title: "Support" },
  { pattern: /^\/role-previews?\/?/, title: "Role Preview" },
  { pattern: /^\/profile\/?$/, title: "Profile" },
  { pattern: /^\/self-service\/?$/, title: "Self-Service" },
  { pattern: /^\/notices\/?$/, title: "Notice Board & Circulars" },
  { pattern: /^\/communications\/?$/, title: "Communications & Dispatch" },
  { pattern: /^\/library\/?$/, title: "Library Operations" },
  { pattern: /^\/transport\/?$/, title: "Transport Tracking" },
  { pattern: /^\/executive-dashboard\/?$/, title: "Executive Dashboard" },
  { pattern: /^\/sessions\/?$/, title: "Sessions" },
];

// eslint-disable-next-line react-refresh/only-export-components
export function getTitleForPath(pathname: string): string {
  for (const route of ROUTE_TITLES) {
    if (route.pattern.test(pathname)) {
      return `${route.title} — ${APP_NAME}`;
    }
  }
  return APP_NAME;
}

/**
 * RouteTitleListener automatically updates document.title based on the current location.
 */
export function RouteTitleListener(): null {
  const { pathname } = useLocation();

  useEffect(() => {
    const previousTitle = document.title;
    document.title = getTitleForPath(pathname);

    return () => {
      document.title = previousTitle;
    };
  }, [pathname]);

  return null;
}
