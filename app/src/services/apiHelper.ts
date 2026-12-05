// Small shared helpers for talking to the backend API: building URLs and turning a filter
// object into a "?key=value" query string. Error-to-message logic lives in lib/apiErrors.ts and
// is re-exported here so the old import paths keep working.
import { getApiErrorMessage } from "../lib/apiErrors";

export {
  API_ERROR_TEXT,
  getApiErrorMessage,
  getApiFieldErrors,
  getPermissionDenialDetails,
  isSessionExpiredError,
} from "../lib/apiErrors";
export type { ApiError, ApiErrorResponse, PermissionDenialDetails } from "../lib/apiErrors";

export class ApiHelper {
  static getUrl(path: string): string {
    const normalizedPath = path.replace(/^\/+/, "");
    return `/api/${normalizedPath}`;
  }

  /** Same as getApiErrorMessage (lib/apiErrors), kept for existing callers. */
  static normalizeError(error: unknown): string {
    return getApiErrorMessage(error);
  }

  static toQueryString(
    params: Record<string, string | number | boolean | null | undefined>,
  ): string {
    const query = new URLSearchParams();

    Object.entries(params).forEach(([key, value]) => {
      if (value !== null && value !== undefined && value !== "") {
        query.set(key, String(value));
      }
    });

    const serialized = query.toString();
    return serialized ? `?${serialized}` : "";
  }
}
