import type { AxiosError } from "axios";

/**
 * The ONE place that turns a failed request (or any thrown value) into a plain-language sentence
 * with a next step. Screens, hooks (useFeedback, useFormErrors) and toasts all go through
 * getApiErrorMessage; never render `err.message` or a backend code yourself.
 *
 * Old import paths keep working: `services/apiHelper` and `services` re-export everything here.
 */

export type ApiErrorResponse = {
  message?: string;
  error?: string;
  details?: string;
  code?: string;
  /** Present on a 403 whose action the backend could identify (ActionCatalog.description). */
  actionCode?: string;
  actionDescription?: string;
  /** At most 2 role names, highest organisational priority first; never present for a
   * sensitive/locked action - see PermissionEvaluatorService.heldByRoleNames. */
  heldBy?: string[];
  errors?: Record<string, string>;
  /** Spring @Valid field-level errors: { fieldName: "error message" } */
  fieldErrors?: Record<string, string>;
};

export type ApiError = AxiosError<ApiErrorResponse>;

/** The structured shape a Permission Denied screen state renders - see PermissionDeniedState. */
export type PermissionDenialDetails = {
  reasonCode: string | null;
  actionCode: string | null;
  actionDescription: string | null;
  /** At most 2 names. Empty when the backend withheld them (sensitive action) or none apply. */
  heldBy: string[];
  message: string;
};

/** Plain-language messages, each with a next step. Exported so tests and screens can compare. */
export const API_ERROR_TEXT = {
  generic: "Something went wrong. Please try again.",
  network: "We couldn't reach the server. Check your internet connection and try again.",
  timeout: "The server took too long to answer. Wait a moment and try again.",
  cancelled: "The request was cancelled. Try again if you still need it.",
  session: "Your session has expired. Please sign in again.",
  forbidden: "You do not have permission to perform this action. Switch to a role that can, or ask the person who manages roles to give you access.",
  roleForbidden: "Your current role cannot do this. Switch to a role that can, or ask the person who manages roles to give you access.",
  notFound: "We couldn't find that record. It may have been removed. Refresh the page and try again.",
  changed: "This record was changed by someone else. Refresh it and try again.",
  duplicate: "This value is already in use. Use a different one and try again.",
  tooLarge: "The file is too large. Choose a smaller file and try again.",
  tooMany: "Too many attempts in a short time. Wait a minute and try again.",
  rule: "This could not be saved because it breaks a rule for this record. Check the details you entered, such as dates, status and amounts, and try again.",
  badRequest: "Something in this request was not valid. Refresh the page and try again.",
  validation: "Please check the information you entered and try again.",
  server: "The server encountered an error. Please try again later. If it keeps happening, contact support.",
} as const;

function isAxiosLike(error: unknown): error is ApiError {
  return Boolean(error && typeof error === "object" && "isAxiosError" in error);
}

function forbiddenMessage(data: ApiErrorResponse | undefined): string {
  if (data?.actionDescription) {
    return data.heldBy && data.heldBy.length > 0
      ? `You don't have permission to ${data.actionDescription}. Ask a ${data.heldBy.join(" or ")} to do this, or switch to a role that can.`
      : `You don't have permission to ${data.actionDescription}. Ask the person who manages roles to give you access.`;
  }
  return API_ERROR_TEXT.forbidden;
}

/**
 * Reads the structured 403 body GlobalExceptionHandler.handleUnauthorized sends, for a
 * Permission Denied screen state to render. Returns null for anything that isn't a 403, so
 * callers can tell "not a permission error" apart from "a permission error with no detail".
 */
export function getPermissionDenialDetails(error: unknown): PermissionDenialDetails | null {
  if (!isAxiosLike(error)) return null;
  if (error.response?.status !== 403) return null;
  const data = error.response.data;
  return {
    reasonCode: data?.code ?? null,
    actionCode: data?.actionCode ?? null,
    actionDescription: data?.actionDescription ?? null,
    heldBy: data?.heldBy ?? [],
    message: forbiddenMessage(data),
  };
}

