import type { RoleDefinitionItem } from "../api/roleAssignmentService";

// A standalone school or college only has roles of its own level; a university group can use all of them.
const LEVELS_BY_TENANT: Record<string, ReadonlyArray<RoleDefinitionItem["roleLevel"]>> = {
  STANDALONE_SCHOOL: ["SCHOOL"],
  STANDALONE_COLLEGE: ["COLLEGE"],
};

/** Roles a person can be given by name, filtered to this tenant's level and without student / parent accounts. */
export function selectableRoles(
  roles: readonly RoleDefinitionItem[],
  tenantType: string | null,
  options: { includeLearners?: boolean } = {},
): RoleDefinitionItem[] {
  const levels = tenantType ? LEVELS_BY_TENANT[tenantType] : undefined;
  return roles
    .filter((role) => role.status === "ACTIVE")
    .filter((role) => !levels || levels.includes(role.roleLevel))
    .filter((role) => options.includeLearners || !/^(STUDENT|PARENT)(_|$)/.test(role.roleCode))
    .sort((a, b) => a.roleName.localeCompare(b.roleName));
}

/** "Lab Coordinator" -> "CUSTOM_LAB_COORDINATOR". The code is made from the name so nobody has to invent one. */
export function customRoleCodeFor(name: string): string {
  const slug = name
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, "_")
    .replace(/^_+|_+$/g, "");
  return slug ? `CUSTOM_${slug}`.slice(0, 60) : "";
}
