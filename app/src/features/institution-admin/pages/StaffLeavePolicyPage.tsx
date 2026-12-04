import { useCallback, useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import {
  Badge,
  Button,
  CheckboxField,
  DataTable,
  EmptyState,
  Modal,
  Notice,
  PageHeader,
  Panel,
  SearchBox,
  SelectField,
  Tabs,
  SkeletonTable,
  TextField,
} from "../../../design-system/components";
import { staffLeavePolicyService, type CarryForwardPreview, type StaffLeavePolicy, type StaffLeavePolicyInput, type StaffLeaveType, type StaffLeaveTypeCreateInput } from "../api/staffLeavePolicyService";

/** The internal code is made from the name: "Special leave" becomes SPECIAL_LEAVE. The admin never types it. */
const codeFromName = (name: string) => name.trim().toUpperCase().replace(/[^A-Z]+/g, "_").replace(/^_+|_+$/g, "").slice(0, 30);

const CATEGORY_ORDER = ["TEACHING", "NON_TEACHING", "CONTRACT"];
const entitlementText = (policy: StaffLeavePolicy) => policy.daysPerMonth !== null
  ? `${policy.daysPerMonth} ${policy.daysPerMonth === 1 ? "day" : "days"} a month`
  : `${policy.daysPerYear ?? 0} ${policy.daysPerYear === 1 ? "day" : "days"} a year`;

function PolicyEditor({ policy, onSave, onDone }: {
  policy: StaffLeavePolicy;
  onSave: (input: StaffLeavePolicyInput) => Promise<void>;
  onDone: () => void;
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
      onDone();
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
    <div className="app-policy__body">
      {error && <Notice tone="danger" inline>{error}</Notice>}
      <h4 className="app-policy__heading">Days allowed</h4>
      <div className="app-policy__grid">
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
      <h4 className="app-policy__heading">Rules for using it</h4>
      <div className="app-policy__checks">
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
      <footer className="app-modal__footer">
        <Button variant="secondary" onClick={onDone} disabled={saving}>Cancel</Button>
        <Button onClick={() => void save()} disabled={saving}>{saving ? "Saving…" : "Save policy"}</Button>
      </footer>
    </div>
  );
}

export default function StaffLeavePolicyPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const { institutionId = "" } = useParams<{ institutionId: string }>();
  const [policies, setPolicies] = useState<StaffLeavePolicy[]>([]);
  const [leaveTypes, setLeaveTypes] = useState<StaffLeaveType[]>([]);
  const [typeName, setTypeName] = useState("");
  const [typeTracksBalance, setTypeTracksBalance] = useState(true);
  const [typeIsLossOfPay, setTypeIsLossOfPay] = useState(false);
  const [typeSaving, setTypeSaving] = useState(false);
  const [editing, setEditing] = useState<StaffLeavePolicy | null>(null);
  const [tab, setTab] = useState("rules");
  const [categoryFilter, setCategoryFilter] = useState("");
  const [query, setQuery] = useState("");
  const [typeNameDrafts, setTypeNameDrafts] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(true);
  const [denied, setDenied] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [leaveYear, setLeaveYear] = useState(new Date().getFullYear() - 1);
  const [preview, setPreview] = useState<CarryForwardPreview | null>(null);
  // FE-LEAVE-001: remember which institution and year the preview was for; it only counts while they still match.
  const [previewKey, setPreviewKey] = useState("");
  const previewCurrent = previewKey === `${institutionId}|${leaveYear}`;
  const [previewLoading, setPreviewLoading] = useState(false);
  const [applyLoading, setApplyLoading] = useState(false);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId) { setError("Institution context is missing. Return to the institution page or contact your Admin."); setLoading(false); return; }
    setLoading(true); setDenied(false); setError("");
    try {
      const [result, typeResult] = await Promise.all([
        staffLeavePolicyService.list(tenantId, institutionId),
        staffLeavePolicyService.listLeaveTypes(tenantId, institutionId),
      ]);
      setPolicies(result.data);
      setLeaveTypes(typeResult.data);
      setTypeNameDrafts(Object.fromEntries(typeResult.data.map((item) => [item.leaveTypeId, item.leaveName])));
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

  async function createLeaveType() {
    const input: StaffLeaveTypeCreateInput = {
      leaveCode: codeFromName(typeName),
      leaveName: typeName.trim(),
      tracksBalance: typeIsLossOfPay ? false : typeTracksBalance,
      isLossOfPay: typeIsLossOfPay,
    };
    if (!/^[A-Z_]{2,30}$/.test(input.leaveCode) || !input.leaveName || input.leaveName.length > 60) {
      setError("Enter a leave name of up to 60 characters, using letters (for example Special leave).");
      return;
    }
    setTypeSaving(true); setError(""); setSuccess("");
    try {
      await staffLeavePolicyService.createLeaveType(tenantId, institutionId, input);
      setTypeName(""); setTypeTracksBalance(true); setTypeIsLossOfPay(false);
      setSuccess("The leave type was added with zero-entitlement safe policies for teaching, non-teaching and contract staff. Configure each policy before using it; contact your Admin if the defaults are unexpected.");
      await load();
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "You are not allowed to add leave types. Ask your Admin to review access, or contact EDU 360 support."
        : "The leave type could not be added. A type with a very similar name may already exist. Try a different name, or contact your Admin.");
    } finally { setTypeSaving(false); }
  }

  async function renameLeaveType(item: StaffLeaveType) {
    const leaveName = (typeNameDrafts[item.leaveTypeId] ?? "").trim();
    if (!leaveName || leaveName.length > 60) {
      setError("Enter a leave type name between 1 and 60 characters, then retry or contact your Admin.");
      return;
    }
    setTypeSaving(true); setError(""); setSuccess("");
    try {
      await staffLeavePolicyService.renameLeaveType(tenantId, institutionId, item.leaveTypeId, leaveName);
      setSuccess("The leave type name was updated. Existing leave history remains unchanged; contact your Admin if the name is incorrect.");
      await load();
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "You are not allowed to rename leave types. Ask your Admin to review access, or contact EDU 360 support."
        : "The leave type name could not be updated. Retry or contact your Admin.");
    } finally { setTypeSaving(false); }
  }

  async function deactivateLeaveType(item: StaffLeaveType) {
    setTypeSaving(true); setError(""); setSuccess("");
    try {
      await staffLeavePolicyService.deactivateLeaveType(tenantId, institutionId, item.leaveTypeId);
      setSuccess("The leave type was deactivated. New requests and accruals are stopped; past leave requests and balances are retained. Contact your Admin if this was unexpected.");
      await load();
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "You are not allowed to deactivate leave types. Ask your Admin to review access, or contact EDU 360 support."
        : "The leave type could not be deactivated. Retry or contact your Admin.");
    } finally { setTypeSaving(false); }
  }

  async function showPreview() {
    setPreviewLoading(true); setError(""); setSuccess(""); setPreview(null);
    try {
      const result = await staffLeavePolicyService.previewCarryForward(tenantId, institutionId, leaveYear);
      setPreview(result.data);
      setPreviewKey(`${institutionId}|${leaveYear}`);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "You are not allowed to preview carry-forward. Ask your Admin to review access, or contact EDU 360 support."
        : "The carry-forward preview could not be calculated. Check the leave year and retry, or contact your Admin.");
    } finally { setPreviewLoading(false); }
  }

  async function applyPreview() {
    if (!preview || !previewCurrent) { setError("The institution or leave year changed after the preview. Preview again before applying."); return; }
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

  const categories = Array.from(new Set(policies.map((policy) => policy.staffCategory)));
  const categoryLabel = (value: string) => value === "NON_TEACHING" ? "Non-teaching" : value.replaceAll("_", " ").toLowerCase().replace(/^./, (c) => c.toUpperCase());
  const needle = query.trim().toLowerCase();
  const orderedCategories = [...categories].sort((a, b) => (CATEGORY_ORDER.indexOf(a) + 1 || 99) - (CATEGORY_ORDER.indexOf(b) + 1 || 99));
  const shownCategories = categoryFilter ? [categoryFilter] : orderedCategories;
  // One row per leave type, one column per staff category.
  const leaveTypeRows = Array.from(policies.reduce((rows, policy) => {
    if (needle && !policy.leaveName.toLowerCase().includes(needle)) return rows;
    const row = rows.get(policy.leaveName) ?? new Map<string, StaffLeavePolicy>();
    row.set(policy.staffCategory, policy);
    rows.set(policy.leaveName, row);
    return rows;
  }, new Map<string, Map<string, StaffLeavePolicy>>()));

  return (
    <div className="app-page">
      <PageHeader title="Staff leave policies"
        description="Set how many leave days each kind of staff gets, and the rules for using them." />
      {success && <Notice tone="success" inline>{success}</Notice>}
      {error && <Notice tone="danger" inline>{error}</Notice>}
      <Tabs ariaLabel="Leave policy sections" activeId={tab} onChange={setTab} items={[
        { id: "rules", label: "Leave rules", count: policies.length },
        { id: "types", label: "Leave types", count: leaveTypes.length },
        { id: "yearend", label: "Year-end" },
      ]} />

      {tab === "rules" && (
        <>
          <Notice tone="info" inline>
            Rules follow each person's staff category (Teaching, Non-teaching or Contract). If a request says &ldquo;Set the staff category first&rdquo;, open that person in Staff and set it.
          </Notice>
          {loading ? <SkeletonTable rows={6} columns={4} /> : denied ? null : policies.length === 0 ? (
            <EmptyState title="No leave policies are configured."
              description="Create active staff leave types and configure a policy for each staff category. Contact your Admin or EDU 360 support if you need help." />
          ) : (
            <Panel title="Leave rules" description="How many days each kind of staff gets for each leave type. Choose Edit to change one.">
              <div className="app-filter-bar" role="search">
                <SearchBox label="Search" value={query} onChange={setQuery} placeholder="Search leave type" />
                <SelectField id="policy-category-filter" label="Staff category" value={categoryFilter}
                  onChange={(event) => setCategoryFilter(event.target.value)}
                  options={[{ value: "", label: "All categories" }, ...categories.map((value) => ({ value, label: categoryLabel(value) }))]} />
              </div>
              <DataTable pagination={false} ariaLabel="Leave rules by leave type and staff category"
                headers={["Leave type", ...shownCategories.map(categoryLabel)]}
                empty={leaveTypeRows.length === 0} emptyMessage="No leave type matches your search.">
                {leaveTypeRows.map(([leaveName, byCategory]) => (
                  <tr key={leaveName}>
                    <td><strong>{leaveName}</strong></td>
                    {shownCategories.map((category) => {
                      const policy = byCategory.get(category);
                      return (
                        <td key={category}>
                          {policy ? (
                            <span className="app-rule-cell">
                              <span>{entitlementText(policy)}</span>
                              <Button size="sm" variant="secondary" onClick={() => setEditing(policy)}
                                aria-label={`Edit ${leaveName} for ${categoryLabel(category)} staff`}>Edit</Button>
                            </span>
                          ) : "—"}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </DataTable>
            </Panel>
          )}
        </>
      )}

      {tab === "types" && (
        <>
          <Panel title="Add a leave type" description="For example Special leave. Stopping a type later never deletes past leave or balances.">
            <div className="app-policy__row">
              <TextField id="new-leave-name" label="New leave name" value={typeName}
                onChange={(event) => setTypeName(event.target.value)}
                maxLength={60} placeholder="Special leave" />
            </div>
            <div className="app-policy__checks">
              <CheckboxField id="new-leave-tracks-balance" label="Tracks a leave balance"
                checked={typeIsLossOfPay ? false : typeTracksBalance}
                disabled={typeIsLossOfPay}
                onChange={(event) => setTypeTracksBalance(event.target.checked)} />
              <CheckboxField id="new-leave-loss-of-pay" label="Loss-of-pay leave"
                checked={typeIsLossOfPay}
                onChange={(event) => { setTypeIsLossOfPay(event.target.checked); if (event.target.checked) setTypeTracksBalance(false); }} />
            </div>
            <div className="app-policy__actions">
              <Button onClick={() => void createLeaveType()} disabled={typeSaving || !tenantId || !institutionId}>
                {typeSaving ? "Saving…" : "Add leave type"}
              </Button>
            </div>
          </Panel>
          <Panel title="Your leave types" description="Rename a type or stop it. Stopped types keep their history.">
            {leaveTypes.length === 0 ? (
              <EmptyState title="No staff leave types found." description="Add a leave type above or contact your Admin if standard types are missing." />
            ) : (
              <div className="app-leave-types">
                {leaveTypes.map((item) => (
                  <div key={item.leaveTypeId} className="app-leave-type">
                    <div className="app-leave-type__id">
                      <span className="app-leave-type__badges">
                        <Badge tone={item.status === "ACTIVE" ? "success" : "neutral"}>{item.status === "ACTIVE" ? "Active" : "Retired"}</Badge>
                        <Badge tone="neutral">{item.isDefault ? "Standard" : "Custom"}</Badge>
                      </span>
                    </div>
                    <TextField id={"leave-name-" + item.leaveTypeId} label="Leave type name"
                      value={typeNameDrafts[item.leaveTypeId] ?? item.leaveName}
                      onChange={(event) => setTypeNameDrafts((current) => ({ ...current, [item.leaveTypeId]: event.target.value }))} />
                    <div className="app-leave-type__actions">
                      <Button variant="secondary" onClick={() => void renameLeaveType(item)} disabled={typeSaving}>
                        Save name
                      </Button>
                      {item.status === "ACTIVE" ? (
                        <Button variant="danger" onClick={() => void deactivateLeaveType(item)} disabled={typeSaving}>
                          Deactivate
                        </Button>
                      ) : <span className="app-policy__note">Retired. History is kept.</span>}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Panel>
        </>
      )}

      <Modal isOpen={Boolean(editing)} onClose={() => setEditing(null)} size="lg"
        title={editing ? `${editing.leaveName} · ${categoryLabel(editing.staffCategory)} staff` : "Leave rule"}
        description={editing?.plainLanguagePreview}>
        {editing && <PolicyEditor key={editing.policyId} policy={editing} onSave={save} onDone={() => setEditing(null)} />}
      </Modal>

      {tab === "yearend" && (
        <Panel title="Year-end carry-forward" description="Preview the unused days that carry into the next leave year, and the days lost above the limit. Nothing changes until you apply.">
          <div className="app-policy__yearend">
            <TextField id="carry-forward-year" label="Source leave year" type="number" min="2000" max="2199"
              value={leaveYear} onChange={(event) => setLeaveYear(Number(event.target.value))} />
            <Button variant="secondary" onClick={() => void showPreview()} disabled={previewLoading || !tenantId || !institutionId}>
              {previewLoading ? "Calculating…" : "Preview carry-forward"}
            </Button>
          </div>
          {preview && previewCurrent && (
            <div className="app-stack">
              <Notice tone="info" inline>{preview.message}</Notice>
              <div className="kpi-grid">
                <div><strong>{preview.staffCount}</strong><div>Staff members</div></div>
                <div><strong>{preview.carryForwardDays}</strong><div>Days to carry forward</div></div>
                <div><strong>{preview.daysForfeited}</strong><div>Days above the limit</div></div>
              </div>
              <div className="app-policy__actions">
                <Button onClick={() => void applyPreview()} disabled={applyLoading}>
                  {applyLoading ? "Applying…" : "Apply reviewed carry-forward"}
                </Button>
              </div>
            </div>
          )}
        </Panel>
      )}
    </div>
  );
}
