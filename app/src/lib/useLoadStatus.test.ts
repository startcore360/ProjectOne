import { describe, expect, it, vi } from "vitest";
import { act, renderHook } from "@testing-library/react";
import { useLoadStatus, useResetOnChange } from "./useLoadStatus";

describe("useLoadStatus", () => {
  it("is loading until the current key finishes, then shows its error", () => {
    const { result, rerender } = renderHook(({ key }) => useLoadStatus(key), { initialProps: { key: "a" as string | null } });
    expect(result.current.loading).toBe(true);
    act(() => result.current.finish("a", "Could not load"));
    expect(result.current).toMatchObject({ loading: false, error: "Could not load" });

    // A new key is loading again and never shows the old key's error.
    rerender({ key: "b" });
    expect(result.current).toMatchObject({ loading: true, error: "" });
    // A late answer for the old key does not count for the new one.
    act(() => result.current.finish("a"));
    expect(result.current.loading).toBe(true);
    act(() => result.current.finish("b"));
    expect(result.current).toMatchObject({ loading: false, error: "" });
  });

  it("forgets the last result when there is nothing to load, so reopening loads afresh", () => {
    const { result, rerender } = renderHook(({ key }) => useLoadStatus(key), { initialProps: { key: "a" as string | null } });
    act(() => result.current.finish("a"));
    rerender({ key: null });
    expect(result.current.loading).toBe(false);
    rerender({ key: "a" });
    expect(result.current.loading).toBe(true);
  });
});

describe("useResetOnChange", () => {
  it("runs the reset for each new non-null key only", () => {
    const reset = vi.fn();
    const { rerender } = renderHook(({ key }) => useResetOnChange(key, reset), { initialProps: { key: "a" as string | null } });
    expect(reset).toHaveBeenCalledTimes(1);
    rerender({ key: "a" });
    expect(reset).toHaveBeenCalledTimes(1);
    rerender({ key: null });
    expect(reset).toHaveBeenCalledTimes(1);
    rerender({ key: "a" });
    expect(reset).toHaveBeenCalledTimes(2);
  });
});