/** Text that is a code, a stack/class name, a JS runtime error or transport detail - never shown. */
const TECHNICAL_TEXT: RegExp[] = [
  /^[A-Z][A-Z0-9_]{2,}$/, // bare code: VALIDATION_FAILED
  /^(?:org\.springframework|java\.|javax\.|jakarta\.|com\.edu360\.)/,
  /\b(?:undefined|null|NaN)\b/,
  /is not a function|is not defined|cannot read propert|cannot set propert|unexpected token|is not iterable/i,
  /request failed with status code|network error|failed to fetch|timeout of \d+ms|ERR_[A-Z_]+/i,
  /\bJSON\b|malformed|\[object |stack trace|exception\b/i,
  /invalid parameter:|required (?:parameter|header) '/i,
  /[{}<>]|https?:\/\//,
];

function isTechnical(text: string): boolean {
  const value = text.trim();
  return !value || TECHNICAL_TEXT.some((pattern) => pattern.test(value));
}

/** Strips correlation ids and "(code: X)" tails; returns null if what is left is not for people. */
function cleanUserMessage(value: string | undefined | null): string | null {
  if (!value) return null;
  if (/does not hold (?:action|permission)\s+[A-Z0-9_]+/i.test(value)) return API_ERROR_TEXT.roleForbidden;
  if (/violates a business rule constraint|BUSINESS_RULE_VIOLATION/i.test(value)) return API_ERROR_TEXT.rule;
  const cleaned = value
    .replace(/\s*(?:please contact support quoting\s*)?correlation\s*id\s*:\s*[a-f0-9-]{8,}\.?/gi, "")
    .replace(/\s*\(?(?:code|error)\s*:\s*[A-Z][A-Z0-9_]{2,}\)?/g, "")
    .replace(/\s*\(HTTP \d{3}[^)]*\)/g, "")
    .trim();
  return isTechnical(cleaned) ? null : cleaned;
}

/** A thrown Error's text is shown only when it reads like a sentence written for people. */
function looksLikeSentence(text: string): boolean {
  return /^[A-Z][\s\S]{3,}[.!?]$/.test(text.trim());
}

/** "staffCode" -> "staff code", "address.line1" -> "address line1". */
function fieldWords(field: string): string {
  return field
    .replace(/([a-z0-9])([A-Z])/g, "$1 $2")
    .replace(/[._]+/g, " ")
    .trim()
    .toLowerCase();
}

function friendlyValidationMessage(field: string, message: string | undefined): string {
  const value = message ?? "";
  // A server message already written for people ("Enter the date the person left service.") is shown as it is.
  const written = cleanUserMessage(value);
  if (written && /^[A-Z]/.test(written) && looksLikeSentence(written) && written.length > 12 && !/^(?:must|should)\b/i.test(written)) {
    return written;
  }
  if (/already exists|duplicate|already in use|is taken/i.test(value)) {
    return cleanUserMessage(value) ?? "This value is already in use.";
  }
  if (/email/i.test(field) || /well-formed email|invalid email/i.test(value)) {
    return "Enter a valid email address.";
  }
  if (/(phone|mobile|telephone)/i.test(field) || /(phone|mobile).*(valid|well-formed)|(valid|well-formed).*(phone|mobile)/i.test(value)) {
    return "Enter a valid mobile number with country code.";
  }
  if (/must not be blank|must not be empty|must not be null|required/i.test(value)) {
    return "This field is required.";
  }
  return field ? `Check the ${fieldWords(field)} field.` : "Please check this field.";
}

function validationFailureMessage(data: ApiErrorResponse | undefined): string {
  const fields = data?.fieldErrors ?? data?.errors;
  if (fields && Object.keys(fields).length > 0) {
    return [...new Set(Object.entries(fields).map(([field, message]) => friendlyValidationMessage(field, message)))].join(" ");
  }
  const text = [data?.message, data?.error, data?.details].filter(Boolean).join(" ");
  if (/already exists|duplicate|already in use|is taken/i.test(text)) {
    return cleanUserMessage(text) ?? API_ERROR_TEXT.duplicate;
  }
  if (/email/i.test(text) && /well-formed|invalid/i.test(text)) return "Enter a valid email address.";
  if (/(phone|mobile)/i.test(text) && /(valid|well-formed|invalid)/i.test(text)) {
    return "Enter a valid mobile number with country code.";
  }
  // A rule written for people ("Staff ID style must contain ...") beats the generic line.
  const own = cleanUserMessage(data?.message);
  if (own && /^[A-Z]/.test(own) && looksLikeSentence(own) && own.length > 12 && !/constraint violated|validation failed/i.test(own)) {
    return own;
  }
  return API_ERROR_TEXT.validation;
}

