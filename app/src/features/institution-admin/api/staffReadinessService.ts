import api from "../../../services/axios";
export type StaffReadinessGap = { code: string; message: string; route: string };
export type StaffReadiness = {
  staffCount: number;
  onboardingPending: number;
  gapCount: number;
  gaps: StaffReadinessGap[];
};
export const staffReadinessService = {
  get: (tenantId: string, institutionId: string) =>
    api.get<StaffReadiness>("/tenants/" + tenantId + "/people-readiness", {
      params: { institutionId },
    }),
};
