import type { PeriodStructureSlot } from "../../api/institutionService";

/**
 * Pure helpers for the simple bell schedule screen.
 * The day is a list of rows. Each row has only a LENGTH in minutes; start and end times are worked out from the
 * school start time, so changing, adding, deleting or moving any row never leaves a gap or an overlap.
 */

export type BellRow = {
  id: string;
  kind: "period" | "break";
  /** Only used for breaks ("Lunch"). Periods are named "Period 1, 2, 3..." from their position. */
  label: string;
  minutes: number;
};

export type BellBreak = {
  /** The break comes after this teaching period. */
  after: number;
  minutes: number;
  label: string;
};

export type BellAnswers = {
  periodMinutes: number;
  periods: number;
  breaks: BellBreak[];
  /** Optional extra classes (remedial, activity, zero period). They become ordinary numbered periods. */
  extraPeriods: number;
  extraMinutes: number;
  extraWhen: "before" | "after";
};

export const DEFAULT_START = "08:30";
export const DEFAULT_ANSWERS: BellAnswers = {
  periodMinutes: 40,
  periods: 8,
  breaks: [
    { after: 3, minutes: 15, label: "Short break" },
    { after: 5, minutes: 40, label: "Lunch" },
  ],
  extraPeriods: 0,
  extraMinutes: 40,
  extraWhen: "after",
};

export const MAX_BREAKS = 5;

/** A sensible next break when someone raises the number of breaks. */
export function defaultBreak(existing: BellBreak[], periods: number): BellBreak {
  const last = existing[existing.length - 1];
  return { after: Math.min((last?.after ?? 0) + 1, Math.max(periods - 1, 1)), minutes: 10, label: "Break" };
}

export const MAX_PERIODS = 12;
/** The server accepts teaching periods numbered 1 to 20 and at most 40 rows. */
const MAX_TEACHING_PERIODS = 20;
const MAX_ROWS = 40;
const END_OF_DAY = 23 * 60 + 59;

let counter = 0;
export const newRowId = () => `row-${(counter += 1)}`;

export function toMinutes(time: string): number | null {
  const match = /^(\d{1,2}):(\d{2})/.exec(time ?? "");
  if (!match) return null;
  const h = Number(match[1]);
  const m = Number(match[2]);
  return h <= 23 && m <= 59 ? h * 60 + m : null;
}

export function fromMinutes(total: number): string {
  const safe = Math.max(0, Math.min(total, END_OF_DAY));
  return `${String(Math.floor(safe / 60)).padStart(2, "0")}:${String(safe % 60).padStart(2, "0")}`;
}

/** Problems with the quick-start answers, keyed by field. Empty object = fine. */
export function validateAnswers(a: BellAnswers): Record<string, string> {
  const problems: Record<string, string> = {};
  if (!Number.isInteger(a.periodMinutes) || a.periodMinutes < 10 || a.periodMinutes > 120)
    problems.periodMinutes = "A period can be 10 to 120 minutes long.";
  if (!Number.isInteger(a.periods) || a.periods < 1 || a.periods > MAX_PERIODS)
    problems.periods = `Use 1 to ${MAX_PERIODS} periods.`;
  const seen = new Set<number>();
  a.breaks.forEach((item, index) => {
    if (!Number.isInteger(item.minutes) || item.minutes < 5 || item.minutes > 120)
      problems[`break${index}Minutes`] = "A break can be 5 to 120 minutes long.";
    if (!Number.isInteger(item.after) || item.after < 1 || item.after >= a.periods)
      problems[`break${index}After`] = "Choose a period before the last one.";
    else if (seen.has(item.after)) problems[`break${index}After`] = "Another break is already after this period.";
    seen.add(item.after);
  });
  if (a.extraPeriods > 0) {
    if (!Number.isInteger(a.extraPeriods) || a.extraPeriods > 6) problems.extraPeriods = "Use 1 to 6 extra classes.";
    if (!Number.isInteger(a.extraMinutes) || a.extraMinutes < 10 || a.extraMinutes > 120)
      problems.extraMinutes = "An extra class can be 10 to 120 minutes long.";
  }
  return problems;
}

/** A full day from the quick-start answers: periods, the chosen breaks, and optional extra classes. */
export function buildRows(a: BellAnswers): BellRow[] {
  const rows: BellRow[] = [];
  const extras = (count: number): BellRow[] =>
    Array.from({ length: Math.max(count, 0) }, () => ({ id: newRowId(), kind: "period" as const, label: "", minutes: a.extraMinutes }));
  if (a.extraWhen === "before") rows.push(...extras(a.extraPeriods));
  for (let period = 1; period <= a.periods; period += 1) {
    rows.push({ id: newRowId(), kind: "period", label: "", minutes: a.periodMinutes });
    const gap = a.breaks.find((item) => item.after === period && period < a.periods);
    if (gap) rows.push({ id: newRowId(), kind: "break", label: gap.label.trim() || "Break", minutes: gap.minutes });
  }
  if (a.extraWhen === "after") rows.push(...extras(a.extraPeriods));
  return rows;
}

