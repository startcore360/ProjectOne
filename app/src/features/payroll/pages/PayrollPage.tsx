import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import {
  Form,
  Badge, Button, DateField, DataTable, EmptyState, ErrorState, Notice, PageHeader, Panel, PermissionDeniedState, SelectField, SkeletonPage, StatusBadge, Tabs, TextAreaField, TextField, CheckboxField, Kpi, Modal,
} from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useConfirm, useInstitutions } from "../../../hooks";
import { staffService, type StaffProfile } from "../../institution-admin/api/staffService";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { payrollService, type PayrollRunPreview, type SalaryComponent, type SalaryTemplate, type SalaryTemplateComponent, type SalaryAssignment, type Payslip, type AdminBankAccount } from "../api/payrollService";
import { TENANT_ROUTE_ACTIONS } from "../../../routes/tenantRouteActions";
import "./PayrollPage.css";
import { formatDay, getLocalDateString } from "../../../utils/dateUtils";

type TabId = "salary" | "run" | "payslips" | "bank";
type Feedback = { tone: "success" | "danger" | "warning" | "info"; message: string };

const money = (amount: number | null | undefined) => new Intl.NumberFormat("en-IN", {
  style: "currency", currency: "INR", maximumFractionDigits: 0,
}).format(Math.round(amount ?? 0));

