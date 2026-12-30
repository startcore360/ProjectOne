import { TENANT_ROUTE_ACTIONS as A } from "../../../routes/tenantRouteActions";

/** What a notification is about (D4: entity_type and entity_id are its deep link). */
export type NotificationTarget = {
  triggerCode?: string | null;
  entityType?: string | null;
  entityId?: string | null;
};

export type NotificationReader = {
  userType?: string | null;
  /** Can this person open a page that needs one of these actions? Leave out while access is still unknown. */
  canAny?: (actions: readonly string[]) => boolean;
};

/** Every tenant user can open this, so it is where a notification without its own page leads. */
export const ALL_NOTIFICATIONS_PATH = "/self-service?tab=notifications";

const RESULT_ACTIONS = ["RESULT_VIEW", "RESULT_PUBLISH", "RESULT_WITHDRAW"];

function withItem(path: string, name: string, id: string | null | undefined): string {
  if (!id) return path;
  return `${path}${path.includes("?") ? "&" : "?"}${name}=${encodeURIComponent(id)}`;
}

/**
 * The page a tenant notification opens. It opens the exact item where the page supports that. A person who may not
 * open the page goes to their own notifications instead of a "no access" page. This is for convenience only: every
 * page and the server still check access.
 */
export function routeForNotification(target: NotificationTarget, reader: NotificationReader = {}): string {
  const student = reader.userType === "STUDENT";
  const guardian = reader.userType === "GUARDIAN";
  const gated = (actions: readonly string[], path: string) =>
    !reader.canAny || reader.canAny(actions) ? path : ALL_NOTIFICATIONS_PATH;

  switch (target.entityType) {
    case "APPROVAL_REQUEST": {
      // An approved or rejected message goes to the person who asked, so it opens their own requests.
      const mine = target.triggerCode === "APPROVAL_APPROVED" || target.triggerCode === "APPROVAL_REJECTED";
      return gated(A.approvalsInbox, withItem(mine ? "/approvals?view=mine" : "/approvals", "request", target.entityId));
    }
    case "LEAVE_REQUEST":
      return "/self-service?tab=leaves";
    case "STUDENT_LEAVE_REQUEST":
      return gated(["STUDENT_LEAVE_APPLY"], "/self-service/leave-requests");
    case "APPROVED_LEAVE":
      return gated(A.approvedLeave, "/approvals?tab=leave");
    case "UNPAID_LEAVE":
      return gated(A.unpaidLeave, "/admin/unpaid-leave");
    case "NOTICE_BULLETIN":
      // Parents and students read notices under Self-service, not on the staff Notices page.
      if (student || guardian) return "/self-service?tab=notices";
      return gated(A.notices, withItem("/notices", "notice", target.entityId));
    case "ASSIGNMENT":
      if (student) return "/student/portal?view=homework";
      if (guardian) return "/guardian/portal?view=homework";
      return gated(A.assignments, "/academic/assignments");
    case "RISK_FLAG":
      if (student) return "/student/portal?view=support";
      if (guardian) return "/guardian/portal?view=support";
      return gated(A.studentsAtRisk, "/academic/risk");
    case "RESULT_PUBLICATION":
      return student ? "/student/portal" : guardian ? "/guardian/portal" : gated(RESULT_ACTIONS, "/academic/results");
    case "STUDENT_INSTALLMENT":
      if (student || guardian) return gated(A.feePayments, student ? "/student/payments" : "/guardian/payments");
      return gated(A.feeInvoices, "/finance/invoices");
    case "PAYMENT":
      return gated(A.feePayments, student ? "/student/payments" : guardian ? "/guardian/payments" : "/finance/payments");
    case "GRIEVANCE_CASE":
      return gated(A.confidentialGrievances, withItem("/governance?tab=grievances", "case", target.entityId));
    case "ADMISSION_APPLICATION":
      return gated(A.applicationScrutiny, "/admissions/scrutiny");
    case "GRADING_SCHEME_VERSION":
      return gated(A.academicGovernance, "/admin/setup/academic-governance");
    case "USER_ACCOUNT":
      return "/profile";
    case "SUPPORT_TICKET":
    case "INVOICE":
      return gated(A.support, "/support");
    default:
      return ALL_NOTIFICATIONS_PATH;
  }
}
