/** One active subject + teacher allocation, as GET /requirements/grid returns it. */
export type GridAllocation = {
  subject_allocation_id: string;
  section_id: string | null;
  subject_group_id: string | null;
  class_id: string | null;
  class_name: string | null;
  section_name: string;
  subject_id: string;
  subject_name: string;
  teacher_name: string;
  periods_per_week: number | null;
  max_per_day: number | null;
  needs_double_period: boolean;
  preferred_part_of_day: string;
  required_room_kind: string | null;
  /** Teaching periods the section has in a week (bell schedule × working days); null with no bell schedule. */
  periods_in_week?: number | null;
};

/** How a subject is taught in a whole class: applied to every section and teacher of that class. */
export type SubjectSettings = {
  maxPerDay: string;
  preferred: "ANY" | "MORNING" | "AFTERNOON";
  roomKind: string;
  double: boolean;
};

export const DEFAULT_SETTINGS: SubjectSettings = { maxPerDay: "2", preferred: "ANY", roomKind: "", double: false };
export const MAX_PERIODS = 40;

/** Rows group elective groups (no class) under one heading. */
export const NO_CLASS = "groups";
export const classKeyOf = (a: GridAllocation) => a.class_id ?? NO_CLASS;
export const rowKeyOf = (a: GridAllocation) => a.section_id ?? a.subject_group_id ?? a.subject_allocation_id;
export const cellKeyOf = (a: GridAllocation) => `${rowKeyOf(a)}|${a.subject_id}`;
export const settingsKeyOf = (a: GridAllocation) => `${classKeyOf(a)}|${a.subject_id}`;

/**
 * Shares a cell's weekly periods between the teachers who are not left out: as even as possible, the extra
 * periods going to the first teachers (7 between 2 → 4 + 3). Left-out teachers get 0.
 */
export function evenSplit(total: number, teacherIds: string[], leftOut: Set<string>): Record<string, number> {
  const included = teacherIds.filter((id) => !leftOut.has(id));
  const out: Record<string, number> = {};
  for (const id of teacherIds) out[id] = 0;
  if (included.length === 0 || !Number.isFinite(total) || total <= 0) return out;
  const base = Math.floor(total / included.length);
  let extra = total - base * included.length;
  for (const id of included) {
    out[id] = base + (extra > 0 ? 1 : 0);
    if (extra > 0) extra -= 1;
  }
  return out;
}

/** A cell's total as typed: a whole number 1-40, or null when empty/invalid. */
export function parseTotal(value: string | undefined): number | null {
  if (value == null || value.trim() === "") return null;
  const n = Number(value);
  return Number.isInteger(n) && n >= 1 && n <= MAX_PERIODS ? n : null;
}

/** "" when the typed total is fine (or empty), otherwise what is wrong. */
export function totalProblem(value: string | undefined): string {
  if (value == null || value.trim() === "") return "";
  return parseTotal(value) == null ? `Use a whole number from 1 to ${MAX_PERIODS}.` : "";
}
