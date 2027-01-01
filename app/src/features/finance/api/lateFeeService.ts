import api from "../../../services/axios";

export type LateFeeMode = "FLAT_DAILY" | "PERCENTAGE_MONTHLY" | "NONE";

/** How a rule is charged. */
export interface LateFeeTerms {
  calculationMode: LateFeeMode;
  graceDays: number;
  amountOrPercent: number;
  capAmount: number | null;
}

export interface LateFeeRule extends LateFeeTerms {
  id: string;
  effectiveFrom: string;
  status: "ACTIVE" | "RETIRED";
  retiredOn: string | null;
  phase: "CURRENT" | "PLANNED" | "PAST" | "STOPPED" | "CANCELLED";
  /** The last due date under this rule; null while no later rule exists. */
  appliesUntil: string | null;
}

/** An unpaid instalment that has a late fee. */
export interface LateFeeItem {
  studentInstallmentId: string;
  studentName: string;
  studentCode: string;
  installmentNumber: number;
  dueDate: string;
  waivedAmount: number;
  /** Charged minus waived. */
  fineAmount: number;
  outstandingAmount: number;
  /** The part that a waiting waiver request covers; null when nothing waits. */
  waitingAmount: number | null;
}

export interface LateFeeWaiver {
  id: string;
  studentName: string;
  studentCode: string;
  installmentNumber: number;
  dueDate: string;
  reason: string;
  status: "REQUESTED" | "APPROVED" | "REJECTED" | "CANCELLED";
  requestedAt: string;
  amount: number;
  finedUntil: string;
  decisionRemark: string | null;
}

const base = (tenantId: string) => `/tenants/${tenantId}`;

export const lateFeeService = {
  async rules(tenantId: string, institutionId: string): Promise<{ today: string; items: LateFeeRule[] }> {
    const { data } = await api.get(`${base(tenantId)}/late-fee-rules`, { params: { institutionId } });
    return { today: data?.today ?? "", items: data?.items ?? [] };
  },
  async addRule(tenantId: string, input: LateFeeTerms & { institutionId: string; effectiveFrom: string }): Promise<void> {
    await api.post(`${base(tenantId)}/late-fee-rules`, input);
  },
  async stopRule(tenantId: string, id: string): Promise<void> {
    await api.patch(`${base(tenantId)}/late-fee-rules/${id}`, { status: "RETIRED" });
  },
  async fines(tenantId: string, institutionId: string, q: string): Promise<LateFeeItem[]> {
    const { data } = await api.get(`${base(tenantId)}/late-fees`, { params: { institutionId, q: q || undefined } });
    return data ?? [];
  },
  async waivers(tenantId: string, institutionId: string): Promise<LateFeeWaiver[]> {
    const { data } = await api.get(`${base(tenantId)}/late-fee-waivers`, { params: { institutionId } });
    return data ?? [];
  },
  /** Answers who approves it, in words. */
  async askWaiver(tenantId: string, studentInstallmentId: string, reason: string): Promise<{ approvalChain: string }> {
    const { data } = await api.post(`${base(tenantId)}/late-fee-waivers`, { studentInstallmentId, reason });
    return data;
  },
};
