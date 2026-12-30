import type { RiskLevel, RiskReason, RiskRow } from "./api/riskApi";

type Facts = Pick<RiskRow, "attendancePercent" | "absentDaysInRow" | "lowMarkSubjects" | "missedAssignments">;

export const percentText = (value?: number | null) => (value == null ? "Not marked yet" : `${Number(value)}%`);
const count = (value: number, one: string, many = `${one}s`) => `${value} ${value === 1 ? one : many}`;

/** Staff words. The level is always written, never shown by colour alone. */
export const STAFF_LEVEL: Record<RiskLevel, { label: string; tone: "danger" | "warning" | "neutral" }> = {
  CRITICAL: { label: "Critical", tone: "danger" },
  WARNING: { label: "Warning", tone: "warning" },
  NORMAL: { label: "Attendance is fine", tone: "neutral" },
};

/** Kind words for the student and parents, the same as on the parent dashboard. */
export const FAMILY_LEVEL: Record<RiskLevel, { label: string; tone: "success" | "info" }> = {
  NORMAL: { label: "On track", tone: "success" },
  WARNING: { label: "Needs attention", tone: "info" },
  CRITICAL: { label: "Needs support", tone: "info" },
};

export function staffReason(reason: RiskReason, facts: Facts): string {
  switch (reason) {
    case "LOW_ATTENDANCE":
      return `Low attendance (${percentText(facts.attendancePercent)})`;
    case "ABSENT_IN_A_ROW":
      return `Absent ${count(facts.absentDaysInRow ?? 0, "day")} in a row`;
    case "LOW_MARKS":
      return `Below pass mark: ${facts.lowMarkSubjects ?? "a subject"}`;
    case "MISSED_ASSIGNMENTS":
      return `${count(facts.missedAssignments ?? 0, "missed assignment")} in 30 days`;
  }
}

export function familyReason(reason: RiskReason, facts: Facts & { expectedPercent?: number }): string {
  switch (reason) {
    case "LOW_ATTENDANCE":
      return `Attendance is ${percentText(facts.attendancePercent)}. We hope for at least ${facts.expectedPercent ?? 75}%.`;
    case "ABSENT_IN_A_ROW":
      return `Absent for the last ${count(facts.absentDaysInRow ?? 0, "working day")}.`;
    case "LOW_MARKS":
      return `Marks were below the pass mark in ${facts.lowMarkSubjects ?? "a subject"}.`;
    case "MISSED_ASSIGNMENTS":
      return `${count(facts.missedAssignments ?? 0, "assignment was", "assignments were")} not handed in during the last 30 days.`;
  }
}
