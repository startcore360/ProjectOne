import api from "../../../services/axios";

// Mirrors com.edu360.api.selfservice.DashboardSummaryController.DashboardSummary byte for byte.
// The owner figures are optional: the server leaves out money and the setup guide for roles that
// are not allowed to see them, and leaves out any single figure it could not read.
export type DashboardMoney = {
  collectedThisMonth: number;
  collectedTotal: number;
  pending: number;
  overdue: number;
};

export type DashboardSetupStep = {
  key: string;
  label: string;
  done: boolean;
  path: string;
  hint: string;
};

export type DashboardSummary = {
  activeUsers: number;
  activeSections: number;
  totalStudents?: number | null;
  totalStaff?: number | null;
  money?: DashboardMoney | null;
  setup?: DashboardSetupStep[] | null;
};

export const dashboardService = {
  getSummary: (tenantId: string) => api.get<DashboardSummary>(`/tenants/${tenantId}/dashboard/summary`),
};
