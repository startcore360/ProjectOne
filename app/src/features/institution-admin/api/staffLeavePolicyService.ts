import api from "../../../services/axios";

export type StaffLeaveType = {
  leaveTypeId: string;
  institutionId: string;
  leaveCode: string;
  leaveName: string;
  tracksBalance: boolean;
  isLossOfPay: boolean;
  isDefault: boolean;
  status: "ACTIVE" | "RETIRED" | string;
};

export type StaffLeaveTypeCreateInput = {
  leaveCode: string;
  leaveName: string;
  tracksBalance: boolean;
  isLossOfPay: boolean;
};

export type StaffLeavePolicy = {
  policyId: string;
  leaveTypeId: string;
  leaveCode: string;
  leaveName: string;
  staffCategory: "TEACHING" | "NON_TEACHING" | "CONTRACT";
  daysPerYear: number | null;
  daysPerMonth: number | null;
  leaveYearStartMonth: number;
  carryForwardLimit: number;
  encashmentAllowed: boolean;
  canGoNegative: boolean;
  documentRequiredAfterDays: number | null;
  halfDayAllowed: boolean;
  countWeekends: boolean;
  countHolidays: boolean;
  plainLanguagePreview: string;
};

export type StaffLeavePolicyInput = Omit<
  StaffLeavePolicy,
  "policyId" | "leaveCode" | "leaveName" | "plainLanguagePreview"
>;

export type StaffLeaveRule = { countDaysBetween: boolean };

export type CarryForwardPreview = {
  staffCount: number;
  carryForwardDays: number;
  daysForfeited: number;
  sourceLeaveYear: number;
  targetLeaveYear: number;
  message: string;
};

export const staffLeavePolicyService = {
  list: (tenantId: string, institutionId: string) =>
    api.get<StaffLeavePolicy[]>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff-leave-policies`,
    ),
  save: (tenantId: string, institutionId: string, policy: StaffLeavePolicyInput) =>
    api.put<StaffLeavePolicy>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff-leave-policies`,
      policy,
    ),
  listLeaveTypes: (tenantId: string, institutionId: string) =>
    api.get<StaffLeaveType[]>(`/tenants/${tenantId}/institutions/${institutionId}/leave-types`),
  createLeaveType: (tenantId: string, institutionId: string, input: StaffLeaveTypeCreateInput) =>
    api.post<StaffLeaveType>(
      `/tenants/${tenantId}/institutions/${institutionId}/leave-types`,
      input,
    ),
  renameLeaveType: (
    tenantId: string,
    institutionId: string,
    leaveTypeId: string,
    leaveName: string,
  ) =>
    api.put<StaffLeaveType>(
      `/tenants/${tenantId}/institutions/${institutionId}/leave-types/${leaveTypeId}`,
      { leaveName },
    ),
  deactivateLeaveType: (tenantId: string, institutionId: string, leaveTypeId: string) =>
    api.patch<StaffLeaveType>(
      `/tenants/${tenantId}/institutions/${institutionId}/leave-types/${leaveTypeId}/deactivation`,
    ),
  /** UD-53: whether off days between two leave days of one request count as leave. */
  getLeaveRule: (tenantId: string, institutionId: string) =>
    api.get<StaffLeaveRule>(`/tenants/${tenantId}/institutions/${institutionId}/staff-leave-rule`),
  saveLeaveRule: (tenantId: string, institutionId: string, rule: StaffLeaveRule) =>
    api.put<StaffLeaveRule>(`/tenants/${tenantId}/institutions/${institutionId}/staff-leave-rule`, rule),
  previewCarryForward: (tenantId: string, institutionId: string, leaveYear: number) =>
    api.post<CarryForwardPreview>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff-leave-policies/carry-forward-preview`,
      null,
      { params: { leaveYear } },
    ),
  applyCarryForward: (tenantId: string, institutionId: string, leaveYear: number) =>
    api.post<CarryForwardPreview>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff-leave-policies/carry-forward`,
      null,
      { params: { leaveYear } },
    ),
};
