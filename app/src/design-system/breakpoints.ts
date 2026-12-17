/**
 * The one breakpoint set for the app. Mirrors the `--bp-*` tokens in tokens.css.
 *
 * CSS cannot read custom properties inside `@media`, so components.css writes these numbers
 * literally (`@media (max-width: 640px)`). Use only these values in new media queries:
 *
 *   xs  480px  small phones
 *   sm  640px  phones (DataTable switches to cards, single-column forms)
 *   md  768px  tablets in portrait, two-column layouts collapse
 *   lg  1024px tablets in landscape / small laptops (sidebar becomes a floating drawer)
 *
 * "Below a breakpoint" is `max-width: <bp>px`; "at or above" is `min-width: <bp + 1>px`, so the
 * two never overlap at the exact pixel.
 */
export const BREAKPOINTS = { xs: 480, sm: 640, md: 768, lg: 1024 } as const;

export type Breakpoint = keyof typeof BREAKPOINTS;

/** `(max-width: 640px)` style query for "this breakpoint and smaller". */
export function maxWidthQuery(bp: Breakpoint): string {
  return `(max-width: ${BREAKPOINTS[bp]}px)`;
}

/** `(min-width: 641px)` style query for "larger than this breakpoint". */
export function minWidthQuery(bp: Breakpoint): string {
  return `(min-width: ${BREAKPOINTS[bp] + 1}px)`;
}
