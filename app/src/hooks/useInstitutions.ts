import { useCallback, useEffect, useSyncExternalStore } from "react";
import { institutionService, type InstitutionItem } from "../features/institution-admin/api/institutionService";

/**
 * Shared, cached list of the tenant's institutions.
 *
 * Many screens need the same list for a picker. This keeps one copy per tenant for the whole tab:
 * - components mounted at the same time share one request (in-flight de-duplication);
 * - later mounts reuse the cached list instead of calling the API again;
 * - `reload()` (or `invalidateInstitutions`) forces a fresh fetch, e.g. after creating one;
 * - failures are not cached, so the next mount retries;
 * - `clearInstitutionsCache()` runs on logout (sessionCleanup) so a list never leaks into the
 *   next session, since the server filters the list by the caller's scope.
 */

type Entry = {
  items: InstitutionItem[] | undefined;
  error: unknown;
  loading: boolean;
  promise: Promise<void> | null;
};

const EMPTY: Entry = { items: undefined, error: null, loading: false, promise: null };
const cache = new Map<string, Entry>();
const listeners = new Set<() => void>();

function emit() {
  for (const listener of listeners) listener();
}

function setEntry(tenantId: string, entry: Entry) {
  cache.set(tenantId, entry);
  emit();
}

function fetchInstitutions(tenantId: string, force = false): Promise<void> {
  const current = cache.get(tenantId);
  if (current?.promise) return current.promise;
  if (!force && current?.items) return Promise.resolve();

  const promise = institutionService
    .listInstitutions(tenantId)
    .then((res) => {
      if (cache.get(tenantId)?.promise !== promise) return;
      setEntry(tenantId, { items: res?.items ?? [], error: null, loading: false, promise: null });
    })
    .catch((error: unknown) => {
      if (cache.get(tenantId)?.promise !== promise) return;
      setEntry(tenantId, { items: current?.items, error, loading: false, promise: null });
    });

  setEntry(tenantId, { items: current?.items, error: null, loading: true, promise });
  return promise;
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** Drop the cached list (one tenant, or all) and refetch for anyone still showing it. */
export function invalidateInstitutions(tenantId?: string) {
  if (tenantId) {
    if (cache.has(tenantId)) void fetchInstitutions(tenantId, true);
    return;
  }
  for (const id of cache.keys()) void fetchInstitutions(id, true);
}

/** Forget every cached list. Called on logout / session end. */
export function clearInstitutionsCache() {
  cache.clear();
  emit();
}

export interface UseInstitutionsResult {
  institutions: InstitutionItem[];
  loading: boolean;
  error: unknown;
  reload: () => Promise<void>;
}

/**
 * The tenant's institutions, shared and cached across components.
 * Pass a falsy tenantId (or `enabled: false`) to skip loading.
 */
export function useInstitutions(
  tenantId: string | null | undefined,
  { enabled = true }: { enabled?: boolean } = {},
): UseInstitutionsResult {
  const active = Boolean(tenantId) && enabled;
  const entry = useSyncExternalStore(
    subscribe,
    () => (tenantId ? cache.get(tenantId) ?? EMPTY : EMPTY),
    () => EMPTY,
  );

  useEffect(() => {
    if (active && tenantId) void fetchInstitutions(tenantId);
  }, [active, tenantId]);

  const reload = useCallback(
    () => (tenantId ? fetchInstitutions(tenantId, true) : Promise.resolve()),
    [tenantId],
  );

  return {
    institutions: active ? entry.items ?? [] : [],
    loading: active && (entry.loading || (entry.items === undefined && entry.error === null)),
    error: active ? entry.error : null,
    reload,
  };
}