/** Work out every start and end time from the school start time. Periods are numbered in order. */
export function computeSlots(start: string, rows: BellRow[]): PeriodStructureSlot[] {
  let at = toMinutes(start) ?? 0;
  let period = 0;
  return rows.map((row, index) => {
    const slot: PeriodStructureSlot = {
      slotOrder: index + 1,
      periodNo: row.kind === "period" ? (period += 1) : null,
      startTime: fromMinutes(at),
      endTime: fromMinutes(at + row.minutes),
      isBreak: row.kind === "break",
      breakLabel: row.kind === "break" ? row.label.trim() || "Break" : null,
    };
    at += row.minutes;
    return slot;
  });
}

export const periodCount = (rows: BellRow[]) => rows.filter((row) => row.kind === "period").length;

/** Plain problems with the school day. Empty object = fine to save. */
export function validateDay(start: string, rows: BellRow[]): Record<string, string> {
  const problems: Record<string, string> = {};
  const first = toMinutes(start);
  if (first === null) problems.start = "Choose the time school starts, for example 08:30.";
  if (periodCount(rows) < 1) problems.rows = "Add at least one period.";
  else if (periodCount(rows) > MAX_TEACHING_PERIODS) problems.rows = `Use at most ${MAX_TEACHING_PERIODS} periods.`;
  else if (rows.length > MAX_ROWS) problems.rows = `Use at most ${MAX_ROWS} rows in a day.`;
  else if (rows.some((row) => !Number.isInteger(row.minutes) || row.minutes < 5 || row.minutes > 180))
    problems.rows = "Every row can be 5 to 180 minutes long.";
  else if (first !== null && first + rows.reduce((sum, row) => sum + row.minutes, 0) > END_OF_DAY)
    problems.rows = "The day would run past midnight. Start earlier or shorten a row.";
  return problems;
}

/** Add a row below row `after` (use -1 to add at the very top). A new period copies the length of the one before it. */
export function addRow(rows: BellRow[], after: number, kind: "period" | "break"): BellRow[] {
  const previousPeriod = [...rows.slice(0, after + 1)].reverse().find((row) => row.kind === "period");
  const anyPeriod = rows.find((row) => row.kind === "period");
  const row: BellRow =
    kind === "period"
      ? { id: newRowId(), kind, label: "", minutes: previousPeriod?.minutes ?? anyPeriod?.minutes ?? 40 }
      : { id: newRowId(), kind, label: "Break", minutes: 10 };
  const next = [...rows];
  next.splice(after + 1, 0, row);
  return next;
}

/** Delete a row. The last teaching period cannot be deleted. */
export function removeRow(rows: BellRow[], index: number): BellRow[] {
  const row = rows[index];
  if (!row) return rows;
  if (row.kind === "period" && periodCount(rows) <= 1) return rows;
  return rows.filter((_, i) => i !== index);
}

/** Move a row up (-1) or down (+1). Times follow automatically. */
export function moveRow(rows: BellRow[], index: number, direction: -1 | 1): BellRow[] {
  const target = index + direction;
  if (index < 0 || index >= rows.length || target < 0 || target >= rows.length) return rows;
  const next = [...rows];
  [next[index], next[target]] = [next[target], next[index]];
  return next;
}

export function updateRow(rows: BellRow[], index: number, patch: Partial<Pick<BellRow, "label" | "minutes">>): BellRow[] {
  return rows.map((row, i) => (i === index ? { ...row, ...patch } : row));
}

export function summarize(start: string, rows: BellRow[]): { periods: number; from: string; to: string } {
  const slots = computeSlots(start, rows);
  return { periods: periodCount(rows), from: slots[0]?.startTime ?? "", to: slots[slots.length - 1]?.endTime ?? "" };
}

/** Summary of saved slots (cards). */
export function summarizeSlots(slots: PeriodStructureSlot[]): { periods: number; from: string; to: string } {
  return {
    periods: slots.filter((s) => !s.isBreak).length,
    from: slots[0]?.startTime.slice(0, 5) ?? "",
    to: slots[slots.length - 1]?.endTime.slice(0, 5) ?? "",
  };
}

/** The quick answers that describe an existing list, so changing one answer starts from the saved day. */
export function answersFromRows(rows: BellRow[]): BellAnswers {
  const periods = Math.min(Math.max(periodCount(rows), 1), MAX_PERIODS);
  const breaks: BellBreak[] = [];
  let done = 0;
  for (const row of rows) {
    if (row.kind === "period") done += 1;
    else if (done >= 1 && done < periods && breaks.length < MAX_BREAKS && !breaks.some((item) => item.after === done))
      breaks.push({ after: done, minutes: row.minutes, label: row.label });
  }
  const first = rows.find((row) => row.kind === "period");
  return { ...DEFAULT_ANSWERS, periods, periodMinutes: first?.minutes ?? DEFAULT_ANSWERS.periodMinutes, breaks };
}

/** Turn saved slots back into a start time and rows (used when changing a saved schedule). */
export function rowsFromSlots(slots: PeriodStructureSlot[]): { start: string; rows: BellRow[] } {
  const start = slots[0]?.startTime.slice(0, 5) ?? DEFAULT_START;
  const rows = slots.map<BellRow>((slot) => ({
    id: newRowId(),
    kind: slot.isBreak ? "break" : "period",
    label: slot.isBreak ? (slot.breakLabel ?? "Break") : "",
    minutes: Math.max(1, (toMinutes(slot.endTime) ?? 0) - (toMinutes(slot.startTime) ?? 0)),
  }));
  return { start, rows };
}
