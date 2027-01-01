import type { LateFeeRule, LateFeeTerms } from "../api/lateFeeService";
import { money } from "./feeText";

export const plainDays = (days: number) => (days === 1 ? "1 day" : `${days} days`);

/** The rule in one sentence. */
export function ruleSentence(rule: LateFeeTerms): string {
  if (rule.calculationMode === "NONE") return "No late fee.";
  const charge = rule.calculationMode === "FLAT_DAILY"
    ? `${money(rule.amountOrPercent)} for each day late`
    : `${Number(rule.amountOrPercent)}% of the fee for each month late`;
  const free = rule.graceDays > 0 ? `, after ${plainDays(rule.graceDays)} free` : "";
  const cap = rule.capAmount ? `, up to ${money(rule.capAmount)}` : ", with no maximum";
  return `${charge}${free}${cap}.`;
}

/** The same sum the nightly run does, for one made-up fee. */
export function ruleExample(rule: LateFeeTerms): string {
  const amount = Number(rule.amountOrPercent);
  const cap = rule.capAmount ? Number(rule.capAmount) : null;
  if (rule.calculationMode === "NONE") return "Example: a fee paid 10 days late costs nothing extra.";
  const stop = (total: number) => (cap !== null && total > cap ? `, but it stops at the maximum of ${money(cap)}` : "");
  if (rule.calculationMode === "FLAT_DAILY") {
    const free = rule.graceDays > 0 ? ` (${plainDays(rule.graceDays)} free, 10 charged)` : "";
    return `Example: ${plainDays(rule.graceDays + 10)} late${free} = 10 × ${money(amount)} = ${money(10 * amount)}${stop(10 * amount)}.`;
  }
  const month = 100 * amount;
  return `Example: a fee of ${money(10000)}, 3 months late = 3 × ${money(month)} = ${money(3 * month)}${stop(3 * month)}. `
    + `A month is added on the 1st of each month${rule.graceDays > 0 ? " after the free days end" : ""}.`;
}

export const PHASE_LABEL: Record<LateFeeRule["phase"], string> = {
  CURRENT: "In use",
  PLANNED: "Starts later",
  PAST: "Replaced",
  STOPPED: "Stopped",
  CANCELLED: "Stopped before it started",
};
