import { useCallback, useState } from "react";

/** Pages a person pinned to the top of their menu. Saved in this browser only, per signed-in user. Nothing is pinned by default. */
export function usePinnedNav(userId: string | undefined) {
  const key = `edu360-pinned-nav-v1:${userId ?? "anonymous"}`;
  const read = () => {
    try {
      const stored = JSON.parse(localStorage.getItem(key) ?? "[]");
      return Array.isArray(stored) ? stored.filter((value): value is string => typeof value === "string") : [];
    } catch {
      return [];
    }
  };
  // FE-LAYOUT-001: the list is stored together with the key it belongs to. If the signed-in person changes while
  // the menu stays mounted, their own pins are read from storage and the previous person's are never shown or copied.
  const [saved, setSaved] = useState<{ key: string; pinned: string[] }>(() => ({ key, pinned: read() }));
  const pinned = saved.key === key ? saved.pinned : read();

  /** Pins or unpins a page. Returns the page that had to make room (at most 8 are kept), or null. */
  const toggle = useCallback((to: string): string | null => {
    let current: string[] = [];
    try {
      const stored = JSON.parse(localStorage.getItem(key) ?? "[]");
      current = Array.isArray(stored) ? stored.filter((value): value is string => typeof value === "string") : [];
    } catch { current = []; }
    const next = current.includes(to) ? current.filter((item) => item !== to) : [...current, to].slice(-8);
    try { localStorage.setItem(key, JSON.stringify(next)); } catch { /* storage unavailable: keep it for this visit only */ }
    setSaved({ key, pinned: next });
    return current.includes(to) || current.length < 8 ? null : current[0];
  }, [key]);

  return { pinned, toggle, isPinned: (to: string) => pinned.includes(to) };
}
