import { describe, expect, it } from "vitest";
import { guardianNavigation, studentNavigation, tenantNavigation } from "../layout/navigationConfig";
import { TENANT_ROUTE_ACTIONS } from "./tenantRouteActions";

describe("tenant route action coverage", () => {
  it("allows HR roles with read or manage grants to open staff records", () => {
    expect(TENANT_ROUTE_ACTIONS.staffRecords).toContain("STAFF_RECORD_VIEW");
    expect(TENANT_ROUTE_ACTIONS.staffRecords).toContain("STAFF_RECORD_MANAGE");
  });

  it("keeps institution, role and academic structure route gates action-backed", () => {
    expect(TENANT_ROUTE_ACTIONS.institutions).toContain("INSTITUTION_CREATE_DRAFT");
    expect(TENANT_ROUTE_ACTIONS.roles).toContain("ROLE_ASSIGN");
    expect(TENANT_ROUTE_ACTIONS.academicStructure).toContain("STRUCTURE_MANAGE");
  });

  it("keeps operational assignment and governance route gates distinct", () => {
    expect(TENANT_ROUTE_ACTIONS.hodAssignment).toEqual(["HOD_ASSIGN"]);
    expect(TENANT_ROUTE_ACTIONS.mentorAssignment).toEqual(["MENTOR_ASSIGN"]);
    expect(TENANT_ROUTE_ACTIONS.classTeacherAssignment).toEqual(["CLASS_TEACHER_ASSIGN"]);
    expect(TENANT_ROUTE_ACTIONS.academicGovernance).toContain("PROMOTION_RUN");
  });

  it("shows scholarships to the Accountant, the approvers and the fee viewers, and not to families", () => {
    for (const level of ["school", "college", "university"] as const) {
      expect(tenantNavigation(level).find((item) => item.to === "/finance/scholarships")?.anyOf)
        .toEqual(["SCHOLARSHIP_MANAGE", "SCHOLARSHIP_LIST_APPROVE", "LEDGER_VIEW"]);
    }
    for (const links of [studentNavigation, guardianNavigation]) {
      expect(links.map((item) => item.to)).not.toContain("/finance/scholarships");
    }
    expect(TENANT_ROUTE_ACTIONS.approvalsInbox).toContain("SCHOLARSHIP_LIST_APPROVE");
  });

  it("shows study material and syllabus only to the roles that may see them, and only in the staff menu", () => {
    for (const level of ["school", "college", "university"] as const) {
      const links = tenantNavigation(level);
      expect(links.find((item) => item.to === "/academic/study-material")?.anyOf).toEqual(["STUDY_MATERIAL_VIEW", "STUDY_MATERIAL_UPLOAD"]);
      expect(links.find((item) => item.to === "/academic/syllabus")?.anyOf).toEqual(["SYLLABUS_VIEW", "SYLLABUS_MANAGE"]);
    }
    for (const links of [studentNavigation, guardianNavigation]) {
      expect(links.map((item) => item.to)).not.toContain("/academic/study-material");
      expect(links.map((item) => item.to)).not.toContain("/academic/syllabus");
    }
  });

  it("shows students at risk and the risk limits by their own action, and the family page to families only", () => {
    for (const level of ["school", "college", "university"] as const) {
      const links = tenantNavigation(level);
      expect(links.find((item) => item.to === "/academic/risk")?.anyOf).toEqual(["RISK_LIST_VIEW"]);
      expect(links.find((item) => item.to === "/admin/setup/risk-limits")?.anyOf).toEqual(["RISK_THRESHOLDS_SET"]);
    }
    expect(studentNavigation.find((item) => item.to === "/student/portal?view=support")?.anyOf).toEqual(["RISK_VIEW_OWN"]);
    expect(guardianNavigation.find((item) => item.to === "/guardian/portal?view=support")?.anyOf).toEqual(["RISK_VIEW_OWN"]);
  });

  it("lets view-only roles open Exams, with one menu entry, and keeps results analysis to staff", () => {
    expect(TENANT_ROUTE_ACTIONS.exams).toContain("EXAM_VIEW");
    for (const level of ["school", "college", "university"] as const) {
      const links = tenantNavigation(level);
      expect(links.filter((item) => item.to === "/academic/exams")).toHaveLength(1);
      expect(links.find((item) => item.to === "/academic/results/analysis")?.anyOf).toEqual(["RESULT_VIEW"]);
    }
    for (const links of [studentNavigation, guardianNavigation]) {
      expect(links.map((item) => item.to)).not.toContain("/academic/results/analysis");
    }
  });

  it("keeps whole-school Reports to leadership: the own-scope reports right teachers hold does not open it (BUG-03)", () => {
    expect(TENANT_ROUTE_ACTIONS.reports).toEqual(["USAGE_ANALYTICS_VIEW"]);
    const link = tenantNavigation("school").find((item) => item.to === "/executive-dashboard");
    expect(link?.anyOf).toEqual(["USAGE_ANALYTICS_VIEW"]);
  });

  it("opens the fee account and receipts to families and accounts staff, and discounts only to those who ask or approve", () => {
    const links = tenantNavigation("school");
    expect(links.find((item) => item.to === "/finance/accounts")?.anyOf).toEqual(["LEDGER_VIEW", "FEE_VIEW_OWN"]);
    expect(links.find((item) => item.to === "/finance/receipts")?.anyOf).toContain("RECEIPT_DOWNLOAD");
    expect(links.find((item) => item.to === "/finance/discounts")?.anyOf).toEqual(["CONCESSION_REQUEST", "CONCESSION_APPROVE"]);
    for (const family of [studentNavigation, guardianNavigation]) {
      expect(family.find((item) => item.to === "/finance/accounts")?.anyOf).toEqual(["FEE_VIEW_OWN"]);
      expect(family.find((item) => item.to === "/finance/receipts")?.anyOf).toEqual(["FEE_VIEW_OWN"]);
      expect(family.map((item) => item.to)).not.toContain("/finance/discounts");
    }
  });
});
