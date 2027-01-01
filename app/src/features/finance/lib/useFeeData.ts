import { useCallback, useEffect, useState } from "react";
import api from "../../../services/axios";

type Answer = { key: string; attempt: number; data?: unknown; error?: unknown };

/**
 * Loads one address and gives back only the answer that belongs to it. When the address changes (another
 * student, child or filter) the old answer is gone at once, and a late answer for the old one is thrown away.
 * A null address loads nothing. `reload` keeps the present answer on screen until the new one is here.
 */
export function useFeeData<T>(path: string | null, params?: Record<string, string | undefined>) {
  const key = path === null ? null : JSON.stringify([path, params ?? null]);
  const [answer, setAnswer] = useState<Answer | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    if (key === null) return undefined;
    let current = true;
    const [address, query] = JSON.parse(key) as [string, Record<string, string> | null];
    (query ? api.get<T>(address, { params: query }) : api.get<T>(address))
      .then((response) => { if (current) setAnswer({ key, attempt, data: response.data }); })
      .catch((error: unknown) => { if (current) setAnswer({ key, attempt, error }); });
    return () => { current = false; };
  }, [key, attempt]);

  const reload = useCallback(() => setAttempt((n) => n + 1), []);
  const mine = key !== null && answer?.key === key ? answer : null;
  const waiting = key !== null && (!mine || mine.attempt !== attempt);
  return {
    data: mine?.data as T | undefined,
    error: waiting ? undefined : mine?.error,
    loading: waiting && mine?.data === undefined,
    busy: waiting,
    reload,
  };
}
