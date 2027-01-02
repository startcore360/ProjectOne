import api from "../../../services/axios";

export type PayrollStatus = "DRAFT" | "SUBMITTED" | "APPROVED" | "LOCKED" | "PAID";
export type SalaryComponent = {
  componentId: string; componentCode: string; componentName: string; componentKind: "EARNING" | "DEDUCTION";
  calculationBasis: "FIXED" | "PERCENTAGE_OF_BASIC"; amount: number | null; percentage: number | null;
  statutory: boolean; accountantNotice: string | null;
};
export type SalaryTemplateComponent = { componentId: string; amount: number | null; percentage: number | null };
export type SalaryTemplate = {
  templateId: string; staffCategory: "TEACHING" | "NON_TEACHING" | "CONTRACT";
  templateName: string; basicAmount: number; components: SalaryTemplateComponent[];
  /** NEW-08: a fixed component equal to the basic, so pay using this template counts the basic twice. */
  paysBasicTwice?: boolean;
};
export type SalaryAssignment = {
  revisionId: string; effectiveFrom: string; basicAmount: number; approvalStatus: "PENDING" | "APPROVED" | "REJECTED";
  changeReason: string;
};
export type PayrollAdjustment = { kind: "BONUS" | "ADVANCE_RECOVERY" | "ARREARS"; amount: number; reason: string };
export type PayrollLine = {
  payrollLineId: string; staffProfileId: string; staffName: string; presentDays: number; halfDays: number;
  paidLeaveDays: number; lossOfPayDays: number; unpaidOffDays: number; workingDays: number; basic: number; earnings: number;
  deductions: number; lossOfPay: number; gross: number; net: number; plainBreakdown: string;
  runCreatorPayee: boolean; currentViewerPayee: boolean; adjustments: Array<{ kind: string; amount: number; reason: string }>;
};
export type PayrollRunPreview = {
  payrollRunId: string; institutionId: string; month: string; status: PayrollStatus; lines: PayrollLine[];
  grossTotal: number; netTotal: number; message: string;
};
export type Payslip = {
  payslipId: string; fileId: string; staffProfileId: string; staffCode: string; staffName: string;
  month: string; institutionId: string;
};

export type OwnSalary = {
  institutionId: string; institutionName: string; effectiveFrom: string; basicAmount: number; monthlyEarnings: number;
};

export type AdminBankAccount = {
  staffProfileId: string; staffCode: string; staffName: string; accountHolderName: string | null;
  bankName: string | null; maskedAccountNumber: string | null; ifscCode: string | null;
  effectiveFrom: string | null; status: "AVAILABLE" | "MISSING";
};
export type OwnBankAccount = {
  institutionId: string; institutionName: string; accountHolderName: string | null; bankName: string | null;
  accountNumber: string | null; ifscCode: string | null; effectiveFrom: string | null;
  status: "AVAILABLE" | "MISSING"; changePending: boolean;
};

const base = (tenantId: string, institutionId: string) =>
  `/api/tenants/${tenantId}/institutions/${institutionId}/payroll`;

