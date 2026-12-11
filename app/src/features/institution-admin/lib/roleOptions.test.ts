import { describe, expect, it } from "vitest";
import type { RoleDefinitionItem } from "../api/roleAssignmentService";
import { customRoleCodeFor, selectableRoles } from "./roleOptions";

const role = (
  roleCode: string,
  roleName: string,
  roleLevel: RoleDefinitionItem["roleLevel"],
  status: RoleDefinitionItem["status"] = "ACTIVE",
) =>
  ({
    roleDefinitionId: null,
    tenantId: "t",
    roleCode,
    roleName,
    roleLevel,
    roleOrigin: "STANDARD",
    sensitiveRole: false,
    status,
  }) as RoleDefinitionItem;

const ALL = [
  role("SCHOOL_PRINCIPAL", "School Principal", "SCHOOL"),
  role("CLASS_TEACHER", "Class Teacher", "SCHOOL"),
  role("STUDENT_SCHOOL", "Student (School)", "SCHOOL"),
  role("PARENT_SCHOOL", "Parent (School)", "SCHOOL"),
  role("PRINCIPAL_COLLEGE", "Principal (College)", "COLLEGE"),
  role("HEAD_OF_DEPARTMENT", "Head of Department", "COLLEGE"),
  role("OLD_ROLE", "Retired Role", "SCHOOL", "RETIRED"),
];

describe("selectableRoles", () => {
  it("shows a school only school roles, by name, in alphabetical order, without students or parents", () => {
    expect(selectableRoles(ALL, "STANDALONE_SCHOOL").map((r) => r.roleName)).toEqual([
      "Class Teacher",
      "School Principal",
    ]);
  });

  it("shows a college only college roles", () => {
    expect(selectableRoles(ALL, "STANDALONE_COLLEGE").map((r) => r.roleName)).toEqual([
      "Head of Department",
      "Principal (College)",
    ]);
  });

  it("shows a university group every active staff role", () => {
    expect(selectableRoles(ALL, "UNIVERSITY_GROUP").map((r) => r.roleCode)).toEqual([
      "CLASS_TEACHER",
      "HEAD_OF_DEPARTMENT",
      "PRINCIPAL_COLLEGE",
      "SCHOOL_PRINCIPAL",
    ]);
  });

  it("never offers a role that is not active", () => {
    expect(selectableRoles(ALL, null).some((r) => r.roleCode === "OLD_ROLE")).toBe(false);
  });
});

describe("customRoleCodeFor", () => {
  it("makes a valid code from the role's name, so nobody has to invent one", () => {
    expect(customRoleCodeFor("Lab Coordinator")).toBe("CUSTOM_LAB_COORDINATOR");
    expect(customRoleCodeFor("  Exam cell (Phase 2)  ")).toBe("CUSTOM_EXAM_CELL_PHASE_2");
    expect(customRoleCodeFor("Lab Coordinator")).toMatch(/^[A-Z][A-Z0-9_]{2,59}$/);
  });

  it("gives nothing for an empty or symbol-only name, and never exceeds 60 characters", () => {
    expect(customRoleCodeFor("")).toBe("");
    expect(customRoleCodeFor("!!!")).toBe("");
    expect(customRoleCodeFor("x".repeat(100)).length).toBeLessThanOrEqual(60);
  });
});

describe("selectableRoles with learners", () => {
  it("can include student and parent roles for notices", () => {
    const r = (roleCode: string, roleName: string) =>
      ({ roleCode, roleName, roleLevel: "SCHOOL", status: "ACTIVE" }) as RoleDefinitionItem;
    const names = selectableRoles(
      [r("STUDENT_SCHOOL", "Student (School)"), r("CLASS_TEACHER", "Class Teacher")],
      "STANDALONE_SCHOOL",
      { includeLearners: true },
    ).map((x) => x.roleName);
    expect(names).toEqual(["Class Teacher", "Student (School)"]);
  });
});
