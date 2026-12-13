import type { TopUserListItem } from "../../../user-management/api/userManagementService";

const ROLE_TEXT: Record<string, string> = {
  MANAGEMENT: "Management",
  DATA_PROTECTION_CONTACT: "Data protection contact",
  VICE_CHANCELLOR: "Vice Chancellor",
  GOVERNING_BODY_APPROVER: "Governing body approver",
};

/** The role as shown on the Governance tab and in its export. */
export function governanceRoleLabel(person: TopUserListItem): string {
  return ROLE_TEXT[person.roleCode] ?? person.roleName ?? person.roleCode;
}

/** The account status as shown on the Governance tab and in its export. */
export function governanceStatusLabel(person: TopUserListItem): string {
  if (person.status === "PENDING_ACTIVATION") return "Not signed in yet";
  return person.status === "ACTIVE" ? "Active" : "Deactivated";
}
