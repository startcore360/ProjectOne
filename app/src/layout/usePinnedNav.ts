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
  const [pinned, setPinned] = useState<string[]>(read);

  const toggle = useCallback((to: string) => {
    setPinned((current) => {
      const next = current.includes(to) ? current.filter((item) => item !== to) : [...current, to].slice(-8);
      try { localStorage.setItem(key, JSON.stringify(next)); } catch { /* storage unavailable: keep it for this visit only */ }
      return next;
    });
  }, [key]);

  return { pinned, toggle, isPinned: (to: string) => pinned.includes(to) };
}
