import api from "../../../services/axios";

export type LeaveUnit = "FULL_DAY" | "HALF_DAY";
export type StudentLeaveStatus = "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED";

/** A student the signed-in person may apply for: a student gets themself, a parent their children. */
export interface LeaveApplicant {
  studentId: string;
  enrollmentId: string;
  studentName: string;
  sectionLabel: string;
  institutionId: string;
  institutionType: "COLLEGE" | "SCHOOL";
}

export interface StudentLeave {
  leaveRequestId: string;
  studentId: string;
  studentName: string;
  sectionLabel: string;
  fromDate: string;
  toDate: string;
  unit: LeaveUnit;
  days: number;
  reason: string;
  status: StudentLeaveStatus;
  currentStepLabel: string | null;
  decisionRemark: string | null;
  createdAt: string;
}

export interface StudentLeaveRequest {
  enrollmentId: string;
  fromDate: string;
  toDate: string;
  unit: LeaveUnit;
  reason: string;
  documentFileId?: string;
}

const base = (tenantId: string) => `/api/tenants/${tenantId}/student-leave`;

export const studentLeaveService = {
  applicants: async (tenantId: string) => (await api.get<LeaveApplicant[]>(`${base(tenantId)}/applicants`)).data,
  mine: async (tenantId: string) => (await api.get<StudentLeave[]>(`${base(tenantId)}/mine`)).data,
  apply: async (tenantId: string, body: StudentLeaveRequest) =>
    (await api.post<StudentLeave>(base(tenantId), body)).data,
  cancel: async (tenantId: string, leaveRequestId: string, reason: string) =>
    (await api.post<StudentLeave>(`${base(tenantId)}/${leaveRequestId}/cancel`, { reason })).data,
};
