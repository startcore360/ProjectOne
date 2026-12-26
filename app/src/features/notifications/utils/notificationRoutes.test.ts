import { describe, expect, it } from "vitest";
import { ALL_NOTIFICATIONS_PATH, routeForNotification } from "./notificationRoutes";

const all = () => true;
const none = () => false;

describe("routeForNotification", () => {
  it("opens the exact approval, notice and grievance", () => {
    expect(routeForNotification({ entityType: "APPROVAL_REQUEST", entityId: "r1", triggerCode: "APPROVAL_WAITING" }, { canAny: all })).toBe("/approvals?request=r1");
    expect(routeForNotification({ entityType: "NOTICE_BULLETIN", entityId: "n1" }, { canAny: all })).toBe("/notices?notice=n1");
    expect(routeForNotification({ entityType: "GRIEVANCE_CASE", entityId: "c1" }, { canAny: all })).toBe("/governance?tab=grievances&case=c1");
  });

  it("opens My requests for the person whose request was decided", () => {
    for (const triggerCode of ["APPROVAL_APPROVED", "APPROVAL_REJECTED"])
      expect(routeForNotification({ entityType: "APPROVAL_REQUEST", entityId: "r1", triggerCode }, { canAny: all })).toBe("/approvals?view=mine&request=r1");
  });

  it("depends on who is reading", () => {
    expect(routeForNotification({ entityType: "STUDENT_INSTALLMENT" }, { userType: "STUDENT", canAny: all })).toBe("/student/payments");
    expect(routeForNotification({ entityType: "STUDENT_INSTALLMENT" }, { userType: "STAFF", canAny: all })).toBe("/finance/invoices");
    expect(routeForNotification({ entityType: "RESULT_PUBLICATION" }, { userType: "GUARDIAN", canAny: none })).toBe("/guardian/portal");
  });

  it("goes to the person's own notifications when they may not open the page or it has none", () => {
    expect(routeForNotification({ entityType: "APPROVAL_REQUEST", entityId: "r1" }, { canAny: none })).toBe(ALL_NOTIFICATIONS_PATH);
    expect(routeForNotification({ entityType: "SOMETHING_NEW" }, { canAny: all })).toBe(ALL_NOTIFICATIONS_PATH);
    expect(routeForNotification({}, { canAny: all })).toBe(ALL_NOTIFICATIONS_PATH);
  });

  it("links to the page itself while access is not known yet", () => {
    expect(routeForNotification({ entityType: "NOTICE_BULLETIN" })).toBe("/notices");
  });
});
