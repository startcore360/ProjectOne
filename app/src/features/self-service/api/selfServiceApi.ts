import api from "../../../services/axios";
import type { CancelResult } from "../../leave/api/leaveService";
import { notificationsApi, type BellNotification } from "../../notifications/api/notificationsApi";

export type NotificationItem = BellNotification;

export interface LeaveBalanceItem {
  leaveBalanceId: string;
  leaveTypeId: string;
  leaveYear: number;
  creditedDays: number;
  usedDays: number;
  remainingDays: number;
}

export interface StaffLeaveTypeItem {
  leaveTypeId: string;
  institutionId: string;
  leaveCode: string;
  leaveName: string;
  tracksBalance: boolean;
  isLossOfPay: boolean;
}

export interface StaffLeaveDocumentUpload {
  fileId: string;
  originalFilename: string;
  scanStatus: "PENDING" | "CLEAN" | "INFECTED" | "SCAN_FAILED" | string;
  status: string;
}

export interface LeaveRequestCreateInput {
  leaveTypeId: string;
  startDate: string;
  endDate: string;
  unit: "FULL_DAY" | "HALF_DAY";
  halfDayPart?: "FIRST_HALF" | "SECOND_HALF";
  reason: string;
  documentFileId?: string;
}

export interface LeaveRequestItem {
  leaveRequestId: string;
  leaveTypeId: string;
  unit: string;
  startDate: string;
  endDate: string;
  reason: string;
  daysCounted: number;
  /** Days that will not be paid because the balance ran out. Absent on older replies. */
  lossOfPayDays?: number;
  /** UX-05: the approver's remark when the request was rejected. */
  rejectionRemark?: string | null;
  processCode: string;
  status: string;
  createdAt: string;
}

export interface NoticeItem {
  noticeId: string;
  noticeLevel: string;
  noticeKind: string;
  title: string;
  body: string;
  authoredActiveRole: string;
  publishedAt: string | null;
  institutionId?: string | null;
  requiresAcknowledgment?: boolean;
  acknowledged?: boolean;
  /** Who the notice was written for, and the group's name such as "Grade 2 B". */
  audienceKind?: string | null;
  audienceLabel?: string | null;
}

export const selfServiceApi = {
  getNotifications: async (tenantId: string): Promise<NotificationItem[]> => {
    return notificationsApi.list(tenantId);
  },
  markNotificationRead: async (tenantId: string, notificationId: string): Promise<void> => {
    return notificationsApi.markRead(tenantId, notificationId);
  },
  markAllNotificationsRead: async (tenantId: string): Promise<void> => {
    return notificationsApi.markAllRead(tenantId);
  },
  getStaffLeaveTypes: async (tenantId: string): Promise<StaffLeaveTypeItem[]> => {
    const res = await api.get<StaffLeaveTypeItem[]>(`/tenants/${tenantId}/me/leave-types`);
    return Array.isArray(res.data) ? res.data : [];
  },
  submitLeaveRequest: async (tenantId: string, request: LeaveRequestCreateInput): Promise<void> => {
    await api.post(`/tenants/${tenantId}/me/leave-requests`, request);
  },
  /** Before the leave starts. The answer names payroll months that were already prepared with this leave. */
  cancelLeaveRequest: async (tenantId: string, leaveRequestId: string, reason: string): Promise<CancelResult> => {
    const res = await api.post<CancelResult>(`/tenants/${tenantId}/me/leave-requests/${leaveRequestId}/cancel`, { reason });
    return res.data;
  },
  uploadLeaveDocument: async (tenantId: string, institutionId: string, file: File): Promise<StaffLeaveDocumentUpload> => {
    const form = new FormData();
    form.append("file", file);
    form.append("purpose", "LEAVE_DOCUMENT");
    form.append("institutionId", institutionId);
    const response = await api.post<StaffLeaveDocumentUpload>(`/api/tenants/${tenantId}/files`, form);
    return response.data;
  },
  getLeaveBalances: async (tenantId: string): Promise<LeaveBalanceItem[]> => {
    const res = await api.get<LeaveBalanceItem[]>(`/tenants/${tenantId}/me/leave-balances`);
    return Array.isArray(res.data) ? res.data : [];
  },
  getLeaveRequests: async (tenantId: string): Promise<LeaveRequestItem[]> => {
    const res = await api.get<LeaveRequestItem[]>(`/tenants/${tenantId}/me/leave-requests`);
    return Array.isArray(res.data) ? res.data : [];
  },
  acknowledgeNotice: async (tenantId: string, institutionId: string, noticeId: string): Promise<void> => {
    await api.post(`/tenants/${tenantId}/notice-bulletins/${noticeId}/acknowledgment`, null, { params: { institutionId } });
  },
  getNotices: async (tenantId: string): Promise<NoticeItem[]> => {
    const res = await api.get<NoticeItem[]>(`/tenants/${tenantId}/notices`);
    return Array.isArray(res.data) ? res.data : [];
  },
};
