import api from "../../../services/axios";

/** Approved staff leave with unpaid days that HR has not confirmed yet (UD-52). */
export interface UnpaidLeave {
  leaveRequestId: string;
  staffName: string;
  staffCode: string | null;
  institutionName: string;
  leaveTypeName: string;
  startDate: string;
  endDate: string;
  days: number;
  unpaidDays: number;
  approvedAt: string | null;
  /** False: this person may see the row but not confirm it (their own leave, or HR confirms it). */
  canConfirm: boolean;
}

/** Approved leave the signed-in person gave the last approval for, and may still cancel. */
export interface ApprovedLeave {
  leaveRequestId: string;
  kind: "STAFF" | "STUDENT";
  personName: string;
  leaveTypeName: string;
  startDate: string;
  endDate: string;
  unit: string;
  days: number;
}

export interface StudentLeaveRow {
  leaveRequestId: string;
  studentName: string;
  studentCode: string | null;
  sectionLabel: string | null;
  institutionName: string;
  fromDate: string;
  toDate: string;
  unit: string;
  days: number;
  status: string;
  /** Only the approver and the College or School Admin get the reason and the medical paper (UD-54). */
  detailsVisible: boolean;
  reason: string | null;
  documentFileId: string | null;
}

export interface StudentLeavePageResult {
  items: StudentLeaveRow[];
  totalCount: number;
  page: number;
  pageSize: number;
}

export interface StudentLeaveFilter {
  institutionId?: string;
  status?: string;
  from?: string;
  to?: string;
  search?: string;
  page: number;
  pageSize: number;
}

export interface CancelResult {
  /** Months, such as "December 2026", whose payroll was already prepared with this leave in it. */
  payrollMonthsToCheck: string[];
}

const base = (tenantId: string) => `/api/tenants/${tenantId}`;
const used = <T,>(value: T | undefined | null | "") => value || undefined;

const EXTENSION: Record<string, string> = { "application/pdf": ".pdf", "image/jpeg": ".jpg", "image/png": ".png" };

export const leaveService = {
  unpaidToConfirm: async (tenantId: string, institutionId?: string) =>
    (await api.get<UnpaidLeave[]>(`${base(tenantId)}/staff-leave/unpaid-to-confirm`, { params: { institutionId: used(institutionId) } })).data,
  confirmUnpaid: async (tenantId: string, leaveRequestId: string) => {
    await api.post(`${base(tenantId)}/staff-leave/requests/${leaveRequestId}/confirm-loss-of-pay`);
  },
  approvedByMe: async (tenantId: string) =>
    (await api.get<ApprovedLeave[]>(`${base(tenantId)}/staff-leave/approved-by-me`)).data,
  cancelApproved: async (tenantId: string, leaveRequestId: string, reason: string) =>
    (await api.post<CancelResult>(`${base(tenantId)}/staff-leave/requests/${leaveRequestId}/cancel-final`, { reason })).data,
  studentLeave: async (tenantId: string, filter: StudentLeaveFilter) =>
    (await api.get<StudentLeavePageResult>(`${base(tenantId)}/student-leave`, {
      params: {
        institutionId: used(filter.institutionId), status: used(filter.status), from: used(filter.from), to: used(filter.to),
        search: used(filter.search?.trim()), page: filter.page, pageSize: filter.pageSize,
      },
    })).data,
  /** Saves the medical paper. The request carries the sign-in token, which a plain link would not. */
  downloadPaper: async (tenantId: string, fileId: string, name: string) => {
    const { data } = await api.get<Blob>(`${base(tenantId)}/files/${fileId}/download`, { responseType: "blob" });
    const url = URL.createObjectURL(data);
    const link = document.createElement("a");
    link.href = url;
    link.download = name + (EXTENSION[data.type] ?? "");
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
  },
};
