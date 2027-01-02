import api from "../../../services/axios";

/** Mirrors RiskService on the server. */
export type RiskLevel = "NORMAL" | "WARNING" | "CRITICAL";
export type RiskReason = "LOW_ATTENDANCE" | "ABSENT_IN_A_ROW" | "LOW_MARKS" | "MISSED_ASSIGNMENTS";
export type RiskLevelFilter = "AT_RISK" | "CRITICAL" | "WARNING" | "ALL";

export type RiskLimits = {
  warningPercent: number;
  criticalPercent: number;
  absentDays: number;
  missedAssignments: number;
};

type RiskFacts = {
  attendancePercent?: number | null;
  level?: RiskLevel | null;
  reasons: RiskReason[];
  absentDaysInRow?: number | null;
  lowMarkSubjects?: string | null;
  missedAssignments?: number | null;
};

export type RiskRow = RiskFacts & {
  enrollmentId: string;
  studentName: string;
  studentCode: string;
  rollNumber: string | null;
  className: string;
  academicRisk: boolean;
  remarkCount: number;
};

export type RiskRemark = {
  id: string;
  remark: string;
  /** Staff only: the family never gets a remark that is not shared. */
  sharedWithFamily?: boolean;
  createdAt: string;
  author: string | null;
};

export type RiskList = {
  items: RiskRow[];
  page: number;
  size: number;
  total: number;
  counts: { all: number; atRisk: number; critical: number; warning: number };
  limits: RiskLimits;
  canAddRemark: boolean;
};

export type RiskStudent = RiskRow & { remarks: RiskRemark[]; canAddRemark: boolean };
export type RiskClass = { sectionId: string; className: string };
/** ready is false until the student's record has been checked for the first time. */
export type FamilyRisk = RiskFacts & { ready: boolean; expectedPercent?: number; remarks: RiskRemark[] };

export const RISK_PAGE_SIZE = 25;
const base = (tenantId: string) => `/api/tenants/${tenantId}/risk`;

export const riskApi = {
  list: (
    tenantId: string,
    institutionId: string,
    filters: { level: RiskLevelFilter; sectionId: string; reason: string; page: number },
  ) =>
    api
      .get<RiskList>(`${base(tenantId)}/students`, {
        params: {
          institutionId,
          level: filters.level,
          sectionId: filters.sectionId || undefined,
          reason: filters.reason || undefined,
          page: filters.page,
          size: RISK_PAGE_SIZE,
        },
      })
      .then((r) => r.data),
  classes: (tenantId: string, institutionId: string) =>
    api.get<RiskClass[]>(`${base(tenantId)}/classes`, { params: { institutionId } }).then((r) => r.data),
  student: (tenantId: string, institutionId: string, enrollmentId: string) =>
    api
      .get<RiskStudent>(`${base(tenantId)}/students/${enrollmentId}`, { params: { institutionId } })
      .then((r) => r.data),
  addRemark: (
    tenantId: string,
    institutionId: string,
    enrollmentId: string,
    body: { remark: string; shareWithFamily: boolean },
  ) =>
    api
      .post<RiskStudent>(`${base(tenantId)}/students/${enrollmentId}/remarks`, body, { params: { institutionId } })
      .then((r) => r.data),
  limits: (tenantId: string, institutionId: string) =>
    api.get<RiskLimits>(`${base(tenantId)}/limits`, { params: { institutionId } }).then((r) => r.data),
  saveLimits: (tenantId: string, institutionId: string, limits: RiskLimits) =>
    api.put<RiskLimits>(`${base(tenantId)}/limits`, limits, { params: { institutionId } }).then((r) => r.data),
  family: (endpoint: string) => api.get<FamilyRisk>(endpoint).then((r) => r.data),
};
