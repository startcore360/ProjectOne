import type { BadgeTone } from "../../../design-system/components";
import { getApiErrorMessage, type ApiError } from "../../../services/apiHelper";
import { CHECKIN_LIMITS, type LocationConfigRequest } from "../api/staffCheckInApi";

/**
 * Wording rules for this feature:
 *  - CHECK_IN_ONLY is its own state. It is never called present or absent.
 *  - The liveness score only says the capture looked like a live camera sequence. It is never
 *    called face verification or identity confirmation.
 */
export const STATUS_PRESENTATION: Record<string, { label: string; tone: BadgeTone; description: string }> = {
  PRESENT: {
    label: "Present",
    tone: "success",
    description: "Your check-in was accepted and you are marked present.",
  },
  PROVISIONAL: {
    label: "Awaiting approval",
    tone: "warning",
    description: "Your check-in was recorded and is waiting for your approver to review it.",
  },
  CHECK_IN_ONLY: {
    label: "Check-in only",
    tone: "info",
    description: "Your check-in was recorded but was not reviewed by the end of the day. It is not counted as present or absent until an approver decides it.",
  },
  REJECTED: {
    label: "Rejected",
    tone: "danger",
    description: "Your approver rejected this check-in.",
  },
};

export function statusPresentation(status: string) {
  return STATUS_PRESENTATION[status] ?? {
    label: status.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase()),
    tone: "neutral" as BadgeTone,
    description: "",
  };
}

export function formatDateTime(value?: string | null): string {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
}

export function formatMeters(value?: number | null): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return "—";
  const n = Number(value);
  return n >= 1000 ? `${(n / 1000).toFixed(2)} km` : `${Math.round(n)} m`;
}

export function formatScore(value?: number | null): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return "—";
  return Number(value).toFixed(2);
}

