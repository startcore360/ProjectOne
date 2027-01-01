import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import api from "../../../services/axios";
import { Badge, Button, CheckboxField, Modal, Notice, SelectField, TextField } from "../../../design-system/components";
import { API_ERROR_TEXT, getApiErrorMessage } from "../../../lib/apiErrors";
import { addMonths, equalPlan, isoDay, planProblem, scheduleFor, toPaise, type OffDays, type PlanRow } from "../lib/feeSchedule";
import { institutionService } from "../../institution-admin/api/institutionService";
import { money, plainStatus } from "../lib/feeText";
import { getLocalDateString } from "../../../utils/dateUtils";
import "./FeeSetupWizard.css";

/**
 * One guided form that sets the fees for many classes (or programme years / semesters) at once.
 *
 * WHAT: the user ticks the fee items, types the amounts for every class in one table, answers
 * "how many instalments, first due date, how often", and presses one button. For each class with
 * an amount we create a draft fee structure and send it for approval.
 * HOW: it reuses the existing calls (POST fee-structures, approval-readiness, submit), one class at
 * a time. That is not all-or-nothing (approved choice): a failed class shows its reason and can be
 * retried, while the classes that worked stay saved.
 * WHY: before this, a school repeated a long form once per class and typed every instalment row.
 */

export type WizardChoice = { id: string; name: string; programId?: string; programName?: string; programYearName?: string; versionNo?: number; startDate?: string };
export type WizardRule = { feePolicyId: string; feeHeadId: string; minAmount: number | string; maxAmount: number | string };
export type WizardSetup = {
  institution: { name: string; institutionType: "SCHOOL" | "COLLEGE" };
  academicYears: WizardChoice[]; classes?: WizardChoice[]; programYears?: WizardChoice[]; semesters?: WizardChoice[];
  feeHeads: WizardChoice[]; feePolicies: WizardChoice[]; feeHeadRules?: WizardRule[];
};
export type WizardExisting = { label: string; academicYearName?: string; status: string };
export type WizardResult = { sent: number; saved: number; approvalBlocked: boolean; signInMessage?: string };

type Row = { id: string; label: string; matchKey: string; scope: { classId?: string; programYearId?: string; semesterId?: string } };
type RowResult = { structureId?: string; state: "saved" | "sent" | "failed"; message?: string };

const NO_LIMIT = 99_999_999;
const GAPS = [
  { value: "1", label: "Every month" },
  { value: "2", label: "Every 2 months" },
  { value: "3", label: "Every 3 months (quarterly)" },
  { value: "4", label: "Every 4 months (once a term)" },
  { value: "5", label: "Every 5 months" },
  { value: "6", label: "Every 6 months (half-yearly)" },
  { value: "12", label: "Every year" },
];
/** What a new fee item is for. The server uses it to find the right item for bus fees and late book fines. */
const HEAD_TYPES = [
  { value: "ACADEMIC", label: "School fee" },
  { value: "LIBRARY", label: "Library" },
  { value: "TRANSPORT", label: "Transport" },
  { value: "HOSTEL", label: "Hostel" },
  { value: "MESS", label: "Mess" },
  { value: "APPLICATION", label: "Application" },
  { value: "OTHER", label: "Other" },
];
const shortDate = (iso: string) => iso ? new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric", timeZone: "UTC" }).format(new Date(iso + "T00:00:00Z")) : "date not set";
const plainError = (e: unknown, fallback: string) => {
  const message = getApiErrorMessage(e);
  return message === API_ERROR_TEXT.generic || /business rule constraint/i.test(message) ? fallback : message;
};

type Props = {
  tenantId: string;
  institutionId: string;
  setup: WizardSetup;
  existing: WizardExisting[];
  onClose: () => void;
  /** Reload the fee options after a fee item or the standard fee items were added. */
  onSetupChanged: () => Promise<void>;
  onDone: (result: WizardResult) => void;
};

