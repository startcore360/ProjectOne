import { useCallback, useEffect, useRef, useState } from "react";
import { sharedGet } from "../api/sharedGet";

/** Plain-language message for a failed engagement request, and whether retrying can help. */
export function engagementError(error: unknown): { denied: boolean; text: string } {
  const status = (error as { response?: { status?: number } })?.response?.status;
  const denied = status === 401 || status === 403;
  return {
    denied,
    text: denied
      ? "Your account does not have access to this information. Contact your institution Admin if you need access."
      : "This information could not be loaded. Check your connection and try again.",
  };
}

export interface EngagementData<T> {
  data: T | null;
  loading: boolean;
  error: string | null;
  /** True when the server said no. Retrying cannot help, so no Retry button is shown. */
  denied: boolean;
  /** True when the institution has switched the feature off (empty response). The tile hides itself. */
  disabled: boolean;
  retry: () => void;
}

/**
 * One loader for every engagement tile: loading, error, denied, feature-off and retry in one place.
 * Pass a falsy endpoint to skip loading. Only the latest request may update state.
 */
export function useEngagementData<T>(endpoint: string | null): EngagementData<T> {
  const [data, setData] = useState<T | null>(null);
  const [loading, setLoading] = useState(Boolean(endpoint));
  const [error, setError] = useState<string | null>(null);
  const [denied, setDenied] = useState(false);
  const [disabled, setDisabled] = useState(false);
  const latest = useRef(0);

  const load = useCallback(async () => {
    if (!endpoint) {
      setLoading(false);
      return;
    }
    const call = ++latest.current;
    setLoading(true);
    setError(null);
    setDenied(false);
    setDisabled(false);
    try {
      const response = await sharedGet<T>(endpoint);
      if (call !== latest.current) return;
      if (response.status === 204 || !response.data || Array.isArray(response.data)) {
        setDisabled(true);
        setData(null);
      } else {
        setData(response.data);
      }
    } catch (cause) {
      if (call !== latest.current) return;
      const state = engagementError(cause);
      setDenied(state.denied);
      setError(state.text);
    } finally {
      if (call === latest.current) setLoading(false);
    }
  }, [endpoint]);

  useEffect(() => {
    void load();
    return () => {
      latest.current += 1;
    };
  }, [load]);

  return { data, loading, error, denied, disabled, retry: () => void load() };
}
