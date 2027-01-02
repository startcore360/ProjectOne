import { useCallback, useMemo, useSyncExternalStore } from "react";

/**
 * True while the CSS media query matches; re-renders when it changes.
 * Server/no-window environments report `false`.
 *
 *   const isPhone = useMediaQuery(maxWidthQuery("sm"));
 */
export function useMediaQuery(query: string): boolean {
  // One MediaQueryList per query (not per render), so the subscription is stable.
  const mql = useMemo(
    () => (typeof window !== "undefined" && typeof window.matchMedia === "function" ? window.matchMedia(query) : null),
    [query],
  );

  const subscribe = useCallback(
    (onChange: () => void) => {
      if (!mql) return () => {};
      mql.addEventListener?.("change", onChange);
      return () => mql.removeEventListener?.("change", onChange);
    },
    [mql],
  );

  return useSyncExternalStore(
    subscribe,
    () => mql?.matches ?? false,
    () => false,
  );
}
