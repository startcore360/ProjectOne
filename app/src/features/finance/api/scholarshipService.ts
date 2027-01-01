import api from "../../../services/axios";

export type SchemeStatus = "DRAFT" | "ACTIVE" | "RETIRED";
export type ListStatus = "DRAFT" | "PENDING_APPROVAL" | "APPROVED" | "REJECTED";
export type Choice = { id: string; name: string };

export type Scheme = {
  scholarshipSchemeId: string;
  schemeName: string;
  academicSessionId: string;
  academicYearName: string | null;
  feePolicyId: string;
  feePolicyName: string | null;
  benefitType: "PERCENT" | "FIXED";
  benefitValue: number;
  feeHeadId: string | null;
  feeHeadName: string | null;
  status: SchemeStatus;
  version: number;
};

export type SchemeOptions = { academicYears: Choice[]; feePolicies: Choice[]; feeHeads: Choice[] };

export type SchemeInput = {
  institutionId: string;
  academicSessionId: string;
  feePolicyId: string;
  schemeName: string;
  benefitType: "PERCENT" | "FIXED";
  benefitValue: number;
  feeHeadId: string | null;
  status: SchemeStatus;
};

export type AwardListRow = {
  listId: string;
  scholarshipSchemeId: string;
  schemeName: string;
  academicYearName: string | null;
  status: ListStatus;
  /** CANCELLED when the Accountant took the request back. */
  requestStatus: string | null;
  createdAt: string;
  students: number;
  totalAmount: number;
  appliedAmount: number | null;
  decisionNote: string | null;
};

export type Award = {
  awardId: string;
  enrollmentId: string;
  studentName: string;
  studentCode: string;
  className: string | null;
  reason: string | null;
  amount: number;
  usable: number;
  unused: number;
  unusedReason: string | null;
};

export type AwardListDetail = AwardListRow & {
  schemeStatus: SchemeStatus;
  usableAmount: number;
  unusedAmount: number;
  canManage: boolean;
  awards: Award[];
};

export type Candidate = {
  enrollmentId: string;
  studentName: string;
  studentCode: string;
  className: string | null;
  hasThisScheme: boolean;
};
export type Candidates = { students: Candidate[]; sections: Choice[]; more: boolean };
export type Pick = { enrollmentId: string; reason: string };

const base = (tenantId: string) => `/tenants/${tenantId}`;

export const scholarshipService = {
  options: async (tenantId: string, institutionId: string) =>
    (await api.get<SchemeOptions>(`${base(tenantId)}/scholarship-options`, { params: { institutionId } })).data,
  schemes: async (tenantId: string, institutionId: string) =>
    (await api.get<Scheme[]>(`${base(tenantId)}/scholarship-schemes`, { params: { institutionId } })).data,
  createScheme: async (tenantId: string, input: SchemeInput, key: string) =>
    (await api.post(`${base(tenantId)}/scholarship-schemes`, input, { headers: { "Idempotency-Key": key } })).data,
  updateScheme: async (tenantId: string, scheme: Scheme, input: Partial<SchemeInput>) =>
    (await api.patch(`${base(tenantId)}/scholarship-schemes/${scheme.scholarshipSchemeId}`, input, {
      headers: { "If-Match": `"${scheme.version}"` },
    })).data,
  candidates: async (tenantId: string, schemeId: string, q: string, sectionId: string) =>
    (await api.get<Candidates>(`${base(tenantId)}/scholarship-schemes/${schemeId}/candidates`, {
      params: { q: q.trim() || undefined, sectionId: sectionId || undefined },
    })).data,
  pickStudents: async (tenantId: string, schemeId: string, students: Pick[], key: string) =>
    (await api.post<{ listId: string }>(`${base(tenantId)}/scholarship-schemes/${schemeId}/eligibility-runs`, { students },
      { headers: { "Idempotency-Key": key } })).data,
  lists: async (tenantId: string, institutionId: string) =>
    (await api.get<AwardListRow[]>(`${base(tenantId)}/scholarship-award-lists`, { params: { institutionId } })).data,
  list: async (tenantId: string, listId: string) =>
    (await api.get<AwardListDetail>(`${base(tenantId)}/scholarship-award-lists/${listId}`)).data,
  replaceStudents: async (tenantId: string, listId: string, students: Pick[]) =>
    (await api.put(`${base(tenantId)}/scholarship-award-lists/${listId}/awards`, { students })).data,
  submit: async (tenantId: string, listId: string) =>
    (await api.post<{ approvers: string }>(`${base(tenantId)}/scholarship-award-lists/${listId}/submission`)).data,
};