/** Payroll can only be run once a month has ended, so the last finished month is offered first. */
const lastEndedMonth = () => {
  const now = new Date();
  now.setDate(0);
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}`;
};

/** The internal code is made from the name ("House rent" becomes HOUSE_RENT); nobody types it. */
const codeFromName = (name: string) => name.trim().toUpperCase().replace(/[^A-Z0-9]+/g, "_").replace(/^_+|_+$/g, "").slice(0, 40);

const humanize = (value: string) => value.replaceAll("_", " ").toLowerCase()
  .replace(/\b\w/g, (letter) => letter.toUpperCase());

export default function PayrollPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { can, canAny, loading: permissionsLoading } = useTenantAccess();
  const activeRoleCode = useAppSelector((state) => state.tenantPermissions.current?.activeRoleCode);
  const isOwnerPost = ["MANAGEMENT", "UNIVERSITY_ADMIN", "SCHOOL_ADMIN", "COLLEGE_ADMIN"].includes(activeRoleCode ?? "");
  const canManageStructure = can("SALARY_STRUCTURE_EDIT") || (isOwnerPost && can("STAFF_RECORD_MANAGE"));
  const canViewIndividualSalary = can("SALARY_INDIVIDUAL_VIEW") || (isOwnerPost && can("STAFF_RECORD_VIEW"));
  const canRunPayroll = can("PAYROLL_GENERATE") || (isOwnerPost && can("STAFF_RECORD_MANAGE"));
  const allowed = canManageStructure || canViewIndividualSalary;
  const tabItems = [
    ...(canManageStructure ? [{ id: "salary", label: "Salary setup" }] : []),
    ...(canViewIndividualSalary && canRunPayroll ? [{ id: "run", label: "Payroll run" }] : []),
    ...(canViewIndividualSalary ? [{ id: "payslips", label: "Payslips" }, { id: "bank", label: "Bank export" }] : []),
  ];
  const [institutionId, setInstitutionId] = useState("");
  const [tab, setTab] = useState<TabId>("salary");
  const [month, setMonth] = useState(lastEndedMonth());
  const [loading, setLoading] = useState(true);
  const institutionList = useInstitutions(tenantId, { enabled: allowed });
  const institutions = institutionList.institutions;
  const [working, setWorking] = useState(false);
  const [error, setError] = useState("");
  // A problem with one month (not run yet, not ended) stays next to the month, not over the whole page.
  const [monthError, setMonthError] = useState("");
  const [staffError, setStaffError] = useState("");
  const [dialog, setDialog] = useState<"" | "component" | "template" | "assignment">("");
  // A pop-up's error stays in that pop-up and is cleared when a pop-up opens or closes.
  const [dialogError, setDialogError] = useState("");
  // NEW-08 (retest 22 Dec): a template whose fixed earning repeats the basic is refused (SALARY_BASIC_DUPLICATED).
  // The dialog then offers to send the salary without that repeated component, so basic is paid once.
  const [repeatedBasic, setRepeatedBasic] = useState<SalaryTemplateComponent[]>([]);
  const [salaryErrors, setSalaryErrors] = useState<{ staff?: string; template?: string; effectiveFrom?: string; reason?: string }>({});
  useEffect(() => { setDialogError(""); setSalaryErrors({}); }, [dialog]);
  const [feedback, setFeedback] = useState<Feedback | null>(null);
  const [components, setComponents] = useState<SalaryComponent[]>([]);
  const [templates, setTemplates] = useState<SalaryTemplate[]>([]);
  const [staff, setStaff] = useState<StaffProfile[]>([]);
  const [selectedStaffId, setSelectedStaffId] = useState("");
  const [salaryHistory, setSalaryHistory] = useState<SalaryAssignment[]>([]);
  const [preview, setPreview] = useState<PayrollRunPreview | null>(null);
  const [payslips, setPayslips] = useState<Payslip[]>([]);
  const [bankAccounts, setBankAccounts] = useState<AdminBankAccount[]>([]);
  const [componentDraft, setComponentDraft] = useState({
    componentCode: "", componentName: "", componentKind: "EARNING" as "EARNING" | "DEDUCTION",
    calculationBasis: "FIXED" as "FIXED" | "PERCENTAGE_OF_BASIC", amount: "", percentage: "", statutory: false,
  });
  const [templateDraft, setTemplateDraft] = useState({
    staffCategory: "TEACHING", templateName: "", basicAmount: "", componentIds: [] as string[],
  });
  const [assignmentDraft, setAssignmentDraft] = useState({
    templateId: "", effectiveFrom: getLocalDateString(), reason: "",
  });
  const [adjustmentDraft, setAdjustmentDraft] = useState({
    lineId: "", kind: "BONUS" as "BONUS" | "ADVANCE_RECOVERY" | "ARREARS", amount: "", reason: "",
  });
  const [paymentDraft, setPaymentDraft] = useState({ paymentReference: "", paymentDate: getLocalDateString() });
  const [unlockReason, setUnlockReason] = useState("");
  const { confirm, dialog: confirmDialog } = useConfirm();

  const activeTab: TabId = tabItems.some((item) => item.id === tab)
    ? tab : ((tabItems[0]?.id as TabId | undefined) ?? "salary");

  const institution = institutions.find((item) => item.institutionId === institutionId);
  const school = institution?.institutionType === "SCHOOL";
  const orgLabel = school ? "school" : "college";
  const staffCategoryLabel = "Staff category";

  const institutionRequestRef = useRef(0);
  const loadInstitutionData = useCallback(async (id: string) => {
    if (!tenantId || !id || !allowed) { setLoading(false); return; }
    const requestId = ++institutionRequestRef.current; // FE-UX-006: only the newest request may write
    setLoading(true);
    setError("");
    setStaffError("");
    try {
      const [componentRows, templateRows, staffRows, bankRows] = await Promise.all([
        canManageStructure ? payrollService.salaryComponents(tenantId, id) : Promise.resolve([]),
        canManageStructure ? payrollService.salaryTemplates(tenantId, id) : Promise.resolve([]),
        ((canManageStructure && canViewIndividualSalary) || canRunPayroll)
          // A payroll officer may be refused the staff list; the payroll itself does not need it.
          ? staffService.list(tenantId, "").catch((err) => {
              if (requestId === institutionRequestRef.current) setStaffError(getApiErrorMessage(err));
              return { items: [] as StaffProfile[] };
            })
          : Promise.resolve({ items: [] as StaffProfile[] }),
        canViewIndividualSalary ? payrollService.bankAccounts(tenantId,id) : Promise.resolve([]),
      ]);
      if (requestId !== institutionRequestRef.current) return;
      setComponents(componentRows);
      setTemplates(templateRows);
      setStaff(staffRows.items ?? []);
      setBankAccounts(bankRows);
    } catch (err) {
      if (requestId !== institutionRequestRef.current) return;
      setError(getApiErrorMessage(err));
    } finally {
      if (requestId === institutionRequestRef.current) setLoading(false);
    }
  }, [tenantId, allowed, canManageStructure, canViewIndividualSalary, canRunPayroll]);

  // Shared, cached institution list (one request for the whole app, errors are shown, not swallowed).
  useEffect(() => {
    if (!tenantId || !allowed) { setLoading(false); return; }
    if (institutionList.loading) return;
    if (institutionList.error) setError(getApiErrorMessage(institutionList.error));
    else setInstitutionId((current) => current || institutionList.institutions[0]?.institutionId || "");
    setLoading(false);
  }, [tenantId, allowed, institutionList.loading, institutionList.error, institutionList.institutions]);

  useEffect(() => {
    if (institutionId) void loadInstitutionData(institutionId);
  }, [institutionId, loadInstitutionData]);

  const loadPreview = useCallback(async () => {
    if (!tenantId || !institutionId || !month) return;
    setWorking(true);
    setMonthError("");
    try {
      const result = await payrollService.preview(tenantId, institutionId, month);
      setPreview(result);
      if (result.status === "LOCKED" || result.status === "PAID") {
        const [rows,bankRows] = await Promise.all([
          payrollService.adminPayslips(tenantId,institutionId,result.payrollRunId),
          payrollService.bankAccountsForRun(tenantId,institutionId,result.payrollRunId),
        ]);
        setPayslips(rows);
        setBankAccounts(bankRows);
      }
    } catch (err) {
      setPreview(null);
      setMonthError(getApiErrorMessage(err));
    } finally {
      setWorking(false);
    }
  }, [tenantId, institutionId, month]);

  const loadSalaryHistory = useCallback(async (staffId: string) => {
    if (!tenantId || !institutionId || !staffId) { setSalaryHistory([]); return; }
    try {
      setSalaryHistory(await payrollService.salaryAssignments(tenantId, institutionId, staffId));
    } catch (err) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
    }
  }, [tenantId, institutionId]);

  useEffect(() => {
    if (selectedStaffId) void loadSalaryHistory(selectedStaffId);
  }, [selectedStaffId, loadSalaryHistory]);

  const selectedTemplate = templates.find((item) => item.templateId === assignmentDraft.templateId);
  const lineOptions = useMemo(() => (preview?.lines ?? []).map((line) => ({
    value: line.payrollLineId, label: line.staffName,
  })), [preview]);

  const saveComponent = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !institutionId) return;
    const amount = componentDraft.amount.trim() ? Number(componentDraft.amount) : null;
    const percentage = componentDraft.percentage.trim() ? Number(componentDraft.percentage) : null;
    const componentCode = componentDraft.statutory ? componentDraft.componentCode.trim() : codeFromName(componentDraft.componentName);
    if (!componentCode || (amount === null) === (percentage === null)
        || (amount !== null && (!Number.isFinite(amount) || amount < 0))
        || (percentage !== null && (!Number.isFinite(percentage) || percentage < 0))) {
      setDialogError(componentDraft.statutory
        ? "Choose the statutory item and enter exactly one non-negative amount or percentage."
        : "Enter a name for the component and exactly one non-negative amount or percentage.");
      return;
    }
    setWorking(true);
    setFeedback(null);
    setDialogError("");
    try {
      await payrollService.saveSalaryComponent(tenantId, institutionId, {
        ...componentDraft, componentCode,
        componentName: componentDraft.componentName.trim() || undefined,
        amount, percentage,
      });
      await loadInstitutionData(institutionId);
      setComponentDraft({ componentCode: "", componentName: "", componentKind: "EARNING",
        calculationBasis: "FIXED", amount: "", percentage: "", statutory: false });
      setDialog("");
      setFeedback({ tone: "success", message: "Salary component saved. Add it to a template or staff assignment to use it in payroll." });
    } catch (err) {
      setDialogError(getApiErrorMessage(err));
    } finally { setWorking(false); }
  };

  const saveTemplate = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !institutionId) return;
    const basicAmount = Number(templateDraft.basicAmount);
    if (!templateDraft.templateName.trim() || !Number.isFinite(basicAmount) || basicAmount < 0) {
      setDialogError("Enter a template name and a non-negative basic salary.");
      return;
    }
    const selectedComponents = components.filter((component) => templateDraft.componentIds.includes(component.componentId))
      .map((component) => ({
        componentId: component.componentId,
        amount: component.amount,
        percentage: component.percentage,
      }));
    setWorking(true);
    setFeedback(null);
    setDialogError("");
    try {
      await payrollService.createSalaryTemplate(tenantId, institutionId, {
        staffCategory: templateDraft.staffCategory, templateName: templateDraft.templateName.trim(),
        basicAmount, components: selectedComponents,
      });
      await loadInstitutionData(institutionId);
      setTemplateDraft({ staffCategory: "TEACHING", templateName: "", basicAmount: "", componentIds: [] });
      setDialog("");
      setFeedback({ tone: "success", message: "Salary template saved for this staff category." });
    } catch (err) {
      setDialogError(getApiErrorMessage(err));
    } finally { setWorking(false); }
  };

  // NEW-08 (retest 22 Dec): a template or component built wrongly (e.g. basic pay counted twice) could not be
  // removed, so salaries could never be set. Retiring hides it from new salaries; existing salaries keep their copy.
  const retire = async (kind: "template" | "component", id: string, name: string) => {
    if (!tenantId || !institutionId) return;
    const ok = await confirm({
      title: kind === "template" ? `Retire the template "${name}"?` : `Retire the component "${name}"?`,
      message: kind === "template"
        ? "It will no longer be offered when you set a salary. Salaries already set with it do not change."
        : "It will no longer be offered in new templates. Salaries already set with it do not change.",
      confirmLabel: kind === "template" ? "Retire template" : "Retire component",
      confirmTone: "danger",
    });
    if (!ok) return;
    setWorking(true);
    setFeedback(null);
    try {
      if (kind === "template") await payrollService.retireSalaryTemplate(tenantId, institutionId, id);
      else await payrollService.retireSalaryComponent(tenantId, institutionId, id);
      await loadInstitutionData(institutionId);
      setFeedback({ tone: "success", message: kind === "template" ? `The template "${name}" was retired.` : `The component "${name}" was retired.` });
    } catch (err) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(err) });
    } finally { setWorking(false); }
  };

  const submitSalaryAssignment = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !institutionId) return;
    const problems: typeof salaryErrors = {};
    if (!selectedStaffId) problems.staff = "Choose the staff member this salary is for.";
    if (!selectedTemplate) problems.template = "Choose a salary template.";
    if (!assignmentDraft.effectiveFrom) problems.effectiveFrom = "Choose the date the salary starts.";
    if (assignmentDraft.reason.trim().length < 5) problems.reason = "Write a reason of at least five characters.";
    if (Object.keys(problems).length > 0 || !selectedTemplate) {
      setSalaryErrors(problems);
      setDialogError("Some details need fixing. Check the fields marked in red.");
      return;
    }
    setSalaryErrors({});
    await sendSalary(selectedTemplate.components);
  };

  const sendSalary = async (componentsToSend: SalaryTemplateComponent[]) => {
    if (!tenantId || !institutionId || !selectedTemplate) return;
    setWorking(true);
    setFeedback(null);
    setDialogError("");
    setRepeatedBasic([]);
    try {
      await payrollService.submitSalaryAssignment(tenantId, institutionId, {
        institutionId, staffProfileId: selectedStaffId, effectiveFrom: assignmentDraft.effectiveFrom,
        basicAmount: selectedTemplate.basicAmount, salaryTemplateId: selectedTemplate.templateId,
        components: componentsToSend, reason: assignmentDraft.reason.trim(),
      });
      await loadSalaryHistory(selectedStaffId);
      setAssignmentDraft({ templateId: "", effectiveFrom: getLocalDateString(), reason: "" });
      setDialog("");
      setFeedback({ tone: "success", message: "Salary change submitted. It remains pending and will take effect only after an independent approval." });
    } catch (err) {
      setDialogError(getApiErrorMessage(err));
      const code = (err as { response?: { data?: { code?: string } } })?.response?.data?.code;
      if (code === "SALARY_BASIC_DUPLICATED") {
        // Same rule as the server (FN-49): a fixed earning called "basic", or one equal to the basic, repeats the basic.
        setRepeatedBasic(componentsToSend.filter((item) => isRepeatedBasic(item, selectedTemplate.basicAmount)));
      }
    } finally { setWorking(false); }
  };

  const componentMeta = (componentId: string) => components.find((item) => item.componentId === componentId);
  const isRepeatedBasic = (item: SalaryTemplateComponent, basic: number) => {
    const meta = componentMeta(item.componentId);
    if (item.percentage != null || item.amount == null || (meta && meta.componentKind !== "EARNING")) return false;
    const named = `${meta?.componentCode ?? ""} ${meta?.componentName ?? ""}`.toLowerCase().includes("basic");
    return named || Number(item.amount) === Number(basic);
  };
  /** FN-49: the whole monthly pay before deductions, so the admin sees what will be paid. */
  const monthlyEarnings = (template: SalaryTemplate) => template.components.reduce((total, item) => {
    if (componentMeta(item.componentId)?.componentKind === "DEDUCTION") return total;
    const line = item.amount != null ? Number(item.amount) : Math.round(Number(template.basicAmount) * Number(item.percentage ?? 0)) / 100;
    return total + line;
  }, Number(template.basicAmount));
  const componentLabel = (componentId: string) =>
    components.find((item) => item.componentId === componentId)?.componentName ?? "the repeated component";

  const createDraft = async () => {
    if (!tenantId || !institutionId) return;
    setWorking(true); setFeedback(null); setMonthError("");
    try {
      const result = await payrollService.createDraft(tenantId, institutionId, month);
      setPreview(result);
      if (result.status === "LOCKED" || result.status === "PAID") {
        const [slipRows,bankRows]=await Promise.all([
          payrollService.adminPayslips(tenantId,institutionId,result.payrollRunId),
          payrollService.bankAccountsForRun(tenantId,institutionId,result.payrollRunId),
        ]);
        setPayslips(slipRows);
        setBankAccounts(bankRows);
      }
      setTab("run");
      setFeedback({ tone: "success", message: "Payroll draft prepared. Review every staff breakdown before submitting it for approval." });
    } catch (err) { setMonthError(getApiErrorMessage(err)); }
    finally { setWorking(false); }
  };

  const monthText = new Date(`${month}-01T00:00:00`).toLocaleDateString("en-GB", { month: "long", year: "numeric" });
  const totalsText = preview ? `${preview.lines.length} staff, net payable ${money(preview.netTotal)}` : "";

  const runAction = async (action: "submit" | "lock") => {
    if (!tenantId || !institutionId || !preview) return;
    const sure = await confirm({
      title: action === "submit" ? `Submit ${monthText} payroll for approval?` : `Lock ${monthText} payroll?`,
      message: action === "submit"
        ? `${totalsText}. Another person must approve it.`
        : `${totalsText}. A locked month can change only after an approved unlock request.`,
      confirmLabel: action === "submit" ? "Yes, submit" : "Yes, lock",
      confirmTone: "primary",
    });
    if (!sure) return;
    setWorking(true); setFeedback(null);
    try {
      if (action === "submit") await payrollService.submit(tenantId, institutionId, preview.payrollRunId);
      else await payrollService.lock(tenantId, institutionId, preview.payrollRunId);
      await loadPreview();
      setFeedback({ tone: "success", message: action === "submit"
        ? "Payroll was submitted. The assigned approver must review it in the Approvals inbox."
        : "Payroll is locked. Any change now requires an unlock request with a reason." });
    } catch (err) { setFeedback({ tone: "danger", message: getApiErrorMessage(err) }); }
    finally { setWorking(false); }
  };

  const markPaid = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !institutionId || !preview) return;
    if (!paymentDraft.paymentReference.trim() || !paymentDraft.paymentDate) {
      setFeedback({ tone: "danger", message: "Enter both the payment reference and date." }); return;
    }
    const sure = await confirm({
      title: `Mark ${monthText} payroll as paid?`,
      message: `${totalsText}. Reference ${paymentDraft.paymentReference.trim()}, paid on ${formatDay(paymentDraft.paymentDate)}. This only records a payment made at the bank.`,
      confirmLabel: "Yes, mark as paid",
      confirmTone: "primary",
    });
    if (!sure) return;
    setWorking(true); setFeedback(null);
    try {
      await payrollService.markPaid(tenantId, institutionId, preview.payrollRunId,
        paymentDraft.paymentReference.trim(), paymentDraft.paymentDate);
      await loadPreview();
      setFeedback({ tone: "success", message: "Payroll payment reference and date were recorded." });
    } catch (err) { setFeedback({ tone: "danger", message: getApiErrorMessage(err) }); }
    finally { setWorking(false); }
  };

  const requestUnlock = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !institutionId || !preview) return;
    if (unlockReason.trim().length < 5) {
      setFeedback({ tone: "danger", message: "Explain why the locked month needs to change. Use at least five characters." }); return;
    }
    setWorking(true); setFeedback(null);
    try {
      await payrollService.requestUnlock(tenantId, institutionId, preview.payrollRunId, unlockReason.trim());
      setUnlockReason("");
      setFeedback({ tone: "success", message: "Unlock request submitted. The month remains locked until another authorised person approves it." });
    } catch (err) { setFeedback({ tone: "danger", message: getApiErrorMessage(err) }); }
    finally { setWorking(false); }
  };

  const addAdjustment = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !institutionId || !preview) return;
    const amount = Number(adjustmentDraft.amount);
    if (!adjustmentDraft.lineId || !Number.isFinite(amount) || amount <= 0 || adjustmentDraft.reason.trim().length < 5) {
      setFeedback({ tone: "danger", message: "Choose a staff member, enter a positive amount and explain the adjustment." }); return;
    }
    setWorking(true); setFeedback(null);
    try {
      await payrollService.addAdjustment(tenantId, institutionId, preview.payrollRunId, adjustmentDraft.lineId, {
        kind: adjustmentDraft.kind, amount, reason: adjustmentDraft.reason.trim(),
      });
      await loadPreview();
      setAdjustmentDraft({ lineId: "", kind: "BONUS", amount: "", reason: "" });
      setFeedback({ tone: "success", message: "Adjustment added to the draft and included in the staff payslip breakdown." });
    } catch (err) { setFeedback({ tone: "danger", message: getApiErrorMessage(err) }); }
    finally { setWorking(false); }
  };

  const generatePayslips = async () => {
    if (!tenantId || !institutionId || !preview) return;
    setWorking(true); setFeedback(null);
    try {
      const result = await payrollService.generatePayslips(tenantId, institutionId, preview.payrollRunId);
      setPayslips(await payrollService.adminPayslips(tenantId, institutionId, preview.payrollRunId));
      setFeedback({ tone: "success", message: result.message ?? "Payslip PDFs are ready for staff and Admin review." });
    } catch (err) { setFeedback({ tone: "danger", message: getApiErrorMessage(err) }); }
    finally { setWorking(false); }
  };

  const downloadAdminPayslip = async (slip: Payslip) => {
    if (!tenantId || !institutionId || !preview) return;
    setWorking(true); setFeedback(null);
    try {
      const blob = await payrollService.downloadAdminPayslip(tenantId,institutionId,preview.payrollRunId,slip.payslipId);
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url; link.download = `payslip-${slip.month}.pdf`; link.click();
      URL.revokeObjectURL(url);
    } catch (err) { setFeedback({ tone: "danger", message: getApiErrorMessage(err) }); }
    finally { setWorking(false); }
  };

  const exportBank = async () => {
    if (!tenantId || !institutionId || !preview) return;
    setWorking(true); setFeedback(null);
    try {
      const blob = await payrollService.bankExport(tenantId, institutionId, preview.payrollRunId);
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url; link.download = `payroll-bank-${month}.csv`; link.click();
      URL.revokeObjectURL(url);
      setFeedback({ tone: "success", message: "Bank CSV export downloaded. Every included full account number was audited; staff with missing approved bank details were left out of the file." });
    } catch (err) { setFeedback({ tone: "danger", message: getApiErrorMessage(err) }); }
    finally { setWorking(false); }
  };

  if (permissionsLoading || loading && institutions.length === 0) return <SkeletonPage title="Loading salary and payroll" showKpis tableRows={4} />;
  if (!allowed) return <div className="app-page"><PageHeader title="Salary & payroll" description="Secure salary setup and monthly payroll." /><PermissionDeniedState details={{ reasonCode: null, actionCode: null, actionDescription: null, heldBy: [], message: "This page is for the people who prepare salaries and run payroll (the School Accountant or School Admin). If you approve salaries, open Approvals in the menu: each salary or payroll request waits there for your decision." }} variant="page" /></div>;
  if (!tenantId) return <div className="app-page"><ErrorState title="Institution session unavailable" message="Sign in with an institution account to access salary and payroll. Contact your institution Admin if the problem continues." /></div>;

  const monthNotice = monthError && <Notice tone="warning" inline>{monthError}</Notice>;
  // Payslips and bank export open the month here, so nobody has to go to the run tab first.
  const monthPicker = (
    <>
      <div className="app-filter-bar">
        <TextField id="payroll-view-month" label="Payroll month" type="month" value={month}
          onChange={(e) => { setMonth(e.target.value); setPreview(null); setPayslips([]); setMonthError(""); }} />
        <Button variant="secondary" onClick={() => void loadPreview()} busy={working}>Show month</Button>
      </div>
      {monthNotice}
    </>
  );

  return (
    <div className="app-page payroll-page">
      {confirmDialog}
      <PageHeader title="Salary & payroll"
        description={`Set up staff salary rules, prepare a monthly payroll preview and securely share payslips for this ${orgLabel}.`}
        actions={<SelectField autoSingle id="payroll-institution" label="Institution" value={institutionId}
          onChange={(event) => { setInstitutionId(event.target.value); setPreview(null); setPayslips([]); setSelectedStaffId(""); setSalaryHistory([]); }}
          options={institutions.map((item) => ({ value: item.institutionId, label: item.institutionName }))} />} />
      {error && <ErrorState title="Payroll could not be loaded" message={error} action={<Button variant="secondary" onClick={() => institutionId ? void loadInstitutionData(institutionId) : undefined}>Try again</Button>} />}
      {feedback && <Notice tone={feedback.tone}>{feedback.message}</Notice>}
      {!institutionId ? <EmptyState title="No institution available" description="Ask your tenant Admin to assign you to an institution before setting up payroll." /> : (
        <>
          <p className="app-note">Every salary view is recorded. Staff can open only their own payslip.</p>
          <Tabs ariaLabel="Salary and payroll sections" activeId={activeTab} onChange={(id) => setTab(id as TabId)}
            items={tabItems} />

          {activeTab === "salary" && (
            <>
              {staffError && <Notice tone="warning" inline>The staff list could not be loaded, so staff names cannot be chosen here. {staffError}</Notice>}
              <Panel title="Salary components" description="Earnings and deductions, as a fixed amount or a share of basic pay."
                action={<Button onClick={() => setDialog("component")}>Add component</Button>}>
                {components.length === 0 ? <EmptyState title="No salary components yet" description="Add an earning or deduction to start building a salary template." /> : (
                  <DataTable headers={["Name", "Type", "Amount", "Statutory", "Actions"]}>
                    {components.map((item) => <tr key={item.componentId}>
                      <td><strong>{item.componentName}</strong></td>
                      <td>{humanize(item.componentKind)}</td>
                      <td>{item.calculationBasis === "FIXED" ? money(item.amount) : `${item.percentage ?? 0}% of basic`}</td>
                      <td>{item.statutory ? <Badge tone="warning">Statutory</Badge> : "No"}</td>
                      <td><Button size="sm" variant="secondary" disabled={working} onClick={() => void retire("component", item.componentId, item.componentName)}>Retire</Button></td>
                    </tr>)}
                  </DataTable>
                )}
              </Panel>

              <Panel title="Salary templates" description="A ready-made salary for a staff category. Use it when you give someone their pay."
                action={<Button onClick={() => setDialog("template")}>New template</Button>}>
                {templates.length === 0 ? <EmptyState title="No salary templates yet" description="Create a template for teaching, non-teaching or contract staff." /> : (
                  <DataTable headers={["Name", "Staff category", "Basic per month", "Components", "Actions"]}>
                    {templates.map((item) => <tr key={item.templateId}>
                      <td>
                        <strong>{item.templateName}</strong>
                        {item.paysBasicTwice && <> <Badge tone="warning">Needs fixing – pays basic twice</Badge></>}
                      </td>
                      <td>{humanize(item.staffCategory)}</td>
                      <td>{money(item.basicAmount)}</td>
                      <td>{item.components.length}</td>
                      <td><Button size="sm" variant="secondary" disabled={working} onClick={() => void retire("template", item.templateId, item.templateName)}>Retire</Button></td>
                    </tr>)}
                  </DataTable>
                )}
              </Panel>

              {canManageStructure && canViewIndividualSalary && (
                <Panel title="Staff salary" description="A new salary waits until a different person approves it."
                  action={<Button onClick={() => { setRepeatedBasic([]); setDialogError(""); setDialog("assignment"); }}>Set salary</Button>}>
                  <div className="app-form">
                    <SelectField id="salary-history-staff" label="Show salary history for" value={selectedStaffId}
                      onChange={(e) => setSelectedStaffId(e.target.value)}
                      options={[{ value: "", label: "Choose staff member" }, ...staff.map((person) => ({ value: person.id, label: person.fullName }))]} />
                  </div>
                  {selectedStaffId && (salaryHistory.length === 0
                    ? <EmptyState title="No salary revisions" description="Approved revisions will appear here after an independent decision." />
                    : <DataTable headers={["Effective from", "Basic salary", "Approval", "Reason"]} pagination={false}>
                        {salaryHistory.map((row) => <tr key={row.revisionId}>
                          <td>{formatDay(row.effectiveFrom)}</td><td>{money(row.basicAmount)}</td>
                          <td><StatusBadge value={row.approvalStatus}>{humanize(row.approvalStatus)}</StatusBadge></td>
                          <td>{row.changeReason}</td>
                        </tr>)}
                      </DataTable>)}
                </Panel>
              )}

              <Modal isOpen={dialog === "component"} onClose={() => setDialog("")} title="Add salary component" description="An earning (such as house rent) or a deduction (such as provident fund) that salary templates can use." size="lg">
                {dialogError && <Notice tone="danger">{dialogError}</Notice>}
                <Form className="app-form" onSubmit={saveComponent}>
                    {componentDraft.statutory
                      ? <SelectField id="salary-component-code" label="Statutory deduction" value={componentDraft.componentCode}
                          onChange={(e) => setComponentDraft((current) => ({ ...current, componentCode: e.target.value, componentKind: "DEDUCTION" }))}
                          options={[{ value: "", label: "Choose statutory item" },
                            { value: "PROVIDENT_FUND", label: "Provident fund" },
                            { value: "PROFESSIONAL_TAX", label: "Professional tax" },
                            { value: "TAX_DEDUCTED_AT_SOURCE", label: "Tax deducted at source" }]} />
                      : <TextField id="salary-component-name" label="Component name" value={componentDraft.componentName} placeholder="For example House rent allowance"
                          onChange={(e) => setComponentDraft((current) => ({ ...current, componentName: e.target.value }))} required />}
                    <div className="app-form-grid">
                      <SelectField id="salary-component-kind" label="Type" value={componentDraft.componentKind}
                        onChange={(e) => setComponentDraft((current) => ({ ...current, componentKind: e.target.value as "EARNING" | "DEDUCTION" }))}
                        options={[{ value: "EARNING", label: "Earning" }, { value: "DEDUCTION", label: "Deduction" }]} />
                      <SelectField id="salary-component-basis" label="Calculation" value={componentDraft.calculationBasis}
                        onChange={(e) => setComponentDraft((current) => ({ ...current, calculationBasis: e.target.value as "FIXED" | "PERCENTAGE_OF_BASIC" }))}
                        options={[{ value: "FIXED", label: "Fixed amount" }, { value: "PERCENTAGE_OF_BASIC", label: "% of basic" }]} />
                      {componentDraft.calculationBasis === "FIXED"
                        ? <TextField id="salary-component-amount" label="Amount (₹)" type="number" min="0" step="1" value={componentDraft.amount}
                            onChange={(e) => setComponentDraft((current) => ({ ...current, amount: e.target.value, percentage: "" }))} required />
                        : <TextField id="salary-component-percentage" label="Percentage of basic" type="number" min="0" step="0.01" value={componentDraft.percentage}
                            onChange={(e) => setComponentDraft((current) => ({ ...current, percentage: e.target.value, amount: "" }))} required />}
                      <SelectField id="salary-component-statutory" label="Statutory rule" value={componentDraft.statutory ? "YES" : "NO"}
                        onChange={(e) => setComponentDraft((current) => ({ ...current, statutory: e.target.value === "YES", componentCode: "" }))}
                        options={[{ value: "NO", label: "No" }, { value: "YES", label: "Yes — statutory deduction" }]} />
                    </div>
                    {componentDraft.statutory && <Notice tone="warning" inline>
                      The institution must confirm provident fund, professional tax and tax deducted at source rates with its accountant before payroll is finalised.
                    </Notice>}
                    <footer className="app-modal__footer"><Button type="button" variant="secondary" onClick={() => setDialog("")}>Cancel</Button><Button type="submit" busy={working}>Save component</Button></footer>
                  </Form>
              </Modal>
              <Modal isOpen={dialog === "template"} onClose={() => setDialog("")} title="New salary template" description="A ready-made salary for one staff category: a basic amount plus the components it includes." size="lg">
                {dialogError && <Notice tone="danger">{dialogError}</Notice>}
                <Form className="app-form" onSubmit={saveTemplate}>
                    <SelectField id="salary-template-category" label={staffCategoryLabel} value={templateDraft.staffCategory}
                      onChange={(e) => setTemplateDraft((current) => ({ ...current, staffCategory: e.target.value }))}
                      options={[{ value: "TEACHING", label: "Teaching" }, { value: "NON_TEACHING", label: "Non-teaching" }, { value: "CONTRACT", label: "Contract" }]} />
                    <TextField id="salary-template-name" label="Template name" value={templateDraft.templateName}
                      onChange={(e) => setTemplateDraft((current) => ({ ...current, templateName: e.target.value }))} required />
                    <TextField id="salary-template-basic" label="Monthly basic salary (₹)" type="number" min="0" step="1" value={templateDraft.basicAmount}
                      onChange={(e) => setTemplateDraft((current) => ({ ...current, basicAmount: e.target.value }))} required />
                    <fieldset className="app-check-row">
                      <legend>Include components</legend>
                      {components.length === 0 && <p className="eds-field__hint">No components yet. Close this and use Add component first, or save with the basic salary only.</p>}
                      {components.map((item) => <CheckboxField key={item.componentId} id={`salary-template-component-${item.componentId}`} label={item.componentName}
                        checked={templateDraft.componentIds.includes(item.componentId)}
                        onChange={(e) => setTemplateDraft((current) => ({ ...current,
                            componentIds: e.target.checked ? [...current.componentIds, item.componentId]
                              : current.componentIds.filter((id) => id !== item.componentId) }))} />)}
                    </fieldset>
                    {(() => {
                      // FN-49: warn before saving that a ticked "basic" line pays basic twice, and show the monthly total.
                      const basic = Number(templateDraft.basicAmount || 0);
                      const ticked = templateDraft.componentIds.map((id) => componentMeta(id)).filter((c): c is SalaryComponent => Boolean(c));
                      const repeats = ticked.filter((c) => c.componentKind === "EARNING" && c.calculationBasis === "FIXED"
                        && `${c.componentCode} ${c.componentName}`.toLowerCase().includes("basic"));
                      const total = ticked.reduce((sum, c) => c.componentKind !== "EARNING" ? sum
                        : sum + (c.calculationBasis === "FIXED" ? Number(c.amount ?? 0) : Math.round(basic * Number(c.percentage ?? 0)) / 100), basic);
                      return <>
                        {repeats.length > 0 && basic > 0 && <Notice tone="warning" inline>
                          {repeats.map((c) => c.componentName).join(", ")} pays basic a second time. The monthly basic above is already paid, so leave {repeats.length === 1 ? "it" : "them"} out. The template is refused otherwise.
                        </Notice>}
                        {basic > 0 && <p className="eds-field__hint" aria-live="polite">Monthly earnings before deductions: {money(total)}.</p>}
                      </>;
                    })()}
                    <footer className="app-modal__footer"><Button type="button" variant="secondary" onClick={() => setDialog("")}>Cancel</Button><Button type="submit" busy={working}>Save template</Button></footer>
                  </Form>
              </Modal>
              <Modal isOpen={dialog === "assignment"} onClose={() => setDialog("")} title="Set salary" description="The change is sent for approval. You cannot approve your own request." size="lg">
                {dialogError && <Notice tone="danger">{dialogError}</Notice>}
                {repeatedBasic.length > 0 && selectedTemplate && (
                  <Notice tone="info">
                    <p>
                      This template also adds {repeatedBasic.map((item) => componentLabel(item.componentId)).join(", ")}, which
                      pays basic a second time (the monthly basic is already {money(selectedTemplate.basicAmount)}). You can send
                      this salary without it, so the basic is paid once. To stop this for everyone, retire the old template and create one without it.
                    </p>
                    <Button type="button" size="sm" busy={working}
                      onClick={() => void sendSalary(selectedTemplate.components.filter((item) => !repeatedBasic.includes(item)))}>
                      Leave out the repeated basic and submit
                    </Button>
                  </Notice>
                )}
                <Form className="app-form" onSubmit={submitSalaryAssignment} noValidate>
                  <SelectField id="salary-staff" label="Staff member" value={selectedStaffId}
                    onChange={(e) => { setSelectedStaffId(e.target.value); setSalaryErrors((c) => ({ ...c, staff: undefined })); }} error={salaryErrors.staff}
                    options={[{ value: "", label: "Choose staff member" }, ...staff.map((person) => ({ value: person.id, label: person.fullName }))]} />
                  <SelectField id="salary-assignment-template" label="Salary template" value={assignmentDraft.templateId}
                    onChange={(e) => { setRepeatedBasic([]); setAssignmentDraft((current) => ({ ...current, templateId: e.target.value })); setSalaryErrors((c) => ({ ...c, template: undefined })); }} error={salaryErrors.template}
                    options={[{ value: "", label: "Choose template" }, ...templates.map((item) => ({ value: item.templateId, label: `${item.templateName} — ${money(item.basicAmount)}` }))]} />
                  {selectedTemplate && (
                    <p className="eds-field__hint" aria-live="polite">
                      Monthly earnings before deductions: {money(monthlyEarnings(selectedTemplate))} (basic {money(selectedTemplate.basicAmount)} plus the template's components).
                    </p>
                  )}
                  <DateField id="salary-effective-from" label="Effective from" value={assignmentDraft.effectiveFrom}
                    onChange={(e) => { setAssignmentDraft((current) => ({ ...current, effectiveFrom: e.target.value })); setSalaryErrors((c) => ({ ...c, effectiveFrom: undefined })); }} error={salaryErrors.effectiveFrom} required />
                  <TextAreaField id="salary-change-reason" label="Reason for salary change" value={assignmentDraft.reason}
                    onChange={(e) => { setAssignmentDraft((current) => ({ ...current, reason: e.target.value })); setSalaryErrors((c) => ({ ...c, reason: undefined })); }} error={salaryErrors.reason} required rows={2} />
                  <footer className="app-modal__footer"><Button type="button" variant="secondary" onClick={() => setDialog("")}>Cancel</Button><Button type="submit" busy={working}>Submit for approval</Button></footer>
                </Form>
              </Modal>
            </>
          )}

          {activeTab === "run" && (
            <div className="payroll-stack">
              <Panel title="Monthly payroll preview" description="Choose the month, create a draft, check it, then send it for approval."
                action={preview?.status === "DRAFT"
                  ? <Button onClick={() => void runAction("submit")} busy={working} disabled={preview.lines.length === 0}>Submit for approval</Button>
                  : undefined}>
                <div className="app-filter-bar">
                  <TextField id="payroll-month" label="Payroll month" type="month" value={month} onChange={(e) => { setMonth(e.target.value); setPreview(null); setPayslips([]); setMonthError(""); }} />
                  <Button variant={preview ? "secondary" : "primary"} onClick={createDraft} busy={working}>Create draft preview</Button>
                  <Button variant="secondary" onClick={() => void loadPreview()} busy={working} disabled={!preview}>Refresh preview</Button>
                </div>
                {monthNotice}
                {canAny(TENANT_ROUTE_ACTIONS.unpaidLeave) && <p className="app-note">A payroll cannot be sent for approval while unpaid leave of that month is not confirmed. <Link className="app-link" to="/admin/unpaid-leave">Open unpaid leave to confirm</Link></p>}
                {!preview ? <EmptyState title="No payroll preview loaded" description="Choose a month and create a draft to calculate staff pay from approved salary revisions, attendance and leave." /> : <>
                  <div className="kpi-grid app-form">
                    <Kpi label="Run status" value={humanize(preview.status)} icon="clock" showSparkline={false} />
                    <Kpi label="Gross total" value={money(preview.grossTotal)} icon="chart" showSparkline={false} />
                    <Kpi label="Net payable" value={money(preview.netTotal)} icon="check-circle" showSparkline={false} />
                    <Kpi label="Staff lines" value={String(preview.lines.length)} icon="users" showSparkline={false} />
                  </div>
                  <Notice tone="info" inline>{preview.message} Amounts are rounded to whole rupees. Loss of pay uses monthly recurring gross divided by institution working days, rounded to the nearest rupee.</Notice>
                  <DataTable headers={["Staff member", "Attendance", "Basic", "Earnings", "Deductions", "Loss of pay", "Gross", "Net"]} loading={working} empty={preview.lines.length === 0}
                    emptyMessage="No staff lines have an approved salary revision covering this month. Approve salary changes before creating payroll." pagination={false}>
                    {preview.lines.map((line) => <tr key={line.payrollLineId}>
                      <td><strong>{line.staffName}</strong><small>{line.plainBreakdown}</small>{(line.runCreatorPayee || line.currentViewerPayee) && <small className="payroll-warning-line">This line belongs to the run creator or current viewer. A different approver must approve the run.</small>}
                        {line.adjustments.map((adjustment, index) => <small key={`${adjustment.kind}-${adjustment.reason}-${index}`}>{humanize(adjustment.kind)}: {money(adjustment.amount)} · {adjustment.reason}</small>)}</td>
                      <td>{line.presentDays} present · {line.halfDays} half · {line.paidLeaveDays} paid leave · {line.lossOfPayDays} unpaid{line.unpaidOffDays > 0 && ` (${line.unpaidOffDays} off ${line.unpaidOffDays === 1 ? "day" : "days"} between leave days)`}</td>
                      <td>{money(line.basic)}</td><td>{money(line.earnings)}</td><td>{money(line.deductions)}</td>
                      <td>{money(line.lossOfPay)}</td><td>{money(line.gross)}</td><td><strong>{money(line.net)}</strong></td>
                    </tr>)}
                  </DataTable>
                  {preview.status === "DRAFT" && <>
                    <Form className="app-form app-form-divider" onSubmit={addAdjustment}>
                      <h3>Add a reasoned adjustment</h3>
                      <SelectField id="adjustment-staff" label="Staff member" value={adjustmentDraft.lineId}
                        onChange={(e) => setAdjustmentDraft((current) => ({ ...current, lineId: e.target.value }))}
                        options={[{ value: "", label: "Choose staff member" }, ...lineOptions]} />
                      <SelectField id="adjustment-kind" label="Adjustment type" value={adjustmentDraft.kind}
                        onChange={(e) => setAdjustmentDraft((current) => ({ ...current, kind: e.target.value as typeof current.kind }))}
                        options={[{ value: "BONUS", label: "Bonus" }, { value: "ADVANCE_RECOVERY", label: "Advance recovery" }, { value: "ARREARS", label: "Arrears" }]} />
                      <TextField id="adjustment-amount" label="Amount (₹)" type="number" min="1" step="1" value={adjustmentDraft.amount}
                        onChange={(e) => setAdjustmentDraft((current) => ({ ...current, amount: e.target.value }))} required />
                      <TextField id="adjustment-reason" label="Reason" value={adjustmentDraft.reason}
                        onChange={(e) => setAdjustmentDraft((current) => ({ ...current, reason: e.target.value }))} required />
                      <Button type="submit" busy={working}>Add adjustment</Button>
                    </Form>
                  </>}
                  {preview.status === "SUBMITTED" && <Notice tone="warning" inline>
                    Payroll is awaiting a different authorised approver. <Link to="/approvals">Open the Approvals inbox</Link> to review the request.
                  </Notice>}
                  {preview.status === "APPROVED" && <Button onClick={() => void runAction("lock")} busy={working}>Lock approved payroll</Button>}
                  {preview.status === "LOCKED" && <div className="payroll-two-column">
                    <Form className="payroll-form-grid" onSubmit={markPaid}>
                      <h3>Record payment</h3>
                      <TextField id="payment-reference" label="Payment reference" value={paymentDraft.paymentReference}
                        onChange={(e) => setPaymentDraft((current) => ({ ...current, paymentReference: e.target.value }))} required />
                      <DateField id="payment-date" label="Payment date" value={paymentDraft.paymentDate}
                        onChange={(e) => setPaymentDraft((current) => ({ ...current, paymentDate: e.target.value }))} required />
                      <Button type="submit" busy={working}>Mark as paid</Button>
                    </Form>
                    <Form className="payroll-form-grid" onSubmit={requestUnlock}>
                      <h3>Request an unlock</h3>
                      <TextAreaField id="unlock-reason" label="Reason for changing this locked month" value={unlockReason}
                        onChange={(e) => setUnlockReason(e.target.value)} rows={3} required />
                      <Button type="submit" variant="secondary" busy={working}>Submit unlock request</Button>
                    </Form>
                  </div>}
                  {preview.status === "PAID" && <Notice tone="success" inline>Payment is recorded. Any later change requires a new audited unlock request.</Notice>}
                  {(preview.status === "LOCKED" || preview.status === "PAID") && <Button variant="secondary" onClick={() => setTab("payslips")}>Open payslips</Button>}
                </>}
              </Panel>
            </div>
          )}

          {activeTab === "payslips" && (
            <Panel title="Payslips" description="Generate PDFs after locking payroll. Staff members can see only their own payslip in Self-service.">
              {monthPicker}
              {preview && (preview.status === "LOCKED" || preview.status === "PAID") && <Button onClick={generatePayslips} busy={working}>Generate missing payslips</Button>}
              {!preview || !["LOCKED", "PAID"].includes(preview.status) ? <EmptyState title="Payslips are not ready" description="Choose a locked month above. A month is locked after it is approved." /> :
                payslips.length === 0 ? <EmptyState title="No payslips generated yet" description="Generate payslips for this locked month. Each staff member will see only their own file." /> :
                <DataTable headers={["Staff member", "Month", "PDF"]} pagination={false}>
                  {payslips.map((slip) => <tr key={slip.payslipId}><td>{slip.staffName}</td><td>{slip.month}</td><td><Button size="sm" variant="secondary" busy={working} onClick={() => void downloadAdminPayslip(slip)}>Download PDF</Button></td></tr>)}
                </DataTable>}
            </Panel>
          )}

          {activeTab === "bank" && (
            <>
            <Panel title="Bank export" description="Export whole-rupee net payments for a locked month. Every staff row is audited.">
              {monthPicker}
              {!preview || !["LOCKED", "PAID"].includes(preview.status) ? <EmptyState title="Bank export is not ready" description="Choose a locked month above. A month is locked after it is approved." /> :
                <div className="payroll-bank-export">
                  {bankAccounts.some((row)=>row.status==="MISSING")&&<Notice tone="warning" inline>{bankAccounts.filter((row)=>row.status==="MISSING").length} staff member(s) have no approved bank details. They are listed below and will be left out of the CSV, not exported with blank account fields.</Notice>}
                  <Button onClick={exportBank} busy={working}>Download bank CSV</Button>
                </div>}
            </Panel>
            <Panel title="Bank details" description="Only the last four digits are shown here.">
              {bankAccounts.length===0?<EmptyState title="No staff payout accounts to show" description="Choose an institution with active staff assignments to review bank details."/>:
                <DataTable headers={["Staff member","Account holder","Bank","Account number","IFSC","Status"]} pagination={false}>
                  {bankAccounts.map((row)=><tr key={row.staffProfileId}>
                    <td>{row.staffName}</td><td>{row.accountHolderName??"—"}</td><td>{row.bankName??"—"}</td>
                    <td>{row.maskedAccountNumber??"Not on file"}</td><td>{row.ifscCode??"—"}</td>
                    <td>{row.status==="MISSING"?<Badge tone="warning">Bank details missing</Badge>:<Badge tone="success">Available</Badge>}</td>
                  </tr>)}
                </DataTable>}
            </Panel>
            <Panel title="Bank details missing" description="These staff members are excluded from the bank CSV until an approved payout account is on file.">
              {bankAccounts.filter((row)=>row.status==="MISSING").length===0?
                <EmptyState title="No missing bank details" description="Every active staff member has an approved payout account on file."/>:
                <DataTable headers={["Staff member","Staff code","Next step"]} pagination={false}>
                  {bankAccounts.filter((row)=>row.status==="MISSING").map((row)=><tr key={row.staffProfileId}>
                    <td>{row.staffName}</td><td>{row.staffCode}</td>
                    <td><Link to={`${school ? "/school" : "/college"}/staff/${row.staffProfileId}`}>Open staff record</Link></td>
                  </tr>)}
                </DataTable>}
            </Panel>
            </>
          )}
        </>
      )}
    </div>
  );
}
