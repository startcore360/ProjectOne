import type { Config } from "tailwindcss";

/**
 * Pages written with raw Tailwind colour classes (text-slate-900, bg-white, border-slate-300, ...) used to
 * show a light-theme look in every theme: white panels with dark-blue text on the dark theme, so labels and
 * titles were nearly invisible. Those colour NAMES now point at the design-system theme tokens, so the same
 * class follows light and dark theme (and any future theme) automatically. A new page that uses these
 * classes is theme-safe without any extra work.
 *
 * Printable documents (certificates, ID cards, receipts) must stay white on paper, so they use fixed
 * colours (see documents/components and finance/components) and are not affected by this mapping.
 */
const v = (token: string) => `var(--${token})`;

export default {
  content: ["./index.html", "./src/**/*.{js,ts,jsx,tsx}"],
  theme: {
    extend: {
      textColor: {
        white: v("color-text-on-brand"),
        slate: {
          500: v("color-text-muted"),
          600: v("color-text-muted"),
          700: v("color-text"),
          800: v("color-text"),
          900: v("color-text"),
        },
        red: { 700: v("color-status-danger-fg"), 800: v("color-status-danger-fg") },
        emerald: { 700: v("color-status-success-fg"), 800: v("color-status-success-fg") },
        amber: { 800: v("color-status-warning-fg") },
        indigo: { 600: v("color-text-brand"), 700: v("color-text-brand-strong") },
      },
      backgroundColor: {
        white: v("color-bg-surface"),
        slate: { 50: v("color-bg-subtle"), 100: v("color-bg-subtle") },
        red: { 50: v("color-status-danger-bg") },
        emerald: { 50: v("color-status-success-bg") },
        indigo: { 600: v("color-action-primary"), 700: v("color-action-primary-hover") },
      },
      borderColor: {
        slate: { 100: v("color-border-divider"), 200: v("color-border-divider"), 300: v("color-border-control") },
        red: { 200: v("color-status-danger-border") },
        emerald: { 200: v("color-status-success-border") },
        indigo: { 500: v("color-focus") },
      },
      divideColor: {
        slate: { 100: v("color-border-divider") },
      },
      ringColor: {
        indigo: { 100: v("color-bg-brand-soft") },
      },
    },
  },
  plugins: [],
} satisfies Config;