export function FeeSetupWizard({ tenantId, institutionId, setup, existing, onClose, onSetupChanged, onDone }: Props) {
  const isSchool = setup.institution.institutionType === "SCHOOL";
  const [chosenYear, setChosenYear] = useState("");
  const [chosenPolicy, setChosenPolicy] = useState("");
  const [groupBy, setGroupBy] = useState<"YEAR" | "SEMESTER">("YEAR");
  const [unchecked, setUnchecked] = useState<Set<string>>(() => new Set());
  const [amounts, setAmounts] = useState<Record<string, Record<string, string>>>({});
  const [newHead, setNewHead] = useState("");
  const [newHeadType, setNewHeadType] = useState("ACADEMIC");
  const [count, setCount] = useState("1");
  const [firstDate, setFirstDate] = useState("");
  const [gap, setGap] = useState("3");
  const [manualPlan, setManualPlan] = useState<PlanRow[] | null>(null);
  const [results, setResults] = useState<Record<string, RowResult>>({});
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState("");
  const [approvalBlocked, setApprovalBlocked] = useState(false);

  const yearId = chosenYear || setup.academicYears[0]?.id || "";
  const year = setup.academicYears.find((y) => y.id === yearId);
  const policyId = chosenPolicy || setup.feePolicies[0]?.id || "";
  const yearStart = isoDay(year?.startDate);
  // A year that has already begun starts from today, not from a date in the past.
  const today = getLocalDateString();
  const startDate = isoDay(firstDate) || (yearStart && yearStart < today ? today : yearStart);
  // The school's weekly offs and holidays, so no instalment falls due on a day the office is shut.
  const [offDays, setOffDays] = useState<{ key: string; off: OffDays | null } | null>(null);
  const calendarKey = `${institutionId}|${yearStart}`;
  useEffect(() => {
    let active = true;
    const from = yearStart || getLocalDateString();
    // The server answers at most 400 days at a time (HTTP 400 beyond that), so two years are read as two 12-month calls.
    const middle = addMonths(from, 12);
    Promise.all([
      institutionService.getCalendarFeed(tenantId, institutionId, from, middle),
      institutionService.getCalendarFeed(tenantId, institutionId, middle, addMonths(from, 24)),
    ])
      .then(([first, second]) => { if (active) setOffDays({ key: calendarKey, off: {
        weeklyOff: first.weeklyOff || second.weeklyOff || [],
        holidays: [...(first.items || []), ...(second.items || [])].filter((item) => item.kind === "HOLIDAY"),
      } }); })
      .catch(() => { if (active) setOffDays({ key: calendarKey, off: null }); });
    return () => { active = false; };
  }, [tenantId, institutionId, yearStart, calendarKey]);
  const off = offDays?.key === calendarKey ? offDays.off : null;
  const calendarMissing = offDays?.key === calendarKey && offDays.off === null;

  const rows: Row[] = useMemo(() => {
    if (isSchool) return (setup.classes || []).map((c) => ({ id: c.id, label: c.name, matchKey: c.name, scope: { classId: c.id } }));
    if (groupBy === "YEAR") return (setup.programYears || []).map((p) => ({
      id: p.id, label: [p.programName, p.name].filter(Boolean).join(" · "),
      matchKey: [p.programName, p.name].filter(Boolean).join(" · "), scope: { programYearId: p.id },
    }));
    return (setup.semesters || []).map((s) => ({
      id: s.id, label: [s.programName, s.programYearName, s.name].filter(Boolean).join(" · "),
      matchKey: [s.programName, s.name].filter(Boolean).join(" · "), scope: { semesterId: s.id },
    }));
  }, [isSchool, groupBy, setup]);

  // Only fee items that belong to the policy can be used: the database refuses any other.
  const policyHeads = setup.feeHeadRules
    ? setup.feeHeads.filter((h) => setup.feeHeadRules!.some((r) => r.feePolicyId === policyId && r.feeHeadId === h.id))
    : setup.feeHeads;
  const heads = policyHeads.filter((h) => !unchecked.has(h.id));
  const rangeOf = (headId: string) => {
    const rule = (setup.feeHeadRules || []).find((r) => r.feePolicyId === policyId && r.feeHeadId === headId);
    return rule ? { min: Number(rule.minAmount), max: Number(rule.maxAmount) } : null;
  };
  const rangeText = (range: { min: number; max: number }) => range.max >= NO_LIMIT ? `${money(range.min)} or more` : `${money(range.min)} to ${money(range.max)}`;
  const cell = (rowId: string, headId: string) => amounts[rowId]?.[headId] ?? "";
  const cellError = (rowId: string, headId: string) => {
    const value = cell(rowId, headId);
    if (value === "") return "";
    const n = Number(value);
    if (!Number.isFinite(n) || n < 0) return "Enter 0 or more.";
    const range = rangeOf(headId);
    if (range && n > 0 && (n < range.min || n > range.max)) return `Allowed: ${rangeText(range)}`;
    return "";
  };
  const rowTotalPaise = (rowId: string) => heads.reduce((sum, h) => sum + toPaise(cell(rowId, h.id)), 0);
  const included = rows.filter((r) => rowTotalPaise(r.id) > 0 && results[r.id]?.state !== "sent");

  const plan = manualPlan ?? equalPlan(startDate, Math.max(0, Math.min(12, Math.floor(Number(count) || 0))), Number(gap), off);
  const equal = !manualPlan;
  const planIssue = planProblem(plan);
  const badCells = included.flatMap((r) => heads.filter((h) => cellError(r.id, h.id)).map((h) => `${r.label}: ${h.name}`));
  const tooSmall = !planIssue ? included.filter((r) => scheduleFor(rowTotalPaise(r.id), plan, equal).some((p) => p.amount <= 0)) : [];
  const blocker = !yearId ? "Choose the academic year."
    : !policyHeads.length ? "Set up the fee items first (step 1)."
      : !heads.length ? "Tick at least one fee item."
        : !included.length ? `Type the fees for at least one ${isSchool ? "class" : "row"}.`
          : badCells.length ? `Check these amounts: ${badCells.slice(0, 3).join(", ")}${badCells.length > 3 ? "…" : ""}.`
            : planIssue || (tooSmall.length ? `${tooSmall[0].label}: the total is too small to split into ${plan.length} instalments.` : "");

  const setCell = (rowId: string, headId: string, value: string) =>
    setAmounts((old) => ({ ...old, [rowId]: { ...old[rowId], [headId]: value } }));
  const copyFirstRow = () => {
    const first = rows.find((r) => rowTotalPaise(r.id) > 0);
    if (!first) return;
    setAmounts((old) => Object.fromEntries(rows.map((r) => [r.id, results[r.id]?.structureId ? old[r.id] : { ...old[first.id] }])));
  };
  const toggleHead = (headId: string, on: boolean) => setUnchecked((old) => {
    const next = new Set(old);
    if (on) next.delete(headId); else next.add(headId);
    return next;
  });

  async function addHead() {
    if (!newHead.trim()) return;
    setBusy(true); setProblem("");
    try {
      await api.post("/tenants/" + tenantId + "/fee-heads", { institutionId, name: newHead.trim(), category: newHeadType });
      await onSetupChanged();
      setNewHead("");
      setNewHeadType("ACADEMIC");
    } catch (e) { setProblem(plainError(e, "The fee item was not added. Only the School Admin, Principal or Management can add fee items.")); }
    finally { setBusy(false); }
  }

  async function setUpStandardItems() {
    setBusy(true); setProblem("");
    try {
      const result = await api.post("/tenants/" + tenantId + "/fee-policies/standard", { institutionId, effectiveFrom: null });
      setChosenPolicy(String(result.data.id));
      await onSetupChanged();
    } catch (e) { setProblem(plainError(e, "The fee items could not be set up. Ask your School Admin, Principal or Management to open this page and press this button once.")); }
    finally { setBusy(false); }
  }

  async function saveAndSend() {
    if (blocker || busy) return;
    setBusy(true); setProblem(""); setApprovalBlocked(false);
    const next: Record<string, RowResult> = { ...results };
    for (const row of included) {
      if (next[row.id]?.structureId) continue;
      const total = rowTotalPaise(row.id);
      try {
        const created = await api.post("/tenants/" + tenantId + "/fee-structures", {
          institutionId, academicSessionId: yearId,
          classId: row.scope.classId ?? null, programYearId: row.scope.programYearId ?? null, semesterId: row.scope.semesterId ?? null,
          feePolicyId: policyId, appliesFromDate: null,
          lines: heads.map((h) => ({ feeHeadId: h.id, amount: toPaise(cell(row.id, h.id)) / 100 })),
          installments: scheduleFor(total, plan, equal).map((p, i) => ({ installmentNo: i + 1, dueDate: p.dueDate, amount: p.amount })),
        });
        next[row.id] = { structureId: String(created.data.feeStructureId), state: "saved" };
      } catch (e) {
        next[row.id] = { state: "failed", message: plainError(e, "Not saved. Check the amounts and try again.") };
      }
      setResults({ ...next });
    }

    const toSend = included.filter((r) => next[r.id]?.structureId && next[r.id]?.state !== "sent");
    let blocked = false;
    let signInMessage: string | undefined;
    if (toSend.length) {
      try {
        const ready = await api.get("/tenants/" + tenantId + "/fee-structures/" + next[toSend[0].id].structureId + "/approval-readiness");
        blocked = !ready.data.canSubmit;
        if (ready.data.approverPendingSignIn) signInMessage = ready.data.message;
      } catch { blocked = true; }
      if (!blocked) {
        for (const row of toSend) {
          try {
            await api.post("/tenants/" + tenantId + "/fee-structures/" + next[row.id].structureId + "/submit");
            next[row.id] = { ...next[row.id], state: "sent" };
          } catch (e) {
            next[row.id] = { ...next[row.id], state: "failed", message: plainError(e, "Saved, but not sent for approval. Try again.") };
          }
          setResults({ ...next });
        }
      }
    }
    setBusy(false);
    const values = Object.values(next);
    const failed = values.filter((v) => v.state === "failed").length;
    if (blocked) setApprovalBlocked(true);
    if (!failed) {
      onDone({ sent: values.filter((v) => v.state === "sent").length, saved: values.filter((v) => v.state === "saved").length, approvalBlocked: blocked, signInMessage });
    } else {
      setProblem(`${failed} ${failed === 1 ? "row was" : "rows were"} not finished. The reason is shown next to ${failed === 1 ? "it" : "each one"}. The others are saved.`);
    }
  }

  const failedCount = Object.values(results).filter((r) => r.state === "failed").length;
  const what = isSchool ? "class" : groupBy === "YEAR" ? "programme year" : "semester";
  const whats = isSchool ? "classes" : what + "s";
  const existingFor = (row: Row) => existing.find((s) => s.label === row.matchKey && (!year || !s.academicYearName || s.academicYearName === year.name));

  return (
    <Modal isOpen onClose={onClose} size="xl" title="Set up fees"
      description="Type the fees for every class in one table and choose how they pay. A second person approves before students are charged.">
      <div className="app-form">
        <section className="app-fee-step" aria-labelledby="fee-wiz-1">
          <h3 id="fee-wiz-1" className="app-fee-heading">1. Year and fee items</h3>
          <div className="app-form-grid">
            <SelectField id="wiz-year" label="Academic year" required value={yearId} onChange={(e) => setChosenYear(e.target.value)}>
              <option value="">Choose an academic year</option>
              {setup.academicYears.map((y) => <option key={y.id} value={y.id}>{y.name}</option>)}
            </SelectField>
            {setup.feePolicies.length > 1 && (
              <SelectField id="wiz-policy" label="Fee limits to follow" value={policyId} onChange={(e) => setChosenPolicy(e.target.value)}
                hint="Your school has more than one set of fee limits. Most schools use the first one.">
                {setup.feePolicies.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
              </SelectField>
            )}
          </div>
          {!setup.academicYears.length && <Notice tone="warning" inline>There is no academic year yet. <Link to="/calendar?tab=years" className="underline font-semibold">Add an academic year</Link> first.</Notice>}
          {!setup.feePolicies.length ? (
            <div className="app-fee-setup-box">
              <p>Fee items are the things a student pays for, like Tuition or Library. None are set up yet.</p>
              <Button type="button" busy={busy} onClick={() => void setUpStandardItems()}>Set up the standard fee items</Button>
              <span className="eds-field__hint">Adds Tuition, Development, Library and Examination. You can add your own after.</span>
            </div>
          ) : (
            <>
              <p className="eds-field__hint">Tick what students pay for. Untick anything this year does not charge.</p>
              <div className="app-fee-heads">
                {policyHeads.map((h) => (
                  <CheckboxField key={h.id} id={"wiz-head-" + h.id} label={h.name} checked={!unchecked.has(h.id)}
                    onChange={(e) => toggleHead(h.id, e.target.checked)} />
                ))}
              </div>
              <div className="app-fee-toolbar">
                <TextField id="wiz-new-head" label="Add your own fee item" minLength={2} maxLength={100} placeholder="e.g. Transport" value={newHead} onChange={(e) => setNewHead(e.target.value)} />
                <SelectField id="wiz-new-head-type" label="Type" value={newHeadType} onChange={(e) => setNewHeadType(e.target.value)}>
                  {HEAD_TYPES.map((type) => <option key={type.value} value={type.value}>{type.label}</option>)}
                </SelectField>
                <Button type="button" variant="secondary" busy={busy} disabled={!newHead.trim()} onClick={() => void addHead()}>Add</Button>
              </div>
              {newHeadType === "LIBRARY" && (
                <p className="eds-field__hint">Fines for late books go to the student's fee account under this item. If you charge no yearly library fee with it, untick it after adding.</p>
              )}
            </>
          )}
        </section>

        {heads.length > 0 && (
          <section className="app-fee-step" aria-labelledby="fee-wiz-2">
            <h3 id="fee-wiz-2" className="app-fee-heading">2. Fees for each {what}</h3>
            {!isSchool && (
              <div className="app-filter-tabs" role="group" aria-label="Set fees for each">
                <button type="button" className="app-filter-tab" aria-pressed={groupBy === "YEAR"} onClick={() => setGroupBy("YEAR")}>Programme year</button>
                <button type="button" className="app-filter-tab" aria-pressed={groupBy === "SEMESTER"} onClick={() => setGroupBy("SEMESTER")}>Semester</button>
              </div>
            )}
            <p className="eds-field__hint">Leave a {what} empty to skip it. Amounts are in rupees.</p>
            {!rows.length ? <Notice tone="info" inline>No {whats} are set up yet for this institution.</Notice> : (
              <div className="app-fee-grid-wrap">
                <table className="app-fee-grid" aria-label={`Fees for each ${what}`}
                  style={{ "--fee-cols": heads.length } as React.CSSProperties}>
                  <colgroup><col className="app-fee-grid__name-col" />{heads.map((h) => <col key={h.id} />)}<col className="app-fee-grid__total-col" /></colgroup>
                  <thead><tr><th scope="col">{isSchool ? "Class" : what[0].toUpperCase() + what.slice(1)}</th>{heads.map((h) => <th key={h.id} scope="col">{h.name}</th>)}<th scope="col">Total</th></tr></thead>
                  <tbody>
                    {rows.map((row) => {
                      const result = results[row.id];
                      const locked = Boolean(result?.structureId);
                      const had = existingFor(row);
                      return (
                        <tr key={row.id}>
                          <th scope="row"><div className="app-fee-grid__name">
                            <span>{row.label}</span>
                            {had && !result && <span className="eds-field__hint">Already has fees ({plainStatus(had.status)}). Saving makes a new version.</span>}
                            {result?.state === "sent" && <Badge tone="success">Sent for approval</Badge>}
                            {result?.state === "saved" && <Badge tone="neutral">Saved</Badge>}
                            {result?.state === "failed" && <span className="eds-field__error">{result.message}</span>}
                          </div></th>
                          {heads.map((h) => {
                            const error = cellError(row.id, h.id);
                            return (
                              <td key={h.id}>
                                <div className="eds-field app-fee-grid__field">
                                  <input type="number" min="0" inputMode="decimal" aria-label={`${h.name} for ${row.label}`} disabled={locked}
                                    value={cell(row.id, h.id)} aria-invalid={Boolean(error)} title={error || undefined}
                                    onChange={(e) => setCell(row.id, h.id, e.target.value)} />
                                </div>
                                {error && <span className="eds-field__error">{error}</span>}
                              </td>
                            );
                          })}
                          <td className="app-fee-grid__total">{rowTotalPaise(row.id) > 0 ? money(rowTotalPaise(row.id) / 100) : "—"}</td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
            {rows.length > 1 && (
              <div className="app-fee-actions">
                <Button type="button" variant="secondary" onClick={copyFirstRow} disabled={!rows.some((r) => rowTotalPaise(r.id) > 0)}>Same fees for all {whats}</Button>
                <span className="eds-field__hint">Copies the first filled row to every {what}. You can change any amount after.</span>
              </div>
            )}
          </section>
        )}

        {heads.length > 0 && (
          <section className="app-fee-step" aria-labelledby="fee-wiz-3">
            <h3 id="fee-wiz-3" className="app-fee-heading">3. When do they pay?</h3>
            {!manualPlan ? (
              <div className="app-form-grid">
                <TextField id="wiz-count" label="Number of instalments" type="number" min="1" max="12" required value={count}
                  onChange={(e) => setCount(e.target.value)} hint="1 means the full fee at once." />
                <TextField id="wiz-first-date" label="First due date" type="date" required value={startDate} onChange={(e) => setFirstDate(e.target.value)} />
                {Number(count) > 1 && (
                  <SelectField id="wiz-gap" label="How often" value={gap}
                    onChange={(e) => { if (e.target.value === "CUSTOM") { if (!planIssue) setManualPlan(plan); } else setGap(e.target.value); }}>
                    {GAPS.map((g) => <option key={g.value} value={g.value}>{g.label}</option>)}
                    <option value="CUSTOM">Different dates (I will pick them)</option>
                  </SelectField>
                )}
              </div>
            ) : (
              <div className="app-fee-rows">
                <div className="app-fee-row app-fee-row--plan app-fee-row--head" aria-hidden="true"><span>No.</span><span>Due date</span><span>Share of the total (%)</span><span /></div>
                {manualPlan.map((row, i) => (
                  <div key={i} className="app-fee-row app-fee-row--plan">
                    <span className="app-fee-no">{i + 1}</span>
                    <TextField id={"wiz-plan-date-" + i} label={`Due date ${i + 1}`} type="date" required value={row.dueDate}
                      onChange={(e) => setManualPlan((old) => old!.map((r, n) => n === i ? { ...r, dueDate: e.target.value } : r))} />
                    <TextField id={"wiz-plan-share-" + i} label={`Share ${i + 1} (%)`} type="number" min="0" max="100" value={row.share}
                      onChange={(e) => setManualPlan((old) => old!.map((r, n) => n === i ? { ...r, share: e.target.value } : r))} />
                    <Button type="button" size="sm" variant="secondary" disabled={manualPlan.length === 1}
                      onClick={() => setManualPlan((old) => old!.filter((_, n) => n !== i))}>Remove</Button>
                  </div>
                ))}
              </div>
            )}
            <div className="app-fee-actions">
              {!manualPlan
                ? <Button type="button" variant="tertiary" disabled={Boolean(planIssue)} onClick={() => setManualPlan(plan)}>Change dates or split myself</Button>
                : <>
                  <Button type="button" variant="secondary" onClick={() => setManualPlan((old) => [...old!, { dueDate: "", share: "" }])}>Add instalment</Button>
                  <Button type="button" variant="tertiary" onClick={() => setManualPlan(null)}>Go back to equal instalments</Button>
                </>}
            </div>
            {!planIssue && (
              <p className="eds-field__hint" aria-live="polite">
                {plan.length === 1 ? `Full fee due on ${shortDate(plan[0].dueDate)}.`
                  : equal ? `${plan.length} equal instalments, due ${plan.map((p) => shortDate(p.dueDate)).join(", ")}.`
                    : `${plan.length} instalments: ${plan.map((p) => `${Number(p.share)}% on ${shortDate(p.dueDate)}`).join(", ")}.`}
              </p>
            )}
            {!planIssue && plan.some((p) => p.movedFrom) && (
              <ul className="app-fee-moved">
                {plan.filter((p) => p.movedFrom).map((p) => (
                  <li key={p.dueDate}>{shortDate(p.movedFrom!)} is a {p.movedWhy}, so it is due on the next working day, {shortDate(p.dueDate)}.</li>
                ))}
              </ul>
            )}
            {calendarMissing && <p className="eds-field__hint">The school calendar could not be read, so due dates are not moved off holidays.</p>}
          </section>
        )}

        {heads.length > 0 && (
          <section className="app-fee-step" aria-labelledby="fee-wiz-4" aria-live="polite">
            <h3 id="fee-wiz-4" className="app-fee-heading">4. Check and send</h3>
            {included.length > 0 && !planIssue && (
              <ul className="app-fee-check">
                {included.map((row) => (
                  <li key={row.id}>
                    <strong>{row.label}</strong>
                    <span>{money(rowTotalPaise(row.id) / 100)}</span>
                    <span className="eds-field__hint">{scheduleFor(rowTotalPaise(row.id), plan, equal).map((p) => `${money(p.amount)} on ${shortDate(p.dueDate)}`).join(" · ")}</span>
                  </li>
                ))}
              </ul>
            )}
            {blocker && <Notice tone="warning" inline>{blocker}</Notice>}
            {problem && <Notice tone="danger" inline>{problem}</Notice>}
            {approvalBlocked && (
              <Notice tone="warning" inline>
                Saved, but not sent: fees need a second person to approve. <Link to="/admin/users" className="underline font-semibold">Open Users</Link>,
                add a Principal or Management approver, then press "Send for approval" on the fee list.
              </Notice>
            )}
          </section>
        )}

        <footer className="app-modal__footer">
          <Button type="button" variant="secondary" onClick={onClose}>{Object.keys(results).length ? "Close" : "Cancel"}</Button>
          <Button type="button" busy={busy} disabled={busy || Boolean(blocker)} onClick={() => void saveAndSend()}>
            {failedCount ? `Try again for ${failedCount}` : `Save and send for approval${included.length ? ` (${included.length})` : ""}`}
          </Button>
        </footer>
      </div>
    </Modal>
  );
}
