import { useLayoutEffect, useState, type RefObject } from "react";

export type FloatingPlace = {
  left: number;
  width: number;
  top?: number;
  bottom?: number;
  maxHeight: number;
};

/**
 * WHAT: where to draw a dropdown list that is rendered on top of the page (in a portal, `position: fixed`).
 * HOW: measures the field it belongs to, opens below it, and flips above when there is not enough room below.
 * Re-measures on scroll, window resize and when the field itself changes size, so the list follows the field.
 * WHY: a list drawn inside its field is cut off by any parent that hides overflow (a modal, a table, a card).
 * Drawn on top of the page, it is never cut off. All dropdowns share this so they behave the same.
 */
export function useFloatingPlacement(
  anchor: RefObject<HTMLElement | null>,
  open: boolean,
  { maxHeight = 288, minWidth = 0, align = "start" }: { maxHeight?: number; minWidth?: number; align?: "start" | "end" } = {},
): FloatingPlace | null {
  const [place, setPlace] = useState<FloatingPlace | null>(null);

  useLayoutEffect(() => {
    if (!open) return undefined;
    const measure = () => {
      const r = anchor.current?.getBoundingClientRect();
      if (!r) return;
      const gap = 6;
      const edge = 8;
      const bottomBar = window.innerWidth < 768 ? 96 : 16; // keep clear of the phone's bottom navigation
      const below = window.innerHeight - r.bottom - bottomBar;
      const above = r.top - 16;
      const up = below < 180 && above > below;
      const width = Math.min(Math.max(r.width, minWidth), window.innerWidth - edge * 2);
      const preferred = align === "end" ? r.right - width : r.left;
      const left = Math.max(edge, Math.min(preferred, window.innerWidth - width - edge));
      setPlace(
        up
          ? { left, width, bottom: window.innerHeight - r.top + gap, maxHeight: Math.min(maxHeight, above) }
          : { left, width, top: r.bottom + gap, maxHeight: Math.min(maxHeight, Math.max(120, below)) },
      );
    };
    measure();
    window.addEventListener("resize", measure);
    window.addEventListener("scroll", measure, true);
    // The field itself can grow while the list is open (a multi-select's chips wrap onto a new line).
    // Follow its size too, or the list covers the field. Not every environment has ResizeObserver (jsdom).
    const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(() => measure());
    if (observer && anchor.current) observer.observe(anchor.current);
    return () => {
      window.removeEventListener("resize", measure);
      window.removeEventListener("scroll", measure, true);
      observer?.disconnect();
    };
  }, [anchor, open, maxHeight, minWidth, align]);

  // A closed list has no place; the last measured one is ignored rather than cleared in the effect.
  return open ? place : null;
}
