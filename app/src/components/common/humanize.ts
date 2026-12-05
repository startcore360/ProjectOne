/** "LEAVE_OF_ABSENCE" becomes "Leave of absence". Shared by screens that show stored codes to people. */
export function humanizeCode(code: unknown): string {
  const text = String(code ?? "").trim();
  if (!text) return "";
  const lower = text.replace(/_/g, " ").toLowerCase();
  return lower.charAt(0).toUpperCase() + lower.slice(1);
}
