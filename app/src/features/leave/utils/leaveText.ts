import type { ReasonRequest } from "../../../design-system/components";
import { formatDay } from "../../../utils/dateUtils";

export function leaveDates(from: string, to: string): string {
  return from === to ? formatDay(from) : `${formatDay(from)} to ${formatDay(to)}`;
}

export function leaveLength(unit: string, days: number): string {
  if (unit === "HALF_DAY") return "Half day";
  return days === 1 ? "1 day" : `${days} days`;
}

/** Asks for the reason of a cancellation until it has 5 to 500 characters. null when the person changes their mind. */
export async function askCancelReason(
  ask: (request: ReasonRequest) => Promise<string | null>,
  description: string,
): Promise<string | null> {
  let typed = "";
  let error: string | undefined;
  for (;;) {
    const answer = await ask({
      title: "Cancel this leave",
      description,
      label: "Reason for cancelling",
      confirmLabel: "Cancel leave",
      confirmTone: "danger",
      initialValue: typed,
      error,
    });
    if (answer === null) return null;
    if (answer.length >= 5 && answer.length <= 500) return answer;
    typed = answer;
    error = "Write a reason of 5 to 500 characters.";
  }
}

/** What to tell the person after a cancellation, with the payroll months that still contain the old leave. */
export function payrollWarning(months: readonly string[] | undefined): string {
  if (!months || months.length === 0) return "";
  return `The payroll for ${months.join(" and ")} was already prepared with this leave in it. Ask the person who prepares payroll to check it before it is approved.`;
}