export const payrollService = {
  async salaryComponents(tenantId: string, institutionId: string) {
    const response = await api.get<SalaryComponent[]>(`${base(tenantId, institutionId)}/salary-components`);
    return response.data;
  },
  async saveSalaryComponent(tenantId: string, institutionId: string, payload: {
    componentCode: string; componentName?: string; componentKind: "EARNING" | "DEDUCTION";
    calculationBasis: "FIXED" | "PERCENTAGE_OF_BASIC"; amount: number | null; percentage: number | null; statutory: boolean;
  }) {
    const response = await api.post<SalaryComponent>(`${base(tenantId, institutionId)}/salary-components`, payload);
    return response.data;
  },
  async salaryTemplates(tenantId: string, institutionId: string) {
    const response = await api.get<SalaryTemplate[]>(`${base(tenantId, institutionId)}/salary-templates`);
    return response.data;
  },
  async createSalaryTemplate(tenantId: string, institutionId: string, payload: {
    staffCategory: string; templateName: string; basicAmount: number; components: SalaryTemplateComponent[];
  }) {
    const response = await api.post<SalaryTemplate>(`${base(tenantId, institutionId)}/salary-templates`, payload);
    return response.data;
  },
  /** NEW-08: hide a template from new salaries. Salaries already set keep their own copy. */
  async retireSalaryTemplate(tenantId: string, institutionId: string, templateId: string) {
    await api.post(`${base(tenantId, institutionId)}/salary-templates/${templateId}/retire`);
  },
  /** NEW-08: hide a component. Refused (422) while an active template still uses it. */
  async retireSalaryComponent(tenantId: string, institutionId: string, componentId: string) {
    await api.post(`${base(tenantId, institutionId)}/salary-components/${componentId}/retire`);
  },
  async salaryAssignments(tenantId: string, institutionId: string, staffProfileId: string) {
    const response = await api.get<SalaryAssignment[]>(`${base(tenantId, institutionId)}/salary-assignments/${staffProfileId}`);
    return response.data;
  },
  async submitSalaryAssignment(tenantId: string, institutionId: string, payload: {
    institutionId: string; staffProfileId: string; effectiveFrom: string; basicAmount: number;
    salaryTemplateId: string | null; components: SalaryTemplateComponent[]; reason: string;
  }) {
    const response = await api.post(`${base(tenantId, institutionId)}/salary-assignments`, payload);
    return response.data;
  },
  async createDraft(tenantId: string, institutionId: string, month: string) {
    const response = await api.post<PayrollRunPreview>(`${base(tenantId, institutionId)}/drafts`, { month });
    return response.data;
  },
  async preview(tenantId: string, institutionId: string, month: string) {
    const response = await api.get<PayrollRunPreview>(`${base(tenantId, institutionId)}/drafts/${month}`);
    return response.data;
  },
  async submit(tenantId: string, institutionId: string, runId: string) {
    const response = await api.post(`${base(tenantId, institutionId)}/drafts/${runId}/submit`);
    return response.data;
  },
  async lock(tenantId: string, institutionId: string, runId: string) {
    const response = await api.post(`${base(tenantId, institutionId)}/drafts/${runId}/lock`);
    return response.data;
  },
  async markPaid(tenantId: string, institutionId: string, runId: string, paymentReference: string, paymentDate: string) {
    const response = await api.post(`${base(tenantId, institutionId)}/drafts/${runId}/paid`, { paymentReference, paymentDate });
    return response.data;
  },
  async requestUnlock(tenantId: string, institutionId: string, runId: string, reason: string) {
    const response = await api.post(`${base(tenantId, institutionId)}/drafts/${runId}/unlock-requests`, { reason });
    return response.data;
  },
  async addAdjustment(tenantId: string, institutionId: string, runId: string, lineId: string, payload: PayrollAdjustment) {
    const response = await api.post(`${base(tenantId, institutionId)}/drafts/${runId}/lines/${lineId}/adjustments`, payload);
    return response.data;
  },
  async generatePayslips(tenantId: string, institutionId: string, runId: string) {
    const response = await api.post(`${base(tenantId, institutionId)}/drafts/${runId}/payslips`);
    return response.data;
  },
  async adminPayslips(tenantId: string, institutionId: string, runId: string) {
    const response = await api.get<Payslip[]>(`${base(tenantId, institutionId)}/drafts/${runId}/payslips`);
    return response.data;
  },
  async myPayslips(tenantId: string) {
    const response = await api.get<Payslip[]>(`/api/tenants/${tenantId}/self-service/payslips`);
    return response.data;
  },
  async mySalary(tenantId: string) {
    const response = await api.get<OwnSalary[]>(`/api/tenants/${tenantId}/self-service/payslips/salary`);
    return response.data;
  },
  async downloadMyPayslip(tenantId: string, payslipId: string) {
    const response = await api.get<Blob>(`/api/tenants/${tenantId}/self-service/payslips/${payslipId}/file`, { responseType: "blob" });
    return response.data;
  },
  async downloadAdminPayslip(tenantId: string, institutionId: string, runId: string, payslipId: string) {
    const response = await api.get<Blob>(`${base(tenantId, institutionId)}/drafts/${runId}/payslips/${payslipId}/file`, { responseType: "blob" });
    return response.data;
  },
  async bankExport(tenantId: string, institutionId: string, runId: string) {
    const response = await api.get<Blob>(`${base(tenantId, institutionId)}/drafts/${runId}/bank-export`, { responseType: "blob" });
    return response.data;
  },
  async bankAccounts(tenantId: string, institutionId: string) {
    const response = await api.get<AdminBankAccount[]>(`${base(tenantId,institutionId)}/bank-accounts`);
    return response.data;
  },
  async bankAccountsForRun(tenantId: string,institutionId: string,runId: string) {
    const response = await api.get<AdminBankAccount[]>(`${base(tenantId,institutionId)}/drafts/${runId}/bank-accounts`);
    return response.data;
  },
  async myBankAccounts(tenantId: string) {
    const response = await api.get<OwnBankAccount[]>(`/api/tenants/${tenantId}/self-service/payslips/bank-account`);
    return response.data;
  },
  async requestBankAccountChange(tenantId: string,institutionId: string,payload: {
    accountHolderName: string; bankName: string; accountNumber: string; ifscCode: string; effectiveFrom: string;
  }) {
    const response = await api.post(`/api/tenants/${tenantId}/self-service/payslips/bank-account/${institutionId}/change`,payload);
    return response.data;
  },
};
