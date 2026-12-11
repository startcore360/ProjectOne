import api from "../../../services/axios";

export type ScopeType = "TENANT" | "INSTITUTION" | "DEPARTMENT";
export type AssignmentStatus = "ACTIVE" | "ENDED";
export type RoleOrigin = "STANDARD" | "CUSTOM";
export type RoleLevel = "TENANT" | "COLLEGE" | "SCHOOL" | "DEPARTMENT" | "GOVERNANCE";
export type RoleDefinitionStatus = "DRAFT" | "ACTIVE" | "INACTIVE" | "RETIRED" | "ARCHIVED";

export type RoleDefinitionItem = {
  // null for a standard role not yet copied into this tenant (it is copied when first assigned).
  roleDefinitionId: string | null;
  tenantId: string;
  roleCode: string;
  roleName: string;
  roleLevel: RoleLevel;
  roleOrigin: RoleOrigin;
  sensitiveRole: boolean;
  status: RoleDefinitionStatus;
};

export type UserRoleAssignmentItem = {
  userRoleAssignmentId: string;
  tenantId: string;
  userAccountId: string;
  roleDefinitionId: string;
  roleCode?: string;
  roleName?: string;
  scopeType: ScopeType;
  institutionId?: string;
  departmentId?: string;
  status: AssignmentStatus;
  effectiveFrom: string;
  effectiveTo?: string;
};

export type AssignRoleRequest = {
  roleDefinitionId?: string;
  roleCode?: string;
  scopeType: ScopeType;
  institutionId?: string;
  departmentId?: string;
  effectiveFrom?: string;
  effectiveTo?: string;
};

export interface StandardRoleDetail {
  roleCode: string;
  roleName: string;
  editable: boolean;
  /** Why it cannot be changed, in plain words. */
  reason: string | null;
  actionCodes: string[];
  editableActionCodes: string[];
  changedFromDefault: boolean;
  holderCount: number;
}

export const roleAssignmentService = {
  async listRoles(tenantId: string): Promise<RoleDefinitionItem[]> {
    const res = await api.get<RoleDefinitionItem[]>(`/api/tenants/${tenantId}/roles`);
    return res.data;
  },

  async listUserRoleAssignments(
    tenantId: string,
    userId: string,
  ): Promise<UserRoleAssignmentItem[]> {
    const res = await api.get<UserRoleAssignmentItem[]>(
      `/api/tenants/${tenantId}/users/${userId}/role-assignments`,
    );
    return res.data;
  },

  async assignRole(
    tenantId: string,
    userId: string,
    request: AssignRoleRequest,
  ): Promise<UserRoleAssignmentItem> {
    const res = await api.post<UserRoleAssignmentItem>(
      `/api/tenants/${tenantId}/users/${userId}/role-assignments`,
      request,
    );
    return res.data;
  },

  async endRoleAssignment(tenantId: string, assignmentId: string): Promise<UserRoleAssignmentItem> {
    const res = await api.post<UserRoleAssignmentItem>(
      `/api/tenants/${tenantId}/role-assignments/${assignmentId}/end`,
    );
    return res.data;
  },

  async createCustomRole(
    tenantId: string,
    request: {
      roleCode: string;
      roleName: string;
      roleLevel: string;
      customScope: string;
      actionCodes?: string[];
    },
  ): Promise<RoleDefinitionItem> {
    const res = await api.post<RoleDefinitionItem>(`/api/tenants/${tenantId}/roles`, request);
    return res.data;
  },

  async getRole(
    tenantId: string,
    roleDefinitionId: string,
  ): Promise<RoleDefinitionItem & { actionCodes: string[] }> {
    const res = await api.get<RoleDefinitionItem & { actionCodes: string[] }>(
      `/api/tenants/${tenantId}/roles/${roleDefinitionId}`,
    );
    return res.data;
  },

  async updateRoleActions(
    tenantId: string,
    roleDefinitionId: string,
    actionCodes: string[],
  ): Promise<RoleDefinitionItem> {
    const res = await api.post<RoleDefinitionItem>(
      `/api/tenants/${tenantId}/roles/${roleDefinitionId}/action-set`,
      { actionCodes },
    );
    return res.data;
  },

  /** A standalone school's own copy of a standard role. */
  async getStandardRole(tenantId: string, roleCode: string): Promise<StandardRoleDetail> {
    const res = await api.get<StandardRoleDetail>(
      `/api/tenants/${tenantId}/standard-roles/${roleCode}`,
    );
    return res.data;
  },

  async updateStandardRole(
    tenantId: string,
    roleCode: string,
    actionCodes: string[],
  ): Promise<StandardRoleDetail> {
    const res = await api.post<StandardRoleDetail>(
      `/api/tenants/${tenantId}/standard-roles/${roleCode}/action-set`,
      { actionCodes },
    );
    return res.data;
  },

  async resetStandardRole(tenantId: string, roleCode: string): Promise<StandardRoleDetail> {
    const res = await api.post<StandardRoleDetail>(
      `/api/tenants/${tenantId}/standard-roles/${roleCode}/reset`,
    );
    return res.data;
  },

  async retireCustomRole(tenantId: string, roleDefinitionId: string): Promise<RoleDefinitionItem> {
    const res = await api.post<RoleDefinitionItem>(
      `/api/tenants/${tenantId}/roles/${roleDefinitionId}/retirement`,
    );
    return res.data;
  },
};
