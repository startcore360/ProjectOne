import api from "../../../services/axios";

/**
 * GET with in-flight de-duplication.
 *
 * Several dashboard tiles can ask for the same address at the same moment (for example two panels
 * that both read the school-wide engagement overview, or React mounting a tile twice in dev). While
 * one request for an address is still running, every caller shares it instead of sending another.
 * Nothing is cached after it finishes, so a retry or a later visit always reads fresh data.
 * A request older than SHARE_WINDOW_MS is never shared, so one stuck call cannot block later ones.
 */
const SHARE_WINDOW_MS = 5000;
type Entry = { startedAt: number; promise: Promise<{ status: number; data: unknown }> };
const inFlight = new Map<string, Entry>();

export function clearSharedGet() {
  inFlight.clear();
}

export function sharedGet<T>(endpoint: string): Promise<{ status: number; data: T }> {
  const existing = inFlight.get(endpoint);
  if (existing && Date.now() - existing.startedAt < SHARE_WINDOW_MS) {
    return existing.promise as Promise<{ status: number; data: T }>;
  }
  const promise: Entry["promise"] = Promise.resolve(api.get<T>(endpoint)).then(
    (response) => {
      if (inFlight.get(endpoint)?.promise === promise) inFlight.delete(endpoint);
      return response as { status: number; data: unknown };
    },
    (error: unknown) => {
      if (inFlight.get(endpoint)?.promise === promise) inFlight.delete(endpoint);
      throw error;
    },
  );
  inFlight.set(endpoint, { startedAt: Date.now(), promise });
  return promise as Promise<{ status: number; data: T }>;
}
