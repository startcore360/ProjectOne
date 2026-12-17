/**
 * WHAT: Turns any thrown error into one plain-English sentence for the screen.
 * WHY: Raw "Request failed with status code 422" or internal codes must never reach the user.
 */
export function plainError(err: unknown, fallback: string): string {
  const response = (err as { response?: { status?: number; data?: { message?: unknown; error?: unknown } } })?.response;
  const serverMessage = response?.data?.message;
  const looksTechnical = (text: string) =>
    /status code|exception|\bhttp\b|\b[A-Z][A-Z0-9]*_[A-Z0-9_]+\b|\bat [\w.$]+\(/i.test(text) || text.length > 220;
  if (typeof serverMessage === "string" && serverMessage.trim() && !looksTechnical(serverMessage)) {
    return serverMessage.trim();
  }
  const status = response?.status;
  if (status === 400 || status === 422) return "Some details are not valid. Please check the form and try again.";
  if (status === 401) return "Your session has ended. Please sign in again.";
  if (status === 403) return "You do not have permission to do this.";
  if (status === 404) return "We could not find this item. It may have been removed. Please refresh.";
  if (status === 409 || status === 412) return "This item was changed by someone else. Please refresh and try again.";
  if (status && status >= 500) return "Something went wrong on our side. Please try again in a moment.";
  const message = err instanceof Error ? err.message : "";
  if (message && !looksTechnical(message)) return message;
  return fallback;
}
