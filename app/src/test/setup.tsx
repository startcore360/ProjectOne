// Runs automatically before every test file (see vitest.config.ts). It adds
// extra, easier-to-read checks like `expect(element).toBeVisible()` that
// aren't part of plain Vitest on their own.
import "@testing-library/jest-dom/vitest";
import { afterEach } from "vitest";
import { cleanup, configure } from "@testing-library/react";

// A busy machine (or a full test run) can take longer than the 1 second default to draw a big page.
configure({ asyncUtilTimeout: 5000 });

// jsdom does not implement URL.createObjectURL / revokeObjectURL. Hooks that show fetched images (profile photo,
// tenant logo) call them, so without a stand-in those tests hang until they time out.
if (typeof URL.createObjectURL !== "function") {
  let objectUrlCounter = 0;
  Object.defineProperty(URL, "createObjectURL", {
    writable: true,
    configurable: true,
    value: () => `blob:test-${++objectUrlCounter}`,
  });
}
if (typeof URL.revokeObjectURL !== "function") {
  Object.defineProperty(URL, "revokeObjectURL", { writable: true, configurable: true, value: () => undefined });
}

// jsdom does not implement window.matchMedia. Stub it so components that use
// matchMedia (e.g. DataTable's mobile-card rendering) work without throwing,
// and report non-mobile so responsive duplicates don't break text queries.
let defaultMatchMediaMatches = false;
declare global {
  interface Window {
    __setMatchMediaMatches?: (matches: boolean) => void;
  }
}
window.__setMatchMediaMatches = (matches: boolean) => {
  defaultMatchMediaMatches = matches;
};

Object.defineProperty(window, "matchMedia", {
  writable: true,
  value: (query: string) => ({
    matches: defaultMatchMediaMatches,
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  }),
});

afterEach(() => {
  defaultMatchMediaMatches = false;
});

// vitest.config.ts doesn't set `test.globals: true`, so @testing-library/react's own
// auto-cleanup (which only registers itself when it detects a global `afterEach`) never
// kicks in. Without this, every render() in a test file piles onto the same jsdom document
// instead of unmounting between tests, so later tests in a file see duplicate elements left
// over from earlier ones and fail with "Found multiple elements...". Register it explicitly
// instead of turning on vitest's globals (which would be a bigger, unrelated config change).
afterEach(cleanup);
