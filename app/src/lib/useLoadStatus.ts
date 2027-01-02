import { useCallback, useState } from "react";

/**
 * WHAT: loading and error state for one load, identified by a key such as "tenant|institution".
 * HOW: the hook remembers only the key of the last load that finished (and its error). While the
 * current key has not finished, `loading` is true; once `finish(key)` is called for it, `loading` is
 * false and `error` is what was passed. A null key means "nothing to load" (for example a closed form):
 * the last result is forgotten, so opening the form again shows loading until it has loaded afresh.
 * WHY: the usual pattern (setLoading(true) at the top of an effect) renders twice and can show the
 * previous record's error for a moment. Working the state out from the key needs no reset at all, and
 * an answer for an old key can never be shown as the current one.
 */
export function useLoadStatus(key: string | null) {
  const [settled, setSettled] = useState<{ key: string; error: string } | null>(null);
  if (key === null && settled !== null) setSettled(null);
  const current = key !== null && settled !== null && settled.key === key;
  const finish = useCallback((doneKey: string, error = "") => setSettled({ key: doneKey, error }), []);
  return { loading: key !== null && !current, error: current ? settled.error : "", finish };
}

/**
 * Runs `reset` while rendering whenever `key` changes to a new non-null value (for example a form opening,
 * or another institution being chosen), so the form never shows the previous choices for a frame.
 * `reset` may only set state of the component that calls this hook.
 */
export function useResetOnChange(key: string | null, reset: () => void) {
  const [seen, setSeen] = useState<string | null>(null);
  if (key !== seen) {
    setSeen(key);
    if (key !== null) reset();
  }
}
