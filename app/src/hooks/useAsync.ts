import { useCallback, useEffect, useRef, useState } from "react";

export interface AsyncState<T> {
  data: T | undefined;
  error: unknown;
  loading: boolean;
}

export interface UseAsyncOptions {
  /** Run as soon as the component mounts and whenever `fn` changes. Default true. */
  immediate?: boolean;
}

export interface UseAsyncResult<T> extends AsyncState<T> {
  /** Runs `fn` again. Resolves with its value, or undefined if it failed or was superseded. */
  run: () => Promise<T | undefined>;
  /** Replace the data locally (for example after a save) without refetching. */
  setData: (data: T | undefined) => void;
}

/**
 * Loading / error / data state for one async call, with stale-result protection:
 * only the latest call may update state, and nothing updates after unmount.
 *
 * Wrap `fn` in useCallback; it re-runs when its identity changes.
 *
 *   const load = useCallback(() => service.list(tenantId), [tenantId]);
 *   const { data, loading, error, run } = useAsync(load);
 */
export function useAsync<T>(fn: () => Promise<T>, { immediate = true }: UseAsyncOptions = {}): UseAsyncResult<T> {
  const [state, setState] = useState<AsyncState<T>>({ data: undefined, error: null, loading: immediate });
  const latestCall = useRef(0);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const run = useCallback(async () => {
    const callId = ++latestCall.current;
    setState((prev) => ({ ...prev, loading: true, error: null }));
    try {
      const data = await fn();
      if (mounted.current && callId === latestCall.current) {
        setState({ data, error: null, loading: false });
        return data;
      }
    } catch (error) {
      if (mounted.current && callId === latestCall.current) {
        setState((prev) => ({ ...prev, error, loading: false }));
      }
    }
    return undefined;
  }, [fn]);

  useEffect(() => {
    if (immediate) void run();
  }, [immediate, run]);

  const setData = useCallback((data: T | undefined) => setState((prev) => ({ ...prev, data })), []);

  return { ...state, run, setData };
}
