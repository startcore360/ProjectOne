import axios from "axios";
import { roleDashboardByCode } from "../../features/role-previews/roleDashboardCatalog";

/** True when the server says this signed-in account has no staff profile (HTTP 404). */
export function isNoStaffProfileError(error: unknown): boolean {
  return axios.isAxiosError(error) && error.response?.status === 404;
}

/** School roles get school wording ("school Admin"); other roles get "institution". */
export function isSchoolRoleCode(roleCode?: string | null): boolean {
  return roleDashboardByCode(roleCode ?? undefined)?.level === "School";
}