function isValidationFailure(data: ApiErrorResponse | undefined): boolean {
  return data?.code === "VALIDATION_FAILED" ||
    Boolean(data?.fieldErrors || data?.errors) ||
    /VALIDATION_FAILED/.test(data?.message ?? "") ||
    /VALIDATION_FAILED/.test(data?.error ?? "");
}

function serverText(data: ApiErrorResponse | undefined): string | null {
  return cleanUserMessage(data?.message) ?? cleanUserMessage(data?.error) ?? cleanUserMessage(data?.details);
}

function axiosMessage(error: ApiError): string {
  const response = error.response;
  if (!response) {
    if (error.code === "ERR_CANCELED") return API_ERROR_TEXT.cancelled;
    if (error.code === "ECONNABORTED" || error.code === "ETIMEDOUT") return API_ERROR_TEXT.timeout;
    return API_ERROR_TEXT.network;
  }
  const { status, data } = response;
  if (status === 401) return API_ERROR_TEXT.session;
  if (status === 403) return forbiddenMessage(data);
  if (isValidationFailure(data)) return validationFailureMessage(data);
  if (status === 404) {
    // A linked record is wrong (not the one on screen): say which, when the server wrote a sentence for people.
    const text = data?.code === "REFERENCE_NOT_FOUND" ? serverText(data) : null;
    return text && !/referenced entity/i.test(text) ? text : API_ERROR_TEXT.notFound;
  }
  if (status === 412 || data?.code === "VERSION_CONFLICT") return API_ERROR_TEXT.changed;
  if (status === 409) {
    const text = serverText(data);
    if (data?.code === "DUPLICATE_RESOURCE" || /already exists|duplicate|already in use|is taken/i.test(text ?? "")) {
      return text ?? API_ERROR_TEXT.duplicate;
    }
    // Business conflicts (term locked, room booked, ...) carry a sentence the server wrote for people.
    return text ?? API_ERROR_TEXT.changed;
  }
  if (status === 413) return API_ERROR_TEXT.tooLarge;
  if (status === 429) return API_ERROR_TEXT.tooMany;
  // The virus check is down: the server says so in plain words, and "try again later" is the right advice.
  if (data?.code === "FILE_CHECK_UNAVAILABLE") return serverText(data) ?? API_ERROR_TEXT.server;
  if (status >= 500) return API_ERROR_TEXT.server;
  return serverText(data) ?? (status === 400 ? API_ERROR_TEXT.badRequest : API_ERROR_TEXT.generic);
}

/**
 * Turns whatever was thrown into one plain sentence with a next step. Handles axios errors
 * (network, timeout, 401, 403 with action/role hints, 404, 409/412, 413, 422, 429, 5xx and
 * validation), plain strings, and Errors thrown by our own code. A thrown Error's text is used
 * only when it reads like a sentence for people; JS runtime errors and codes never reach the UI.
 */
export function getApiErrorMessage(error: unknown): string {
  if (typeof error === "string") return cleanUserMessage(error) ?? API_ERROR_TEXT.generic;
  if (isAxiosLike(error)) return axiosMessage(error);
  if (error instanceof Error) {
    if (error instanceof TypeError || error instanceof ReferenceError || error instanceof SyntaxError || error instanceof RangeError) {
      return API_ERROR_TEXT.generic;
    }
    const text = cleanUserMessage(error.message);
    return text && looksLikeSentence(text) ? text : API_ERROR_TEXT.generic;
  }
  return API_ERROR_TEXT.generic;
}

/**
 * Extracts per-field validation errors from a Spring @Valid failure response (or a 409 duplicate
 * that names its field), already rewritten into plain language. Empty object otherwise, so callers
 * can spread it into form state without null checks.
 */
export function getApiFieldErrors(error: unknown): Record<string, string> {
  if (!isAxiosLike(error)) return {};
  const data = error.response?.data;
  const fields = (data?.fieldErrors && typeof data.fieldErrors === "object" ? data.fieldErrors : undefined) ??
    (data?.errors && typeof data.errors === "object" ? data.errors : undefined);
  if (!fields) return {};
  return Object.fromEntries(Object.entries(fields).map(([field, message]) => [field, friendlyValidationMessage(field, message)]));
}

/** True for a 401: the session layer (axiosInterceptor) already handles it, so screens should not announce it again. */
export function isSessionExpiredError(error: unknown): boolean {
  return isAxiosLike(error) && error.response?.status === 401;
}
