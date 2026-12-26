import { useCallback, useEffect, useState } from "react";
import { sharedGet } from "../api/sharedGet";

/** "denied" = the server said no (hide it). "missing" = nothing is set up yet, so retrying cannot help. */
export type FeedStatus = "loading" | "ready" | "denied" | "missing" | "error";

export type StudentFeed<T> = {
  status: FeedStatus;
  data: T | null;
  /** When the data was last read. */
  loadedAt: Date | null;
  /** True while a refresh runs; the last good figures stay on screen. */
  busy: boolean;
  retry: () => void;
};

type Settled<T> = { key: string; endpoint: string; status: FeedStatus; data: T | null; loadedAt: Date | null };

/**
 * One student feed. Each feed loads on its own, so one failure never hides the others.
 * Pass null when the student may not see the feed: nothing is requested and it reads as "denied".
 */
export function useStudentFeed<T>(endpoint: string | null, refreshKey = 0): StudentFeed<T> {
  const [attempt, setAttempt] = useState(0);
  const [settled, setSettled] = useState<Settled<T> | null>(null);
  const key = `${endpoint ?? ""}:${refreshKey}:${attempt}`;

  useEffect(() => {
    if (!endpoint) return undefined;
    let active = true;
    sharedGet<T>(endpoint).then(({ data }) => {
      if (active) setSettled({ key, endpoint, status: "ready", data: data ?? null, loadedAt: new Date() });
    }).catch((cause: unknown) => {
      if (!active) return;
      const code = (cause as { response?: { status?: number } })?.response?.status;
      const status: FeedStatus = code === 401 || code === 403 ? "denied" : code === 404 ? "missing" : "error";
      setSettled({ key, endpoint, status, data: null, loadedAt: null });
    });
    return () => { active = false; };
  }, [endpoint, key]);

  const retry = useCallback(() => setAttempt((value) => value + 1), []);
  if (!endpoint) return { status: "denied", data: null, loadedAt: null, busy: false, retry };
  const current = settled?.endpoint === endpoint ? settled : null;
  const busy = current?.key !== key;
  if (!current || (busy && current.status !== "ready")) return { status: "loading", data: null, loadedAt: null, busy, retry };
  return { status: current.status, data: current.data, loadedAt: current.loadedAt, busy, retry };
}
