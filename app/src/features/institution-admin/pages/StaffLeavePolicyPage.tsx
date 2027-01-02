import { useCallback, useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { useConfirm, useInstitutions } from "../../../hooks";
import {
  Badge,
  Button,
  CheckboxField,
  DataTable,
  EmptyState,
  MetricCard,
  Modal,
  Notice,
  PageHeader,
  Panel,
  SearchBox,
  SelectField,
  Tabs,
  SkeletonTable,
  TextField,
  toast,
} from "../../../design-system/components";
import LeaveDayRulePanel from "../components/LeaveDayRulePanel";
import {
  staffLeavePolicyService,
  type CarryForwardPreview,
  type StaffLeavePolicy,
  type StaffLeavePolicyInput,
  type StaffLeaveType,
  type StaffLeaveTypeCreateInput,
} from "../api/staffLeavePolicyService";

/** The internal code is made from the name: "Special leave" becomes SPECIAL_LEAVE. The admin never types it. */
const codeFromName = (name: string) =>
  name
    .trim()
    .toUpperCase()
    .replace(/[^A-Z]+/g, "_")
    .replace(/^_+|_+$/g, "")
    .slice(0, 30);

const CATEGORY_ORDER = ["TEACHING", "NON_TEACHING", "CONTRACT"];
const entitlementText = (policy: StaffLeavePolicy) =>
  policy.daysPerMonth !== null
    ? `${policy.daysPerMonth} ${policy.daysPerMonth === 1 ? "day" : "days"} a month`
    : `${policy.daysPerYear ?? 0} ${policy.daysPerYear === 1 ? "day" : "days"} a year`;

type PolicyErrors = Partial<Record<"entitlement" | "startMonth" | "carry" | "document", string>>;
const text = (value: number | null | undefined) => (value === null || value === undefined ? "" : String(value));
const isHalfDay = (value: number) => Number.isInteger(value * 2);

function PolicyEditor({
  policy,
  onSave,
  onDone,
}: {
  policy: StaffLeavePolicy;
  onSave: (input: StaffLeavePolicyInput) => Promise<void>;
  onDone: () => void;
}) {
  const [draft, setDraft] = useState(policy);
  // The basis is its own choice. Typing in or clearing a number never changes it.
  const [basis, setBasis] = useState<"YEAR" | "MONTH">(policy.daysPerMonth !== null ? "MONTH" : "YEAR");
  const [yearText, setYearText] = useState(text(policy.daysPerYear));
  const [monthText, setMonthText] = useState(text(policy.daysPerMonth));
  const [startText, setStartText] = useState(text(policy.leaveYearStartMonth));
  const [carryText, setCarryText] = useState(text(policy.carryForwardLimit));
  const [docText, setDocText] = useState(text(policy.documentRequiredAfterDays));
  const [errors, setErrors] = useState<PolicyErrors>({});
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => {
    setDraft(policy);
    setBasis(policy.daysPerMonth !== null ? "MONTH" : "YEAR");
    setYearText(text(policy.daysPerYear));
    setMonthText(text(policy.daysPerMonth));
    setStartText(text(policy.leaveYearStartMonth));
    setCarryText(text(policy.carryForwardLimit));
    setDocText(text(policy.documentRequiredAfterDays));
    setErrors({});
    setError("");
  }, [policy]);

  const clearError = (field: keyof PolicyErrors) => setErrors((current) => ({ ...current, [field]: undefined }));

  async function save() {
    setError("");
    const found: PolicyErrors = {};
    const entitlementText = basis === "YEAR" ? yearText : monthText;
    const entitlement = entitlementText.trim() === "" ? null : Number(entitlementText);
    if (entitlement === null || !Number.isFinite(entitlement)) {
      found.entitlement = basis === "YEAR" ? "Enter the days given each year. Use 0 for none." : "Enter the days given each month. Use 0 for none.";
    } else if (entitlement < 0) {
      found.entitlement = "Days cannot be below 0.";
    } else if (!isHalfDay(entitlement)) {
      found.entitlement = "Use whole or half days, for example 1 or 1.5.";
    } else if (basis === "MONTH" && entitlement > 31) {
      found.entitlement = "A month has at most 31 days. Use days per year for a larger amount.";
    } else if (basis === "YEAR" && entitlement > 366) {
      found.entitlement = "A year has at most 366 days.";
    }
    const start = startText.trim() === "" ? null : Number(startText);
    if (start === null || !Number.isInteger(start) || start < 1 || start > 12) {
      found.startMonth = "Enter a month number from 1 (January) to 12 (December).";
    }
    const carry = carryText.trim() === "" ? 0 : Number(carryText);
    if (!Number.isFinite(carry) || carry < 0) found.carry = "Enter 0 or more days.";
    else if (!isHalfDay(carry)) found.carry = "Use whole or half days, for example 2 or 2.5.";
    const doc = docText.trim() === "" ? null : Number(docText);
    if (doc !== null && (!Number.isFinite(doc) || doc < 0)) found.document = "Enter 0 or more days, or leave empty.";
    else if (doc !== null && !isHalfDay(doc)) found.document = "Use whole or half days, for example 2 or 2.5.";
    setErrors(found);
    if (Object.keys(found).length > 0) {
      setError("Some values need fixing. Check the fields marked in red.");
      return;
    }
    setSaving(true);
    try {
      const input: StaffLeavePolicyInput = {
        leaveTypeId: draft.leaveTypeId,
        staffCategory: draft.staffCategory,
        daysPerYear: basis === "YEAR" ? entitlement : null,
        daysPerMonth: basis === "MONTH" ? entitlement : null,
        leaveYearStartMonth: start as number,
        carryForwardLimit: carry,
        encashmentAllowed: draft.encashmentAllowed,
        canGoNegative: draft.canGoNegative,
        documentRequiredAfterDays: doc,
        halfDayAllowed: draft.halfDayAllowed,
        countWeekends: draft.countWeekends,
        countHolidays: draft.countHolidays,
      };
      await onSave(input);
      onDone();
    } catch (cause) {
      // Show the server's own reason (for example "this leave type does not track a balance"), not a vague one.
      setError(getApiErrorMessage(cause));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="app-policy__body">
      {error && (
        <Notice tone="danger" inline>
          {error}
        </Notice>
      )}
      <h4 className="app-policy__heading">Days allowed</h4>
      <div className="app-policy__grid">
        <SelectField
          id={"basis-" + policy.policyId}
          label="Entitlement basis"
          value={basis}
          onChange={(event) => {
            setBasis(event.target.value as "YEAR" | "MONTH");
            clearError("entitlement");
          }}
          options={[
            { value: "YEAR", label: "Days per year" },
            { value: "MONTH", label: "Days per month" },
          ]}
        />
        {basis === "YEAR" ? (
          <TextField
            id={"days-year-" + policy.policyId}
            label="Days per year"
            type="number"
            min="0"
            step="0.5"
            value={yearText}
            error={errors.entitlement}
            onChange={(event) => {
              setYearText(event.target.value);
              clearError("entitlement");
            }}
          />
        ) : (
          <TextField
            id={"days-month-" + policy.policyId}
            label="Days per month"
            type="number"
            min="0"
            step="0.5"
            value={monthText}
            error={errors.entitlement}
            onChange={(event) => {
              setMonthText(event.target.value);
              clearError("entitlement");
            }}
          />
        )}
        <TextField
          id={"year-start-" + policy.policyId}
          label="Leave year start month (1–12)"
          type="number"
          min="1"
          max="12"
          value={startText}
          error={errors.startMonth}
          onChange={(event) => {
            setStartText(event.target.value);
            clearError("startMonth");
          }}
        />
        <TextField
          id={"carry-" + policy.policyId}
          label="Carry-forward limit (days)"
          type="number"
          min="0"
          step="0.5"
          value={carryText}
          error={errors.carry}
          onChange={(event) => {
            setCarryText(event.target.value);
            clearError("carry");
          }}
        />
        <TextField
          id={"document-" + policy.policyId}
          label="Document required after (days)"
          type="number"
          min="0"
          step="0.5"
          value={docText}
          error={errors.document}
          hint="Leave empty if no document is ever needed."
          onChange={(event) => {
            setDocText(event.target.value);
            clearError("document");
          }}
        />
      </div>
      <h4 className="app-policy__heading">Rules for using it</h4>
      <div className="app-policy__checks">
        <CheckboxField
          id={"half-" + policy.policyId}
          label="Allow half-day leave"
          checked={draft.halfDayAllowed}
          onChange={(event) => setDraft((v) => ({ ...v, halfDayAllowed: event.target.checked }))}
        />
        <CheckboxField
          id={"weekends-" + policy.policyId}
          label="Count weekends"
          checked={draft.countWeekends}
          onChange={(event) => setDraft((v) => ({ ...v, countWeekends: event.target.checked }))}
        />
        <CheckboxField
          id={"holidays-" + policy.policyId}
          label="Count holidays"
          checked={draft.countHolidays}
          onChange={(event) => setDraft((v) => ({ ...v, countHolidays: event.target.checked }))}
        />
        <CheckboxField
          id={"encash-" + policy.policyId}
          label="Allow encashment"
          checked={draft.encashmentAllowed}
          onChange={(event) => setDraft((v) => ({ ...v, encashmentAllowed: event.target.checked }))}
        />
        <CheckboxField
          id={"negative-" + policy.policyId}
          label="Allow negative balance"
          checked={draft.canGoNegative}
          onChange={(event) => setDraft((v) => ({ ...v, canGoNegative: event.target.checked }))}
        />
      </div>
      <footer className="app-modal__footer">
        <Button variant="secondary" onClick={onDone} disabled={saving}>
          Cancel
        </Button>
        <Button onClick={() => void save()} disabled={saving}>
          {saving ? "Saving…" : "Save policy"}
        </Button>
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
  const { confirm, dialog: confirmDialog } = useConfirm();
  const { institutions } = useInstitutions(tenantId, { enabled: Boolean(tenantId && institutionId) });
  const institutionName = institutions.find((item) => item.institutionId === institutionId)?.institutionName;
  const [leaveYear, setLeaveYear] = useState(new Date().getFullYear() - 1);
  const [preview, setPreview] = useState<CarryForwardPreview | null>(null);
  // FE-LEAVE-001: remember which institution and year the preview was for; it only counts while they still match.
  const [previewKey, setPreviewKey] = useState("");
  const previewCurrent = previewKey === `${institutionId}|${leaveYear}`;
  const [previewLoading, setPreviewLoading] = useState(false);
  const [applyLoading, setApplyLoading] = useState(false);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId) {
      setError(
        "Institution context is missing. Return to the institution page or contact your Admin.",
      );
      setLoading(false);
      return;
    }
    setLoading(true);
    setDenied(false);
    setError("");
    try {
      const [result, typeResult] = await Promise.all([
        staffLeavePolicyService.list(tenantId, institutionId),
        staffLeavePolicyService.listLeaveTypes(tenantId, institutionId),
      ]);
      setPolicies(result.data);
      setLeaveTypes(typeResult.data);
      setTypeNameDrafts(
        Object.fromEntries(typeResult.data.map((item) => [item.leaveTypeId, item.leaveName])),
      );
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(
        status === 403
          ? "You do not have access to manage leave policies. Ask your Admin to grant the correct role access, or contact EDU 360 support."
          : "Leave policies could not be loaded. Refresh the page; if the problem continues, contact your Admin or EDU 360 support.",
      );
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId]);

  useEffect(() => {
    void load();
  }, [load]);

  async function save(input: StaffLeavePolicyInput) {
    await staffLeavePolicyService.save(tenantId, institutionId, input);
    toast.success("Leave rule saved", "New leave requests use it from now on.");
    await load();
  }

  async function createLeaveType() {
    const input: StaffLeaveTypeCreateInput = {
      leaveCode: codeFromName(typeName),
      leaveName: typeName.trim(),
      tracksBalance: typeIsLossOfPay ? false : typeTracksBalance,
      isLossOfPay: typeIsLossOfPay,
    };
    if (
      !/^[A-Z_]{2,30}$/.test(input.leaveCode) ||
      !input.leaveName ||
      input.leaveName.length > 60
    ) {
      setError(
        "Enter a leave name of up to 60 characters, using letters (for example Special leave).",
      );
      return;
    }
    // The server compares the hidden code, which ignores digits and symbols.
    const clash = leaveTypes.find(
      (item) =>
        item.leaveName.trim().toLowerCase() === input.leaveName.toLowerCase() ||
        item.leaveCode === input.leaveCode,
    );
    if (clash) {
      setError(
        `"${clash.leaveName}" already exists. Use a name with different letters; numbers and symbols do not count.`,
      );
      return;
    }
    setTypeSaving(true);
    setError("");
    try {
      await staffLeavePolicyService.createLeaveType(tenantId, institutionId, input);
      setTypeName("");
      setTypeTracksBalance(true);
      setTypeIsLossOfPay(false);
      toast.success("Leave type added", "It gives 0 days until you set the days in Leave rules.");
      await load();
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(
        status === 403
          ? "You are not allowed to add leave types. Ask your Admin to review access, or contact EDU 360 support."
          : "The leave type could not be added. A type with a very similar name may already exist. Try a different name, or contact your Admin.",
      );
    } finally {
      setTypeSaving(false);
    }
  }

  // UX-18: a new tenant starts with no leave types, so the staff-leave screens have nothing to pick
  // and the page reads "No staff leave types found." This one-click action seeds the common Indian
  // school set through the same create endpoint (so the same permission and safe zero-entitlement
  // defaults apply); any type whose name already exists is skipped, so it is safe to press twice.
  const STANDARD_LEAVE_TYPES: Array<{ leaveName: string; tracksBalance: boolean; isLossOfPay: boolean }> = [
    { leaveName: "Casual leave", tracksBalance: true, isLossOfPay: false },
    { leaveName: "Sick leave", tracksBalance: true, isLossOfPay: false },
    { leaveName: "Earned leave", tracksBalance: true, isLossOfPay: false },
    { leaveName: "Maternity leave", tracksBalance: true, isLossOfPay: false },
    { leaveName: "Paternity leave", tracksBalance: true, isLossOfPay: false },
    { leaveName: "Loss of pay", tracksBalance: false, isLossOfPay: true },
  ];

  async function addStandardLeaveTypes() {
    const existing = new Set(leaveTypes.map((t) => t.leaveName.trim().toLowerCase()));
    const toAdd = STANDARD_LEAVE_TYPES.filter((t) => !existing.has(t.leaveName.toLowerCase()));
    if (toAdd.length === 0) {
      setError("");
      toast.success("The standard leave types are already here.");
      return;
    }
    setTypeSaving(true);
    setError("");
    try {
      let added = 0;
      for (const t of toAdd) {
        await staffLeavePolicyService.createLeaveType(tenantId, institutionId, {
          leaveCode: codeFromName(t.leaveName),
          leaveName: t.leaveName,
          tracksBalance: t.tracksBalance,
          isLossOfPay: t.isLossOfPay,
        });
        added += 1;
      }
      toast.success(
        `Added ${added} leave type${added === 1 ? "" : "s"}`,
        "Each gives 0 days until you set the days in Leave rules.",
      );
      await load();
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(
        status === 403
          ? "You are not allowed to add leave types. Ask your Admin to review access, or contact EDU 360 support."
          : "Some standard leave types could not be added. Reload the page to see which were saved, then try again.",
      );
    } finally {
      setTypeSaving(false);
    }
  }

  async function renameLeaveType(item: StaffLeaveType) {
    const leaveName = (typeNameDrafts[item.leaveTypeId] ?? "").trim();
    if (!leaveName || leaveName.length > 60) {
      setError(
        "Enter a leave type name between 1 and 60 characters, then retry or contact your Admin.",
      );
      return;
    }
    if (
      leaveTypes.some(
        (other) =>
          other.leaveTypeId !== item.leaveTypeId &&
          other.leaveName.trim().toLowerCase() === leaveName.toLowerCase(),
      )
    ) {
      setError(`Another leave type is already called "${leaveName}". Choose a different name.`);
      return;
    }
    setTypeSaving(true);
    setError("");
    try {
      await staffLeavePolicyService.renameLeaveType(
        tenantId,
        institutionId,
        item.leaveTypeId,
        leaveName,
      );
      toast.success("Name saved", "Past leave is not changed.");
      await load();
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(
        status === 403
          ? "You are not allowed to rename leave types. Ask your Admin to review access, or contact EDU 360 support."
          : "The leave type name could not be updated. Retry or contact your Admin.",
      );
    } finally {
      setTypeSaving(false);
    }
  }

  async function deactivateLeaveType(item: StaffLeaveType) {
    const ok = await confirm({
      title: `Deactivate ${item.leaveName}?`,
      message:
        "Staff can no longer ask for this leave and no more days are added. Past requests and balances are kept.",
      confirmLabel: "Deactivate",
    });
    if (!ok) return;
    setTypeSaving(true);
    setError("");
    try {
      await staffLeavePolicyService.deactivateLeaveType(tenantId, institutionId, item.leaveTypeId);
      toast.success(`${item.leaveName} deactivated`, "Past leave is kept.");
      await load();
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(
        status === 403
          ? "You are not allowed to deactivate leave types. Ask your Admin to review access, or contact EDU 360 support."
          : "The leave type could not be deactivated. Retry or contact your Admin.",
      );
    } finally {
      setTypeSaving(false);
    }
  }

  async function showPreview() {
    setPreviewLoading(true);
    setError("");
    setPreview(null);
    try {
      const result = await staffLeavePolicyService.previewCarryForward(
        tenantId,
        institutionId,
        leaveYear,
      );
      setPreview(result.data);
      setPreviewKey(`${institutionId}|${leaveYear}`);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(
        status === 403
          ? "You are not allowed to preview carry-forward. Ask your Admin to review access, or contact EDU 360 support."
          : "The carry-forward preview could not be calculated. Check the leave year and retry, or contact your Admin.",
      );
    } finally {
      setPreviewLoading(false);
    }
  }

  async function applyPreview() {
    if (!preview || !previewCurrent) {
      setError(
        "The institution or leave year changed after the preview. Preview again before applying.",
      );
      return;
    }
    const ok = await confirm({
      title: "Apply carry-forward?",
      message: `For ${preview.staffCount} staff from leave year ${leaveYear}: ${preview.carryForwardDays} days carry forward and ${preview.daysForfeited} days above the limit are lost.`,
      confirmLabel: "Yes, apply",
    });
    if (!ok) return;
    setApplyLoading(true);
    setError("");
    try {
      const result = await staffLeavePolicyService.applyCarryForward(
        tenantId,
        institutionId,
        leaveYear,
      );
      setPreview(result.data);
      toast.success("Carry-forward applied", result.data.message);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(
        status === 403
          ? "You are not allowed to apply carry-forward. Ask your Admin to review your access, or contact EDU 360 support."
          : "Carry-forward was not applied. The preview remains available; review the leave year and contact your Admin or EDU 360 support before retrying.",
      );
    } finally {
      setApplyLoading(false);
    }
  }

  const categories = Array.from(new Set(policies.map((policy) => policy.staffCategory)));
  const categoryLabel = (value: string) =>
    value === "NON_TEACHING"
      ? "Non-teaching"
      : value
          .replaceAll("_", " ")
          .toLowerCase()
          .replace(/^./, (c) => c.toUpperCase());
  const needle = query.trim().toLowerCase();
  const orderedCategories = [...categories].sort(
    (a, b) => (CATEGORY_ORDER.indexOf(a) + 1 || 99) - (CATEGORY_ORDER.indexOf(b) + 1 || 99),
  );
  const shownCategories = categoryFilter ? [categoryFilter] : orderedCategories;
  // One row per leave type, one column per staff category.
  const leaveTypeRows = Array.from(
    policies.reduce((rows, policy) => {
      if (needle && !policy.leaveName.toLowerCase().includes(needle)) return rows;
      const row = rows.get(policy.leaveName) ?? new Map<string, StaffLeavePolicy>();
      row.set(policy.staffCategory, policy);
      rows.set(policy.leaveName, row);
      return rows;
    }, new Map<string, Map<string, StaffLeavePolicy>>()),
  );

  return (
    <div className="app-page">
      <PageHeader
        title="Staff leave policies"
        description={
          (institutionName ? `${institutionName}. ` : "") +
          "Set how many leave days each kind of staff gets, and the rules for using them."
        }
      />
      {confirmDialog}
      {error && (
        <Notice tone="danger" inline>
          {error}
        </Notice>
      )}
      <Tabs
        ariaLabel="Leave policy sections"
        activeId={tab}
        onChange={setTab}
        items={[
          { id: "rules", label: "Leave rules", count: policies.length },
          { id: "types", label: "Leave types", count: leaveTypes.length },
          { id: "yearend", label: "Year-end" },
        ]}
      />

      {tab === "rules" && (
        <>
          <Notice tone="info" inline>
            Rules follow each person's staff category (Teaching, Non-teaching or Contract). If a
            request says &ldquo;Set the staff category first&rdquo;, open that person in Staff and
            set it.
          </Notice>
          {loading ? (
            <SkeletonTable rows={6} columns={4} />
          ) : denied ? null : policies.length === 0 ? (
            <EmptyState
              title="No leave policies are configured."
              description="Create active staff leave types and configure a policy for each staff category. Contact your Admin or EDU 360 support if you need help."
            />
          ) : (
            <Panel
              title="Leave rules"
              description="How many days each kind of staff gets for each leave type. Choose Edit to change one."
            >
              <div className="app-filter-bar" role="search">
                <SearchBox
                  label="Search"
                  value={query}
                  onChange={setQuery}
                  placeholder="Search leave type"
                />
                <SelectField
                  id="policy-category-filter"
                  label="Staff category"
                  value={categoryFilter}
                  onChange={(event) => setCategoryFilter(event.target.value)}
                  options={[
                    { value: "", label: "All categories" },
                    ...categories.map((value) => ({ value, label: categoryLabel(value) })),
                  ]}
                />
              </div>
              <DataTable
                pagination={false}
                ariaLabel="Leave rules by leave type and staff category"
                headers={["Leave type", ...shownCategories.map(categoryLabel)]}
                empty={leaveTypeRows.length === 0}
                emptyMessage="No leave type matches your search."
              >
                {leaveTypeRows.map(([leaveName, byCategory]) => (
                  <tr key={leaveName}>
                    <td>
                      <strong>{leaveName}</strong>
                    </td>
                    {shownCategories.map((category) => {
                      const policy = byCategory.get(category);
                      return (
                        <td key={category}>
                          {policy ? (
                            <span className="app-rule-cell">
                              <span>{entitlementText(policy)}</span>
                              <Button
                                size="sm"
                                variant="secondary"
                                onClick={() => setEditing(policy)}
                                aria-label={`Edit ${leaveName} for ${categoryLabel(category)} staff`}
                              >
                                Edit
                              </Button>
                            </span>
                          ) : (
                            "—"
                          )}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </DataTable>
            </Panel>
          )}
          {!loading && !denied && tenantId && institutionId && (
            <LeaveDayRulePanel tenantId={tenantId} institutionId={institutionId} />
          )}
        </>
      )}

      {tab === "types" && (
        <>
          <Panel
            title="Add a leave type"
            description="For example Special leave. Stopping a type later never deletes past leave or balances."
          >
            <div className="app-policy__row">
              <TextField
                id="new-leave-name"
                label="New leave name"
                value={typeName}
                onChange={(event) => setTypeName(event.target.value)}
                maxLength={60}
                placeholder="Special leave"
              />
            </div>
            <div className="app-policy__checks">
              <CheckboxField
                id="new-leave-tracks-balance"
                label="Tracks a leave balance"
                checked={typeIsLossOfPay ? false : typeTracksBalance}
                disabled={typeIsLossOfPay}
                onChange={(event) => setTypeTracksBalance(event.target.checked)}
              />
              <CheckboxField
                id="new-leave-loss-of-pay"
                label="Loss-of-pay leave"
                checked={typeIsLossOfPay}
                onChange={(event) => {
                  setTypeIsLossOfPay(event.target.checked);
                  if (event.target.checked) setTypeTracksBalance(false);
                }}
              />
            </div>
            <div className="app-policy__actions">
              <Button
                onClick={() => void createLeaveType()}
                disabled={typeSaving || !tenantId || !institutionId}
              >
                {typeSaving ? "Saving…" : "Add leave type"}
              </Button>
              {/* UX-18: quick-start the common set so a new tenant is not stuck with no types. */}
              <Button
                variant="secondary"
                onClick={() => void addStandardLeaveTypes()}
                disabled={typeSaving || !tenantId || !institutionId}
              >
                Add standard leave types
              </Button>
            </div>
          </Panel>
          <Panel
            title="Your leave types"
            description="Rename a type or stop it. Stopped types keep their history."
          >
            {leaveTypes.length === 0 ? (
              <EmptyState
                title="No staff leave types found."
                description="Add a leave type above or contact your Admin if standard types are missing."
              />
            ) : (
              <div className="app-leave-types">
                {leaveTypes.map((item) => (
                  <div key={item.leaveTypeId} className="app-leave-type">
                    <div className="app-leave-type__id">
                      <span className="app-leave-type__badges">
                        <Badge tone={item.status === "ACTIVE" ? "success" : "neutral"}>
                          {item.status === "ACTIVE" ? "Active" : "Retired"}
                        </Badge>
                        <Badge tone="neutral">{item.isDefault ? "Standard" : "Custom"}</Badge>
                      </span>
                    </div>
                    <TextField
                      id={"leave-name-" + item.leaveTypeId}
                      label="Leave type name"
                      value={typeNameDrafts[item.leaveTypeId] ?? item.leaveName}
                      onChange={(event) =>
                        setTypeNameDrafts((current) => ({
                          ...current,
                          [item.leaveTypeId]: event.target.value,
                        }))
                      }
                    />
                    <div className="app-leave-type__actions">
                      <Button
                        variant="secondary"
                        onClick={() => void renameLeaveType(item)}
                        disabled={typeSaving}
                      >
                        Save name
                      </Button>
                      {item.status === "ACTIVE" ? (
                        <Button
                          variant="danger"
                          onClick={() => void deactivateLeaveType(item)}
                          disabled={typeSaving}
                        >
                          Deactivate
                        </Button>
                      ) : (
                        <span className="app-policy__note">Retired. History is kept.</span>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Panel>
        </>
      )}

      <Modal
        isOpen={Boolean(editing)}
        onClose={() => setEditing(null)}
        size="lg"
        title={
          editing
            ? `${editing.leaveName} · ${categoryLabel(editing.staffCategory)} staff`
            : "Leave rule"
        }
        description={editing?.plainLanguagePreview}
      >
        {editing && (
          <PolicyEditor
            key={editing.policyId}
            policy={editing}
            onSave={save}
            onDone={() => setEditing(null)}
          />
        )}
      </Modal>

      {tab === "yearend" && (
        <Panel
          title="Year-end carry-forward"
          description="Preview the unused days that carry into the next leave year, and the days lost above the limit. Nothing changes until you apply."
        >
          <div className="app-policy__yearend">
            <TextField
              id="carry-forward-year"
              label="Source leave year"
              type="number"
              min="2000"
              max="2199"
              value={leaveYear}
              onChange={(event) => setLeaveYear(Number(event.target.value))}
            />
            <Button
              variant="secondary"
              onClick={() => void showPreview()}
              disabled={previewLoading || !tenantId || !institutionId}
            >
              {previewLoading ? "Calculating…" : "Preview carry-forward"}
            </Button>
          </div>
          {preview && previewCurrent && (
            <div className="app-stack">
              <Notice tone="info" inline>
                {preview.message}
              </Notice>
              <div className="kpi-grid">
                <MetricCard label="Staff members" value={preview.staffCount} icon="users" />
                <MetricCard label="Days to carry forward" value={preview.carryForwardDays} icon="calendar" />
                <MetricCard label="Days above the limit" value={preview.daysForfeited} icon="clock" />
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
