import api from "../../../services/axios";

/** Mirrors ExamRuleService: how much of a paper may be internal marks, and the grading scheme. */
export interface ExamRule {
  id: string;
  institutionId: string | null;
  ruleName: string;
  internalMinPercent: number | null;
  internalMaxPercent: number | null;
  gradingSchemeVersionId: string;
  gradingSchemeName: string;
  versionNo: number;
  effectiveFrom: string;
  status: "DRAFT" | "ACTIVE" | "RETIRED";
  version: number;
}

export interface ExamRuleList {
  items: ExamRule[];
  /** Said by the server, because an owner Admin may set rules without holding the action by name. */
  canSet: boolean;
  /** In a university one rule covers every college. */
  wholeUniversity: boolean;
  gradingSchemes: { id: string; name: string; status: string }[];
}

export interface ExamRuleInput {
  ruleName: string;
  internalMinPercent: number | null;
  internalMaxPercent: number | null;
  gradingSchemeVersionId: string;
  effectiveFrom: string;
}

export interface ExamPart {
  componentId: string;
  name: string;
  isInternal: boolean;
  maxMarks: number;
  passMarks: number | null;
}

export interface ExamPattern {
  id: string;
  institutionId: string;
  patternName: string;
  versionNo: number;
  status: "ACTIVE" | "RETIRED";
  version: number;
  paperCount: number;
  components: ExamPart[];
}

export interface ActiveExamRule {
  id: string;
  name: string;
  internalMinPercent: number | null;
  internalMaxPercent: number | null;
}

export interface ExamPatternList {
  items: ExamPattern[];
  canSet: boolean;
  activeRule: ActiveExamRule | null;
}

export interface ExamPartInput {
  componentName: string;
  isInternal: boolean;
  maxMarks: number;
  passMarks: number;
}

/** Mirrors UniversityExamService. */
export interface UniversityExamOptions {
  colleges: { institutionId: string; institutionName: string }[];
  courses: {
    programCode: string;
    programName: string;
    semesterNumber: number;
    subjects: { subjectCode: string; subjectName: string }[];
  }[];
}

export interface UniversityExam {
  universityExamId: string;
  name: string;
  startDate: string;
  endDate: string;
  colleges: {
    institutionId: string;
    institutionName: string;
    examCycleId: string;
    status: string;
    paperCount: number;
  }[];
}

export interface UniversityExamInput {
  name: string;
  startDate: string;
  endDate: string;
  programCode: string;
  semesterNumber: number;
  institutionIds: string[];
  papers: {
    subjectCode: string;
    examDate: string;
    startTime: string;
    endTime: string;
    maxMarks: number;
    passMarks: number;
  }[];
  leaveOutUnmatched: boolean;
}

export interface NotMatched {
  institutionId: string;
  institutionName: string;
  subjectCode: string | null;
  reason: string;
}

const base = (tenantId: string) => `/api/tenants/${tenantId}`;
const university = (tenantId: string) => `${base(tenantId)}/academic/exams/university`;
const ifMatch = (row: { version: number }) => ({ headers: { "If-Match": `"${row.version}"` } });

export const examSetupApi = {
  listRules: async (tenantId: string, institutionId?: string) =>
    (
      await api.get<ExamRuleList>(`${base(tenantId)}/exam-rules`, {
        params: institutionId ? { institutionId } : {},
      })
    ).data,
  createRule: async (tenantId: string, input: ExamRuleInput) =>
    (await api.post<ExamRule>(`${base(tenantId)}/exam-rules`, input)).data,
  updateRule: async (tenantId: string, rule: ExamRule, input: ExamRuleInput) =>
    (await api.patch<ExamRule>(`${base(tenantId)}/exam-rules/${rule.id}`, input, ifMatch(rule)))
      .data,
  activateRule: async (tenantId: string, rule: ExamRule) =>
    (
      await api.post<ExamRule>(
        `${base(tenantId)}/exam-rules/${rule.id}/activation`,
        null,
        ifMatch(rule),
      )
    ).data,

  listPatterns: async (tenantId: string, institutionId: string) =>
    (
      await api.get<ExamPatternList>(`${base(tenantId)}/exam-patterns`, {
        params: { institutionId },
      })
    ).data,
  createPattern: async (
    tenantId: string,
    input: { institutionId: string; patternName: string; components: ExamPartInput[] },
  ) => (await api.post<ExamPattern>(`${base(tenantId)}/exam-patterns`, input)).data,
  newPatternVersion: async (tenantId: string, pattern: ExamPattern, components: ExamPartInput[]) =>
    (
      await api.post<ExamPattern>(
        `${base(tenantId)}/exam-patterns/${pattern.id}/versions`,
        { components },
        ifMatch(pattern),
      )
    ).data,
  retirePattern: async (tenantId: string, pattern: ExamPattern) =>
    (
      await api.post<ExamPattern>(
        `${base(tenantId)}/exam-patterns/${pattern.id}/retirement`,
        null,
        ifMatch(pattern),
      )
    ).data,

  universityOptions: async (tenantId: string) =>
    (await api.get<UniversityExamOptions>(`${university(tenantId)}/options`)).data,
  listUniversityExams: async (tenantId: string) =>
    (await api.get<UniversityExam[]>(university(tenantId))).data,
  checkUniversityExam: async (tenantId: string, input: UniversityExamInput) =>
    (
      await api.post<{ matched: { institutionId: string }[]; notMatched: NotMatched[] }>(
        `${university(tenantId)}/check`,
        input,
      )
    ).data,
  createUniversityExam: async (tenantId: string, input: UniversityExamInput) =>
    (await api.post<{ created: unknown[]; notMatched: NotMatched[] }>(university(tenantId), input))
      .data,
  publishUniversityExam: async (tenantId: string, universityExamId: string) => {
    await api.post(`${university(tenantId)}/${universityExamId}/publish`);
  },
  deleteUniversityExam: async (tenantId: string, universityExamId: string) => {
    await api.delete(`${university(tenantId)}/${universityExamId}`);
  },
};

const sum = (values: (number | null)[]) =>
  Math.round(values.reduce<number>((total, value) => total + (value ?? 0), 0) * 100) / 100;

/** What a paper takes from its pattern: the sums of the parts. */
export function patternTotals(parts: Pick<ExamPart, "maxMarks" | "passMarks">[]) {
  return {
    maxMarks: sum(parts.map((part) => part.maxMarks)),
    passMarks: sum(parts.map((part) => part.passMarks)),
  };
}

/** "20% to 40%", for the internal share a rule allows. */
export function internalShareText(rule: {
  internalMinPercent: number | null;
  internalMaxPercent: number | null;
}): string {
  const { internalMinPercent: min, internalMaxPercent: max } = rule;
  if (min === null && max === null) return "Any share";
  if (min === null) return `Up to ${max}%`;
  if (max === null) return `At least ${min}%`;
  return `${min}% to ${max}%`;
}

/** The total and pass marks of a pattern, as form values; null when it is not in the list. */
export function patternMarks(patterns: ExamPattern[], patternId: string) {
  const pattern = patterns.find((item) => item.id === patternId);
  if (!pattern) return null;
  const totals = patternTotals(pattern.components);
  return { maxMarks: String(totals.maxMarks), passMarks: String(totals.passMarks) };
}
