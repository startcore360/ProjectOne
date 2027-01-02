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

  it("sends parents and students to their own notice and homework pages", () => {
    const at = (entityType: string, userType: string) =>
      routeForNotification({ entityType, entityId: "x1" }, { userType, canAny: none });
    for (const userType of ["STUDENT", "GUARDIAN"])
      expect(at("NOTICE_BULLETIN", userType)).toBe("/self-service?tab=notices");
    expect(at("ASSIGNMENT", "STUDENT")).toBe("/student/portal?view=homework");
    expect(at("ASSIGNMENT", "GUARDIAN")).toBe("/guardian/portal?view=homework");
    expect(at("RISK_FLAG", "STUDENT")).toBe("/student/portal?view=support");
    expect(at("RISK_FLAG", "GUARDIAN")).toBe("/guardian/portal?view=support");
    expect(routeForNotification({ entityType: "RISK_FLAG" }, { userType: "STAFF" })).toBe("/academic/risk");
    expect(routeForNotification({ entityType: "ASSIGNMENT" }, { userType: "STAFF", canAny: all })).toBe("/academic/assignments");
    expect(at("ASSIGNMENT", "STAFF")).toBe(ALL_NOTIFICATIONS_PATH);
  });

  it("opens leave messages where the reader can act on them", () => {
    const at = (entityType: string, canAny = all) => routeForNotification({ entityType, entityId: "l1" }, { canAny });
    expect(at("LEAVE_REQUEST", none)).toBe("/self-service?tab=leaves");
    expect(at("STUDENT_LEAVE_REQUEST")).toBe("/self-service/leave-requests");
    expect(at("APPROVED_LEAVE")).toBe("/approvals?tab=leave");
    expect(at("UNPAID_LEAVE")).toBe("/admin/unpaid-leave");
    for (const type of ["STUDENT_LEAVE_REQUEST", "APPROVED_LEAVE", "UNPAID_LEAVE"]) expect(at(type, none)).toBe(ALL_NOTIFICATIONS_PATH);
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