/** A YYYY-MM-DD calendar date (e.g. attendanceDate) shown as a date, without any timezone shift. */
export function formatCalendarDate(value?: string | null): string {
  if (!value || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return "—";
  const [y, m, d] = value.split("-").map(Number);
  return new Date(y, m - 1, d).toLocaleDateString(undefined, { dateStyle: "medium" });
}

export function formatCoordinates(latitude?: number | null, longitude?: number | null): string {
  if (latitude === null || latitude === undefined || longitude === null || longitude === undefined) return "—";
  return `${Number(latitude).toFixed(6)}, ${Number(longitude).toFixed(6)}`;
}

// --------------------------------------------------------------------------- server errors

export type ServerProblem = {
  status: number | null;
  code: string | null;
  /** The server's own sentence when it sent one, else a friendly fallback. */
  message: string;
  /** What the person can do about it. */
  hint: string | null;
};

const CHECKIN_HINTS: Record<string, string> = {
  OUTSIDE_GEOFENCE: "Move onto the campus, closer to the main building, then try again. Check-in only works inside the area your institution has set.",
  GPS_ACCURACY_TOO_LOW: "Turn on precise location for this browser, move near a window or outdoors, wait a few seconds, then try again.",
  CHECKIN_LOCATION_NOT_CONFIGURED: "Ask your Principal to set the campus check-in location first.",
  PHOTO_NOT_FRESH: "Take a new selfie and submit it straight away.",
  PHOTO_ALREADY_USED: "Take a new selfie and try again.",
  FILE_TYPE_NOT_ALLOWED: "Take a new selfie with the camera and try again.",
  FILE_NOT_AVAILABLE: "Take a new selfie and try again.",
  PAYLOAD_TOO_LARGE: "Try again. If it keeps happening, use a different browser or device.",
  ACTIVE_ROLE_REQUIRED: "Choose your role from the role switcher, then try again.",
  NO_ACTIVE_ASSIGNMENT: "Ask your administrator to check your staff assignment.",
  STAFF_ASSIGNMENT_AMBIGUOUS: "Switch to the role for the institution you are checking in at, then try again.",
  STAFF_INSTITUTION_REQUIRED: "Ask your administrator to check your staff assignment.",
  VERSION_CONFLICT: "Someone else saved a change. Reload to see the latest settings, then make your change again.",
  CHECKIN_CONSENT_REQUIRED: "Read the notice above and press I understand, continue. Then check in again.",
  CONSENT_VERSION_MISMATCH: "Reload the page to see the latest notice.",
};

export function readServerProblem(error: unknown): ServerProblem {
  if (error && typeof error === "object" && "isAxiosError" in error) {
    const apiError = error as ApiError;
    const status = apiError.response?.status ?? null;
    const data = apiError.response?.data;
    const code = data?.code ?? null;
    const serverText = (data?.message || data?.error || "").trim();
    // For rule refusals (4xx other than auth) the server sentence is written for people: show it.
    const useServerText = status !== null && status >= 400 && status < 500 && status !== 401 && status !== 403
      && serverText !== "" && !/^[A-Z][A-Z0-9_]+$/.test(serverText);
    return {
      status,
      code,
      message: useServerText ? serverText : getApiErrorMessage(error),
      hint: code ? CHECKIN_HINTS[code] ?? null : null,
    };
  }
  return { status: null, code: null, message: getApiErrorMessage(error), hint: null };
}

// --------------------------------------------------------------------------- consent

/**
 * The consent wording this screen shows. It must match StaffCheckInService.CONSENT_TEXT_VERSION:
 * consent is recorded on the server for the version the server reports, and the server refuses a
 * stale one. Change both together whenever the wording changes.
 */
export const CONSENT_TEXT_VERSION = "staff-checkin-consent-v2";

/** The notice shown before the first check-in; retention is stated as the institution enforces it. */
export function consentPoints(retentionDays: number | null): string[] {
  return [
    "We take a photo with your camera at the moment you check in. You cannot upload a saved photo.",
    "We read your location once, with its accuracy, to check that you are on campus. We do not track you after that.",
    "The photos are checked only for signs of a live camera. They are not used to recognise your face.",
    "You and the person who reviews your check-in can see the photo, time and location. Viewing someone else's photo is recorded.",
    retentionDays
      ? `Your check-in photo is deleted automatically ${retentionDays} days after you check in, once the check-in has been decided. It is kept longer only if it is under a legal hold. Your attendance record (date, time, status and distance from campus) is kept as part of your work record.`
      : "Your institution sets how long check-in photos are kept. Your attendance record (date, time, status and distance from campus) is kept as part of your work record.",
  ];
}

// --------------------------------------------------------------------------- settings form

export type LocationFormValues = {
  latitude: string;
  longitude: string;
  radiusMeters: string;
  gpsAccuracyThresholdMeters: string;
  timezone: string;
  retentionDays: string;
  approverForPrincipalRole: string;
  /** Readable place name or address of the point. Optional; display only. */
  addressText: string;
};

export type LocationFormErrors = Partial<Record<keyof LocationFormValues, string>>;

export function isValidTimeZone(zone: string): boolean {
  if (!zone.trim()) return false;
  try {
    new Intl.DateTimeFormat("en-US", { timeZone: zone.trim() });
    return true;
  } catch {
    return false;
  }
}

function decimal(value: string): number | null {
  if (!/^\s*-?\d+(\.\d+)?\s*$/.test(value)) return null;
  return Number(value);
}

function wholeNumber(value: string): number | null {
  if (!/^\s*\d+\s*$/.test(value)) return null;
  return Number(value);
}

/** Same limits as AttendanceLocationConfigService.upsert; the server still re-checks everything. */
export function validateLocationForm(values: LocationFormValues): LocationFormErrors {
  const errors: LocationFormErrors = {};
  const lat = decimal(values.latitude);
  if (lat === null || Math.abs(lat) > 90) errors.latitude = "Enter a latitude between -90 and 90.";
  const lng = decimal(values.longitude);
  if (lng === null || Math.abs(lng) > 180) errors.longitude = "Enter a longitude between -180 and 180.";
  const radius = wholeNumber(values.radiusMeters);
  if (radius === null || radius < 1 || radius > CHECKIN_LIMITS.maxRadiusMeters) {
    errors.radiusMeters = `Enter a whole number of metres from 1 to ${CHECKIN_LIMITS.maxRadiusMeters}.`;
  }
  const accuracy = wholeNumber(values.gpsAccuracyThresholdMeters);
  if (accuracy === null || accuracy < 1 || accuracy > CHECKIN_LIMITS.maxAccuracyThresholdMeters) {
    errors.gpsAccuracyThresholdMeters = `Enter a whole number of metres from 1 to ${CHECKIN_LIMITS.maxAccuracyThresholdMeters}.`;
  }
  if (!isValidTimeZone(values.timezone)) errors.timezone = "Enter a valid time zone, for example Asia/Kolkata.";
  const retention = wholeNumber(values.retentionDays);
  if (retention === null || retention < 1 || retention > 2_147_483_647) errors.retentionDays = "Enter a whole number of days, 1 or more.";
  if (values.addressText.length > 500) errors.addressText = "Keep the address under 500 characters.";
  return errors;
}

export function toLocationRequest(values: LocationFormValues, expectedRowVersion: number | null): LocationConfigRequest {
  return {
    latitude: Number(values.latitude),
    longitude: Number(values.longitude),
    radiusMeters: Number(values.radiusMeters),
    gpsAccuracyThresholdMeters: Number(values.gpsAccuracyThresholdMeters),
    timezone: values.timezone.trim(),
    retentionDays: Number(values.retentionDays),
    approverForPrincipalRole: values.approverForPrincipalRole.trim() || null,
    expectedRowVersion,
    addressText: values.addressText.trim() || null,
  };
}
