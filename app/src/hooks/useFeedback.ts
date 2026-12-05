import { toast } from "../design-system/components/toastRegistry";
import { API_ERROR_TEXT, getApiErrorMessage, getApiFieldErrors, isSessionExpiredError } from "../lib/apiErrors";

/**
 * ONE feedback standard. Pick the channel by the kind of event, never by taste:
 *
 * | Event                                   | Use                                              |
 * |-----------------------------------------|--------------------------------------------------|
 * | Quick success (saved, copied, sent)     | `success(msg)` -> toast, ~4s, polite             |
 * | Background/neutral info                 | `info(msg)` -> toast, ~4s, polite                |
 * | Action failed, no form on screen        | `error(err)` -> toast, ~8s, close button, assertive |
 * | Form submit failed                      | `formError(err)` -> inline <Notice tone="danger"> + `fieldErrors(err)` on fields (no toast) |
 * | Page/section failed to load             | <ErrorState> with Retry (no toast)               |
 * | Risky / irreversible action             | `useConfirm()` before the call (never a toast)   |
 *
 * Never report one event twice: a form error goes inline only; a 401 is already handled by the
 * session layer, so `error()` stays silent for it; the toast registry drops a message that is
 * already on screen.
 */
export interface FeedbackToastOptions {
  /** Second line under the message. */
  description?: string;
  /** Optional button inside the toast (e.g. "Undo", "View"). */
  action?: { label: string; onClick: () => void };
  /** Override the default duration (ms). */
  duration?: number;
}

export interface FeedbackErrorOptions extends FeedbackToastOptions {
  /** Short heading, e.g. "Could not save the timetable". The plain-language reason goes under it. */
  title?: string;
  /** Text to use instead of the generic sentence when nothing more specific is known. */
  fallback?: string;
}

export interface Feedback {
  /** Quick success toast. Returns the toast id. */
  success: (message: string, options?: FeedbackToastOptions) => string;
  /** Neutral information toast. Returns the toast id. */
  info: (message: string, options?: FeedbackToastOptions) => string;
  /**
   * Error toast for an action that failed outside a form. Accepts the caught error or a message.
   * Returns the toast id, or null when nothing was shown (401: the session layer handles it).
   */
  error: (errorOrMessage: unknown, options?: FeedbackErrorOptions) => string | null;
  /**
   * Text for the inline <Notice tone="danger"> above a form after a failed submit. Never toasts.
   * When the server flagged specific fields it points the user at them; show those with
   * `fieldErrors(err)` next to each field.
   */
  formError: (error: unknown, fallback?: string) => string;
  /** Per-field messages (plain language) from a validation failure; {} otherwise. */
  fieldErrors: (error: unknown) => Record<string, string>;
  /** Plain-language sentence for any error (same as getApiErrorMessage). */
  message: (error: unknown) => string;
  /** Close one toast (or the latest). */
  dismiss: (id?: string) => void;
}

export const FIELD_ERRORS_SUMMARY = "Some fields need attention. Check the highlighted fields and try again.";

function messageWithFallback(error: unknown, fallback?: string): string {
  const text = getApiErrorMessage(error);
  return fallback && text === API_ERROR_TEXT.generic ? fallback : text;
}

/** The same API as useFeedback, usable outside React components (services, event handlers). */
export const feedback: Feedback = {
  success: (message, options) =>
    toast.success(message, options?.description, { action: options?.action, alertDuration: options?.duration }),
  info: (message, options) =>
    toast.info(message, options?.description, { action: options?.action, alertDuration: options?.duration }),
  error: (errorOrMessage, options) => {
    if (isSessionExpiredError(errorOrMessage)) return null;
    const text = messageWithFallback(errorOrMessage, options?.fallback);
    const extra = { action: options?.action, alertDuration: options?.duration };
    return options?.title
      ? toast.error(options.title, options.description ?? text, extra)
      : toast.error(text, options?.description, extra);
  },
  formError: (error, fallback) =>
    Object.keys(getApiFieldErrors(error)).length > 0 ? FIELD_ERRORS_SUMMARY : messageWithFallback(error, fallback),
  fieldErrors: getApiFieldErrors,
  message: getApiErrorMessage,
  dismiss: (id) => toast.dismiss(id),
};

/**
 * Shared feedback helpers for screens. Stateless: the inline form message is yours to keep in
 * state (or use useFormErrors, which follows the same rule).
 *
 *   const notify = useFeedback();
 *   try { await save(); notify.success("Timetable saved."); }
 *   catch (err) { setFormMessage(notify.formError(err)); setFieldErrors(notify.fieldErrors(err)); }
 */
export function useFeedback(): Feedback {
  // A stable module object: safe in effect deps and callbacks without re-renders.
  return feedback;
}
