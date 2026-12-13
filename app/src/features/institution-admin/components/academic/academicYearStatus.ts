/** The next step a year can take: Planned -> start, Active -> close, Closed -> reopen. */
export type YearStatusAction = "start" | "close" | "reopen";

export function yearStatusAction(status: string): YearStatusAction {
  if (status === "PLANNED") return "start";
  if (status === "ACTIVE") return "close";
  return "reopen";
}

export const YEAR_ACTION_LABEL: Record<YearStatusAction, string> = {
  start: "Start year",
  close: "Close year",
  reopen: "Reopen year",
};
