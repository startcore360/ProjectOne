import api from "../../../services/axios";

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

export type StaffLeavePolicyInput = Omit<StaffLeavePolicy, "policyId" | "leaveCode" | "leaveName" | "plainLanguagePreview">;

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
    api.get<StaffLeavePolicy[]>(`/tenants/${tenantId}/institutions/${institutionId}/staff-leave-policies`),
  save: (tenantId: string, institutionId: string, policy: StaffLeavePolicyInput) =>
    api.put<StaffLeavePolicy>(`/tenants/${tenantId}/institutions/${institutionId}/staff-leave-policies`, policy),
  previewCarryForward: (tenantId: string, institutionId: string, leaveYear: number) =>
    api.post<CarryForwardPreview>(`/tenants/${tenantId}/institutions/${institutionId}/staff-leave-policies/carry-forward-preview`, null, { params: { leaveYear } }),
  applyCarryForward: (tenantId: string, institutionId: string, leaveYear: number) =>
    api.post<CarryForwardPreview>(`/tenants/${tenantId}/institutions/${institutionId}/staff-leave-policies/carry-forward`, null, { params: { leaveYear } }),
};
