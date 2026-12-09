/**
 * Builds a fee instalment schedule from a few simple answers ("3 instalments, first on 1 June,
 * every 3 months") so nobody types instalment rows by hand.
 *
 * All money is handled in paise (whole numbers) so the parts always add up exactly to the total:
 * the server and database refuse a structure whose instalments do not match its fee lines.
 */

export type ScheduleRow = { dueDate: string; amount: number };
/**
 * One instalment of a plan shared by every class: its due date and its share of the total in percent.
 * `movedFrom` is set when the date was moved off a weekly off or holiday, so the screen can say so.
 */
export type PlanRow = { dueDate: string; share: string; movedFrom?: string; movedWhy?: string };

/** The school's non-working days, from the calendar feed. Days are 1 = Monday … 7 = Sunday. */
export type OffDays = {
  weeklyOff: Array<{ dayOfWeek: number; occurrence: "ALL" | "ODD" | "EVEN"; dayType?: "OFF" | "HALF_DAY"; effectiveFrom?: string; effectiveTo?: string | null }>;
  holidays: Array<{ title?: string; startDate: string; endDate?: string }>;
};

/** Keep only a plain YYYY-MM-DD date; anything else (a time stamp, a number, nothing) becomes "". */
export function isoDay(value: unknown): string {
  return typeof value === "string" && /^\d{4}-\d{2}-\d{2}/.test(value) ? value.slice(0, 10) : "";
}

const utc = (iso: string) => new Date(iso + "T00:00:00Z");
const isoOf = (date: Date) => date.toISOString().slice(0, 10);

/** Why a date is not a working day ("weekly off", a holiday's name), or "" when it is one. */
export function offReason(iso: string, off: OffDays | null | undefined): string {
  if (!off || !iso) return "";
  const date = utc(iso);
  const weekday = date.getUTCDay() === 0 ? 7 : date.getUTCDay();
  const nth = Math.floor((date.getUTCDate() - 1) / 7) + 1;
  const weekly = off.weeklyOff.some((rule) => (rule.dayType ?? "OFF") === "OFF" && rule.dayOfWeek === weekday
    && (!rule.effectiveFrom || rule.effectiveFrom <= iso) && (!rule.effectiveTo || rule.effectiveTo >= iso)
    && (rule.occurrence === "ALL" || (rule.occurrence === "ODD" ? nth % 2 === 1 : nth % 2 === 0)));
  if (weekly) return "weekly off";
  const holiday = off.holidays.find((h) => isoDay(h.startDate) <= iso && iso <= (isoDay(h.endDate) || isoDay(h.startDate)));
  return holiday ? (holiday.title ? `holiday: ${holiday.title}` : "holiday") : "";
}

/** The date itself if it is a working day, else the next working day (looks up to 60 days ahead). */
export function nextWorkingDay(iso: string, off: OffDays | null | undefined): { date: string; why: string } {
  const why = offReason(iso, off);
  if (!why) return { date: iso, why: "" };
  const date = utc(iso);
  for (let i = 0; i < 60; i++) {
    date.setUTCDate(date.getUTCDate() + 1);
    if (!offReason(isoOf(date), off)) return { date: isoOf(date), why };
  }
  return { date: iso, why: "" };
}

export const toPaise = (value: number | string) => Math.round((Number(value) || 0) * 100);

/** Split a total into `count` parts. Equal parts, any leftover paise go on the last part. */
export function splitPaise(totalPaise: number, count: number): number[] {
  if (count < 1 || totalPaise <= 0) return [];
  const part = Math.floor(totalPaise / count);
  return Array.from({ length: count }, (_, i) => i === count - 1 ? totalPaise - part * (count - 1) : part);
}

/** Split a total by percentage shares. Each part is rounded down; the last part takes what is left. */
export function splitByShares(totalPaise: number, shares: number[]): number[] {
  if (!shares.length || totalPaise <= 0) return [];
  const parts = shares.map((share) => Math.floor((totalPaise * share) / 100));
  const before = parts.slice(0, -1).reduce((sum, p) => sum + p, 0);
  parts[parts.length - 1] = totalPaise - before;
  return parts;
}

/** Add whole months to an ISO date, keeping the day; a day the month does not have becomes its last day. */
export function addMonths(isoDate: string, months: number): string {
  const [y, m, d] = isoDate.split("-").map(Number);
  if (!y || !m || !d) return "";
  const monthIndex = m - 1 + months;
  const year = y + Math.floor(monthIndex / 12);
  const month = ((monthIndex % 12) + 12) % 12;
  const lastDay = new Date(Date.UTC(year, month + 1, 0)).getUTCDate();
  const day = Math.min(d, lastDay);
  return `${year}-${String(month + 1).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
}

/** Due dates for `count` instalments starting on `firstDate`, `gapMonths` apart. */
export function dueDates(firstDate: string, count: number, gapMonths: number): string[] {
  if (!firstDate || count < 1) return [];
  return Array.from({ length: count }, (_, i) => addMonths(firstDate, i * gapMonths));
}

/**
 * An equal plan: every instalment gets the same share (the last one absorbs rounding). With the
 * school's off days, a date on a weekly off or holiday moves to the next working day.
 */
export function equalPlan(firstDate: string, count: number, gapMonths: number, off?: OffDays | null): PlanRow[] {
  const shares = splitPaise(10000, count).map((p) => String(p / 100));
  return dueDates(firstDate, count, gapMonths).map((nominal, i) => {
    const { date, why } = nextWorkingDay(nominal, off);
    return why ? { dueDate: date, share: shares[i], movedFrom: nominal, movedWhy: why } : { dueDate: date, share: shares[i] };
  });
}

/** What a plan problem is, in plain words, or "" when the plan can be used. */
export function planProblem(plan: PlanRow[]): string {
  if (!plan.length) return "Choose how many instalments and the first due date.";
  if (plan.some((row) => !row.dueDate)) return "Every instalment needs a due date.";
  for (let i = 1; i < plan.length; i++) {
    if (plan[i].dueDate <= plan[i - 1].dueDate) return "Each due date must be after the one before it.";
  }
  if (plan.some((row) => !(Number(row.share) > 0))) return "Every instalment needs a share above 0%.";
  const total = plan.reduce((sum, row) => sum + Math.round(Number(row.share) * 100), 0);
  if (total !== 10000) return `The shares add up to ${total / 100}%. They must add up to 100%.`;
  return "";
}

/**
 * Apply a plan to one class's total: the rows to send to the server. With `equal`, the money is
 * split into equal parts directly (so 30,000 in 3 is exactly 10,000 each) instead of by rounded
 * percentages.
 */
export function scheduleFor(totalPaise: number, plan: PlanRow[], equal = false): ScheduleRow[] {
  const parts = equal ? splitPaise(totalPaise, plan.length) : splitByShares(totalPaise, plan.map((row) => Number(row.share)));
  return plan.map((row, i) => ({ dueDate: row.dueDate, amount: (parts[i] || 0) / 100 }));
}
