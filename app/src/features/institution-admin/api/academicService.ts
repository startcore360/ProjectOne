import api from "../../../services/axios";

export interface ProgramRuleSetItem {
  programRuleSetId: string;
  institutionId: string | null;
  programId: string | null;
  versionNo: number;
  rules: string;
  effectiveFrom: string;
  status: string;
  createdAt: string;
}

export interface GradingSchemeItem {
  gradingSchemeVersionId: string;
  institutionId: string | null;
  schemeName: string;
  versionNo: number;
  status: string;
  effectiveFrom: string;
  createdAt: string;
  /** Retest 22 Dec: the grade bands of this version, highest first. */
  bands?: GradeBandInput[];
}

export interface GradeBandInput {
  label: string;
  lowerPercent: number;
  gradePoints: number;
  pass: boolean;
}

export interface SubjectAllocationItem {
  subjectAllocationId: string;
  institutionId: string;
  courseOfferingId: string;
  sectionId: string | null;
  subjectGroupId: string | null;
  staffAssignmentId: string;
  status: string;
  createdAt: string;
}

/** The teacher on one active allocation. teacherActive is false once they have left or their post has ended. */
export interface CoverageTeacher {
  subjectAllocationId: string;
  staffAssignmentId: string;
  fullName: string | null;
  staffCode: string | null;
  teacherActive: boolean;
}

/** One subject in one class section, with its teacher(s) or none. Mirrors SubjectAllocationCoverageResponse.Row. */
export interface CoverageRow {
  classId: string;
  className: string;
  sectionId: string;
  sectionName: string;
  courseOfferingId: string;
  subjectId: string;
  subjectCode: string;
  subjectName: string;
  assigned: boolean;
  teachers: CoverageTeacher[];
}

export interface CoverageOtherAllocation {
  subjectAllocationId: string;
  courseOfferingId: string;
  subjectCode: string | null;
  subjectName: string | null;
  className: string | null;
  sectionId: string | null;
  sectionName: string | null;
  subjectGroupId: string | null;
  teacher: CoverageTeacher;
}

export interface SubjectAllocationCoverage {
  academicSessionId: string | null;
  sessionLabel: string | null;
  slotsNeeded: number;
  slotsFilled: number;
  rows: CoverageRow[];
  otherAllocations: CoverageOtherAllocation[];
}

export interface PromotionRunItem {
  promotionRunId: string;
  institutionId: string;
  fromSessionId: string;
  toSessionId: string;
  status: string;
  approvalRequestId: string | null;
  executedAt: string | null;
  createdAt: string;
}

export interface PromotionStudentDecision {
  promotionRunItemId: string;
  enrollmentId: string;
  studentProfileId: string | null;
  studentName: string | null;
  studentCode: string | null;
  decision: "PROMOTE" | "DETAIN" | "LEFT_OUT" | "GRADUATE";
  resultPercentage: number | null;
  reason: string;
  targetSectionId: string | null;
  overridden: boolean;
  executionStatus: string;
  executionMessage: string | null;
}
export interface PromotionPreview {
  promotionRunId: string;
  sections: {
    sourceSectionId: string;
    sectionName: string;
    students: PromotionStudentDecision[];
    promotedCount: number;
    detainedCount: number;
    heldBackCount: number;
    graduatingCount: number;
  }[];
  promotedCount: number;
  detainedCount: number;
  heldBackCount: number;
  graduatingCount: number;
}
export interface PromotionExecutionResult extends PromotionRunItem {
  undoUntil: string | null;
  executionSummary: Record<string, number> | null;
  message: string | null;
}

export interface StudentStatusItem {
  studentProfileId: string;
  institutionId: string | null;
  studentCode: string;
  status: string;
  statusReason: string | null;
  statusChangedAt: string | null;
}

