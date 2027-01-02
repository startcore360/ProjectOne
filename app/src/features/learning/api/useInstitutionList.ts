import { useCallback, useEffect, useRef, useState } from "react";
import {
  getApiErrorMessage,
  getPermissionDenialDetails,
  type PermissionDenialDetails,
} from "../../../lib/apiErrors";

type State<T> = {
  key: string;
  load: () => Promise<T>;
  data: T | null;
  error: string;
  denied: PermissionDenialDetails | null;
};

/**
 * A list that belongs to one institution. The answer is kept with the institution it was asked for, so the
 * rows of one school are never shown under another. `load` must be stable (useCallback).
 */
export function useInstitutionList<T>(key: string, load: () => Promise<T>) {
  const [state, setState] = useState<State<T> | null>(null);
  const latest = useRef(0);

  const read = useCallback(async (): Promise<State<T>> => {
    try {
      return { key, load, data: await load(), error: "", denied: null };
    } catch (error) {
      return {
        key,
        load,
        data: null,
        error: getApiErrorMessage(error),
        denied: getPermissionDenialDetails(error),
      };
    }
  }, [key, load]);

  useEffect(() => {
    if (!key) return;
    const request = ++latest.current;
    void read().then((next) => {
      if (request === latest.current) setState(next);
    });
  }, [key, read]);

  // Read again on request: keep the rows on screen, but show loading after an error.
  const reload = useCallback(async () => {
    if (!key) return;
    const request = ++latest.current;
    setState((old) => (old?.key === key && old.data ? old : null));
    const next = await read();
    if (request === latest.current) setState(next);
  }, [key, read]);

  // An error belongs to the exact read that failed; rows stay while the same institution is read again.
  const current = state?.key === key && (state.data || state.load === load) ? state : null;
  return {
    data: current?.data ?? null,
    error: current?.error ?? "",
    denied: current?.denied ?? null,
    loading: Boolean(key) && !current,
    reload,
  };
}
