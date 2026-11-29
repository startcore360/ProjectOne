import { useCallback, useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import {
  Button,
  CheckboxField,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonTable,
  TextField,
} from "../../../design-system/components";
import { staffLeavePolicyService, type CarryForwardPreview, type StaffLeavePolicy, type StaffLeavePolicyInput } from "../api/staffLeavePolicyService";

function PolicyEditor({ policy, onSave }: {
  policy: StaffLeavePolicy;
  onSave: (input: StaffLeavePolicyInput) => Promise<void>;
}) {
  const [draft, setDraft] = useState(policy);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => setDraft(policy), [policy]);

  async function save() {
    setError("");
    const entitlement = draft.daysPerMonth !== null ? draft.daysPerMonth : draft.daysPerYear;
    const halfDayValues = [entitlement, draft.carryForwardLimit, draft.documentRequiredAfterDays]
      .filter((value): value is number => value !== null);
    if (entitlement === null || !Number.isFinite(entitlement) || entitlement < 0
        || !Number.isInteger(draft.leaveYearStartMonth) || draft.leaveYearStartMonth < 1 || draft.leaveYearStartMonth > 12
        || draft.carryForwardLimit < 0 || (draft.documentRequiredAfterDays !== null && draft.documentRequiredAfterDays < 0) || halfDayValues.some((value) => !Number.isInteger(value * 2))) {
      setError("Policy values must be non-negative half-day increments, with a leave-year start month from 1 to 12. Correct the values and retry, or contact your Admin.");
      return;
    }
    setSaving(true);
    try {
      const input: StaffLeavePolicyInput = {
        leaveTypeId: draft.leaveTypeId,
        staffCategory: draft.staffCategory,
        daysPerYear: draft.daysPerYear,
        daysPerMonth: draft.daysPerMonth,
        leaveYearStartMonth: draft.leaveYearStartMonth,
        carryForwardLimit: draft.carryForwardLimit,
        encashmentAllowed: draft.encashmentAllowed,
        canGoNegative: draft.canGoNegative,
        documentRequiredAfterDays: draft.documentRequiredAfterDays,
        halfDayAllowed: draft.halfDayAllowed,
        countWeekends: draft.countWeekends,
        countHolidays: draft.countHolidays,
      };
      await onSave(input);
    } catch {
      setError("This policy could not be saved. Check the entitlement and limits, then retry; contact your Admin or EDU 360 support if it continues.");
    } finally {
      setSaving(false);
    }
  }

  const basis = draft.daysPerMonth !== null ? "MONTH" : "YEAR";
  const setNumber = (field: "daysPerYear" | "daysPerMonth" | "carryForwardLimit" | "leaveYearStartMonth" | "documentRequiredAfterDays", value: string) => {
    setDraft((current) => ({
      ...current,
      [field]: value === ""
        ? (field === "carryForwardLimit" || field === "leaveYearStartMonth" ? 0 : null)
        : Number(value),
    } as StaffLeavePolicy));
  };

  return (
    <Panel title={policy.leaveName + " · " + policy.staffCategory.replaceAll("_", " ").toLowerCase()}
      description={policy.plainLanguagePreview}>
      {error && <Notice tone="danger" inline>{error}</Notice>}
      <div className="app-grid app-grid--2">
        <SelectField id={"basis-" + policy.policyId} label="Entitlement basis" value={basis}
          onChange={(event) => setDraft((current) => ({
            ...current,
            daysPerYear: event.target.value === "YEAR" ? (current.daysPerYear ?? 0) : null,
            daysPerMonth: event.target.value === "MONTH" ? (current.daysPerMonth ?? 0) : null,
          }))}
          options={[{ value: "YEAR", label: "Days per year" }, { value: "MONTH", label: "Days per month" }]} />
        {basis === "YEAR" ? (
          <TextField id={"days-year-" + policy.policyId} label="Days per year" type="number" min="0" step="0.5"
            value={draft.daysPerYear ?? ""} onChange={(event) => setNumber("daysPerYear", event.target.value)} />
        ) : (
          <TextField id={"days-month-" + policy.policyId} label="Days per month" type="number" min="0" step="0.5"
            value={draft.daysPerMonth ?? ""} onChange={(event) => setNumber("daysPerMonth", event.target.value)} />
        )}
        <TextField id={"year-start-" + policy.policyId} label="Leave year start month (1–12)" type="number"
          min="1" max="12" value={draft.leaveYearStartMonth}
          onChange={(event) => setNumber("leaveYearStartMonth", event.target.value)} />
        <TextField id={"carry-" + policy.policyId} label="Carry-forward limit (days)" type="number"
          min="0" step="0.5" value={draft.carryForwardLimit}
          onChange={(event) => setNumber("carryForwardLimit", event.target.value)} />
        <TextField id={"document-" + policy.policyId} label="Document required after (days)" type="number"
          min="0" step="0.5" value={draft.documentRequiredAfterDays ?? ""}
          onChange={(event) => setNumber("documentRequiredAfterDays", event.target.value)} />
      </div>
      <div className="app-grid app-grid--2">
        <CheckboxField id={"half-" + policy.policyId} label="Allow half-day leave"
          checked={draft.halfDayAllowed} onChange={(event) => setDraft((v) => ({ ...v, halfDayAllowed: event.target.checked }))} />
        <CheckboxField id={"weekends-" + policy.policyId} label="Count weekends"
          checked={draft.countWeekends} onChange={(event) => setDraft((v) => ({ ...v, countWeekends: event.target.checked }))} />
        <CheckboxField id={"holidays-" + policy.policyId} label="Count holidays"
          checked={draft.countHolidays} onChange={(event) => setDraft((v) => ({ ...v, countHolidays: event.target.checked }))} />
        <CheckboxField id={"encash-" + policy.policyId} label="Allow encashment"
          checked={draft.encashmentAllowed} onChange={(event) => setDraft((v) => ({ ...v, encashmentAllowed: event.target.checked }))} />
        <CheckboxField id={"negative-" + policy.policyId} label="Allow negative balance"
          checked={draft.canGoNegative} onChange={(event) => setDraft((v) => ({ ...v, canGoNegative: event.target.checked }))} />
      </div>
      <Button onClick={() => void save()} disabled={saving}>{saving ? "Saving…" : "Save policy"}</Button>
    </Panel>
  );
}