export const academicService = {
  // Program rules
  listProgramRules: async (tenantId: string): Promise<ProgramRuleSetItem[]> => {
    const res = await api.get<ProgramRuleSetItem[]>(`/v1/tenants/${tenantId}/program-rule-sets`);
    return res.data;
  },
  createProgramRules: async (
    tenantId: string,
    req: { institutionId?: string; programId?: string; rules: string; effectiveFrom: string },
  ): Promise<ProgramRuleSetItem> => {
    const res = await api.post<ProgramRuleSetItem>(
      `/v1/tenants/${tenantId}/program-rule-sets`,
      req,
    );
    return res.data;
  },

  // Grading schemes
  listGradingSchemes: async (
    tenantId: string,
    institutionId?: string,
  ): Promise<GradingSchemeItem[]> => {
    const params = institutionId ? `?institutionId=${institutionId}` : "";
    const res = await api.get<GradingSchemeItem[]>(
      `/v1/tenants/${tenantId}/grading-schemes${params}`,
    );
    return res.data;
  },
  createGradingScheme: async (
    tenantId: string,
    req: { institutionId?: string; schemeName: string; effectiveFrom: string; bands?: GradeBandInput[] },
  ): Promise<GradingSchemeItem> => {
    const res = await api.post<GradingSchemeItem>(`/v1/tenants/${tenantId}/grading-schemes`, req);
    return res.data;
  },
  activateGradingScheme: async (tenantId: string, id: string): Promise<GradingSchemeItem> => {
    const res = await api.post<GradingSchemeItem>(`/v1/tenants/${tenantId}/grading-schemes/${id}/activation`);
    return res.data;
  },

  // Subject allocations
  listSubjectAllocations: async (
    tenantId: string,
    institutionId?: string,
  ): Promise<SubjectAllocationItem[]> => {
    const params = institutionId ? `?institutionId=${institutionId}` : "";
    const res = await api.get<SubjectAllocationItem[]>(
      `/v1/tenants/${tenantId}/subject-allocations${params}`,
    );
    return res.data;
  },
  /**
   * Take a teacher off a subject. The allocation is ENDED, not deleted: past attendance, marks and the
   * timetable keep pointing at it, and the change stays in the history.
   */
  endSubjectAllocation: async (tenantId: string, subjectAllocationId: string): Promise<void> => {
    await api.post(`/v1/tenants/${tenantId}/subject-allocations/${subjectAllocationId}/end`);
  },
  /** Every class section x subject with its teacher, or none, for one institution's current year. */
  getSubjectAllocationCoverage: async (
    tenantId: string,
    institutionId: string,
  ): Promise<SubjectAllocationCoverage> => {
    const res = await api.get<SubjectAllocationCoverage>(
      `/v1/tenants/${tenantId}/subject-allocations/coverage`,
      { params: { institutionId } },
    );
    return res.data;
  },
  allocateSubject: async (
    tenantId: string,
    req: {
      institutionId: string;
      courseOfferingId: string;
      sectionId?: string;
      subjectGroupId?: string;
      staffAssignmentId: string;
    },
  ): Promise<SubjectAllocationItem> => {
    const res = await api.post<SubjectAllocationItem>(
      `/v1/tenants/${tenantId}/subject-allocations`,
      req,
    );
    return res.data;
  },

  // Promotion runs
  listPromotionRuns: async (
    tenantId: string,
    institutionId?: string,
  ): Promise<PromotionRunItem[]> => {
    const params = institutionId ? `?institutionId=${institutionId}` : "";
    const res = await api.get<PromotionRunItem[]>(
      `/v1/tenants/${tenantId}/promotion-runs${params}`,
    );
    return res.data;
  },
  createPromotionRun: async (
    tenantId: string,
    req: { institutionId: string; fromSessionId: string; toSessionId: string },
  ): Promise<PromotionRunItem> => {
    const res = await api.post<PromotionRunItem>(`/v1/tenants/${tenantId}/promotion-runs`, req);
    return res.data;
  },
  submitPromotionRun: async (tenantId: string, id: string): Promise<PromotionRunItem> => {
    const res = await api.post<PromotionRunItem>(
      `/v1/tenants/${tenantId}/promotion-runs/${id}/submission`,
    );
    return res.data;
  },
  decidePromotionRun: async (
    tenantId: string,
    id: string,
    decision: { decision: string; comment?: string },
  ): Promise<PromotionRunItem> => {
    const res = await api.post<PromotionRunItem>(
      `/v1/tenants/${tenantId}/promotion-runs/${id}/decisions`,
      decision,
    );
    return res.data;
  },

  previewPromotionRun: async (tenantId: string, id: string): Promise<PromotionPreview> => {
    const res = await api.get<PromotionPreview>(
      `/v1/tenants/${tenantId}/promotion-runs/${id}/preview`,
    );
    return res.data;
  },
  overridePromotionDecision: async (
    tenantId: string,
    runId: string,
    itemId: string,
    req: { decision: PromotionStudentDecision["decision"]; reason: string },
  ): Promise<PromotionStudentDecision> => {
    const res = await api.post<PromotionStudentDecision>(
      `/v1/tenants/${tenantId}/promotion-runs/${runId}/students/${itemId}/override`,
      req,
    );
    return res.data;
  },
  applyPromotionRun: async (tenantId: string, id: string): Promise<PromotionExecutionResult> => {
    const res = await api.post<PromotionExecutionResult>(
      `/v1/tenants/${tenantId}/promotion-runs/${id}/execution`,
    );
    return res.data;
  },
  undoPromotionRun: async (tenantId: string, id: string): Promise<PromotionExecutionResult> => {
    const res = await api.post<PromotionExecutionResult>(
      `/v1/tenants/${tenantId}/promotion-runs/${id}/undo`,
    );
    return res.data;
  },

  // Get current student status
  getStudentStatus: async (tenantId: string, studentId: string): Promise<StudentStatusItem> => {
    const res = await api.get<StudentStatusItem>(`/v1/tenants/${tenantId}/students/${studentId}`);
    return res.data;
  },

  // Student status change
  changeStudentStatus: async (
    tenantId: string,
    studentId: string,
    req: { status: string; reason: string },
  ): Promise<StudentStatusItem> => {
    const res = await api.post<StudentStatusItem>(
      `/v1/tenants/${tenantId}/students/${studentId}/status-changes`,
      req,
    );
    return res.data;
  },
};