export default function StaffLeavePolicyPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const { institutionId = "" } = useParams<{ institutionId: string }>();
  const [policies, setPolicies] = useState<StaffLeavePolicy[]>([]);
  const [loading, setLoading] = useState(true);
  const [denied, setDenied] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [leaveYear, setLeaveYear] = useState(new Date().getFullYear() - 1);
  const [preview, setPreview] = useState<CarryForwardPreview | null>(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [applyLoading, setApplyLoading] = useState(false);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId) { setError("Institution context is missing. Return to the institution page or contact your Admin."); setLoading(false); return; }
    setLoading(true); setDenied(false); setError("");
    try {
      const result = await staffLeavePolicyService.list(tenantId, institutionId);
      setPolicies(result.data);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "You do not have access to manage leave policies. Ask your Admin to grant the correct role access, or contact EDU 360 support."
        : "Leave policies could not be loaded. Refresh the page; if the problem continues, contact your Admin or EDU 360 support.");
    } finally { setLoading(false); }
  }, [tenantId, institutionId]);

  useEffect(() => { void load(); }, [load]);

  async function save(input: StaffLeavePolicyInput) {
    await staffLeavePolicyService.save(tenantId, institutionId, input);
    setSuccess("The leave policy was saved. New requests and accrual runs will use the updated settings; contact your Admin if the preview looks incorrect.");
    await load();
  }

  async function showPreview() {
    setPreviewLoading(true); setError(""); setSuccess(""); setPreview(null);
    try {
      const result = await staffLeavePolicyService.previewCarryForward(tenantId, institutionId, leaveYear);
      setPreview(result.data);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "You are not allowed to preview carry-forward. Ask your Admin to review access, or contact EDU 360 support."
        : "The carry-forward preview could not be calculated. Check the leave year and retry, or contact your Admin.");
    } finally { setPreviewLoading(false); }
  }

  async function applyPreview() {
    if (!preview) return;
    setApplyLoading(true); setError(""); setSuccess("");
    try {
      const result = await staffLeavePolicyService.applyCarryForward(tenantId, institutionId, leaveYear);
      setPreview(result.data);
      setSuccess(result.data.message + " If a balance looks incorrect, contact your Admin or EDU 360 support.");
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "You are not allowed to apply carry-forward. Ask your Admin to review your access, or contact EDU 360 support."
        : "Carry-forward was not applied. The preview remains available; review the leave year and contact your Admin or EDU 360 support before retrying.");
    } finally { setApplyLoading(false); }
  }

  return (
    <div className="app-page">
      <PageHeader title="Staff leave policies"
        description="Set leave entitlements for teaching, non-teaching and contract staff. School and college teams use the same policy controls." />
      {success && <Notice tone="success" inline>{success}</Notice>}
      {error && <Notice tone="danger" inline>{error}</Notice>}
      {loading ? <SkeletonTable rows={6} columns={4} /> : denied ? null : policies.length === 0 ? (
        <EmptyState title="No leave policies are configured."
          description="Create active staff leave types and configure a policy for each staff category. Contact your Admin or EDU 360 support if you need help." />
      ) : (
        <div className="app-stack">
          {policies.map((policy) => (
            <PolicyEditor key={policy.policyId} policy={policy} onSave={save} />
          ))}
        </div>
      )}
      <Panel title="Year-end carry-forward" description="Preview eligible unused days and forfeitures before applying credits to the next leave year.">
        <div className="app-inline-form">
          <TextField id="carry-forward-year" label="Source leave year" type="number" min="2000" max="2199"
            value={leaveYear} onChange={(event) => setLeaveYear(Number(event.target.value))} />
          <Button variant="secondary" onClick={() => void showPreview()} disabled={previewLoading || !tenantId || !institutionId}>
            {previewLoading ? "Calculating…" : "Preview carry-forward"}
          </Button>
        </div>
        {preview && (
          <div className="app-stack">
            <Notice tone="info" inline>{preview.message}</Notice>
            <div className="kpi-grid">
              <div><strong>{preview.staffCount}</strong><div>Staff members</div></div>
              <div><strong>{preview.carryForwardDays}</strong><div>Days to carry forward</div></div>
              <div><strong>{preview.daysForfeited}</strong><div>Days above the limit</div></div>
            </div>
            <Button onClick={() => void applyPreview()} disabled={applyLoading}>
              {applyLoading ? "Applying…" : "Apply reviewed carry-forward"}
            </Button>
          </div>
        )}
      </Panel>
    </div>
  );
}
