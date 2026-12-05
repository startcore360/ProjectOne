import { act, fireEvent, render, renderHook, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { institutionService } from "../../features/institution-admin/api/institutionService";
import { useAsync } from "../useAsync";
import { useConfirm } from "../useConfirm";
import { clearInstitutionsCache, invalidateInstitutions, useInstitutions } from "../useInstitutions";
import { useMediaQuery } from "../useMediaQuery";

describe("useMediaQuery", () => {
  afterEach(() => window.__setMatchMediaMatches?.(false));

  it("reports whether the query matches", () => {
    expect(renderHook(() => useMediaQuery("(max-width: 640px)")).result.current).toBe(false);
    window.__setMatchMediaMatches?.(true);
    expect(renderHook(() => useMediaQuery("(max-width: 640px)")).result.current).toBe(true);
  });
});

describe("useAsync", () => {
  it("loads on mount and exposes data", async () => {
    const fn = vi.fn().mockResolvedValue(42);
    const { result } = renderHook(() => useAsync(fn));
    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.data).toBe(42));
    expect(result.current.loading).toBe(false);
    expect(result.current.error).toBeNull();
  });

  it("captures errors and ignores a superseded result", async () => {
    const error = new Error("nope");
    let resolveFirst: (value: string) => void = () => {};
    const fn = vi
      .fn<() => Promise<string>>()
      .mockImplementationOnce(() => new Promise((resolve) => { resolveFirst = resolve; }))
      .mockRejectedValueOnce(error);
    const { result } = renderHook(() => useAsync(fn, { immediate: false }));
    expect(result.current.loading).toBe(false);
    let first: Promise<string | undefined> = Promise.resolve(undefined);
    act(() => { first = result.current.run(); });
    await act(async () => { await result.current.run(); });
    await act(async () => { resolveFirst("stale"); await first; });
    expect(result.current.error).toBe(error);
    expect(result.current.data).toBeUndefined();
  });
});

describe("useConfirm", () => {
  function Demo({ onAnswer }: { onAnswer: (value: boolean) => void }) {
    const { confirm, dialog } = useConfirm();
    return (
      <>
        <button onClick={async () => onAnswer(await confirm({ title: "Archive class?", message: "Students stay enrolled.", confirmLabel: "Archive" }))}>open</button>
        {dialog}
      </>
    );
  }

  it("resolves true on confirm and false on cancel", async () => {
    const answers: boolean[] = [];
    render(<Demo onAnswer={(value) => answers.push(value)} />);
    fireEvent.click(screen.getByText("open"));
    fireEvent.click(await screen.findByRole("button", { name: "Archive" }));
    await waitFor(() => expect(answers).toEqual([true]));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();

    fireEvent.click(screen.getByText("open"));
    fireEvent.click(await screen.findByRole("button", { name: "Cancel" }));
    await waitFor(() => expect(answers).toEqual([true, false]));
  });
});

describe("useInstitutions", () => {
  const item = { institutionId: "i-1", institutionName: "North Campus" };
  beforeEach(() => clearInstitutionsCache());
  afterEach(() => vi.restoreAllMocks());

  it("shares one request between components and reuses the cache", async () => {
    const spy = vi
      .spyOn(institutionService, "listInstitutions")
      .mockResolvedValue({ items: [item], total: 1 } as unknown as Awaited<ReturnType<typeof institutionService.listInstitutions>>);
    const a = renderHook(() => useInstitutions("t-1"));
    const b = renderHook(() => useInstitutions("t-1"));
    await waitFor(() => expect(a.result.current.institutions).toHaveLength(1));
    expect(b.result.current.institutions[0].institutionName).toBe("North Campus");
    expect(spy).toHaveBeenCalledTimes(1);

    const c = renderHook(() => useInstitutions("t-1"));
    expect(c.result.current.loading).toBe(false);
    expect(spy).toHaveBeenCalledTimes(1);

    await act(async () => { invalidateInstitutions("t-1"); });
    expect(spy).toHaveBeenCalledTimes(2);
  });

  it("does not load without a tenant and does not cache failures", async () => {
    const spy = vi.spyOn(institutionService, "listInstitutions").mockRejectedValueOnce(new Error("down"));
    const none = renderHook(() => useInstitutions(null));
    expect(none.result.current.loading).toBe(false);
    expect(spy).not.toHaveBeenCalled();

    const { result } = renderHook(() => useInstitutions("t-2"));
    await waitFor(() => expect(result.current.error).toBeInstanceOf(Error));
    expect(result.current.institutions).toEqual([]);

    spy.mockResolvedValueOnce({ items: [item], total: 1 } as unknown as Awaited<ReturnType<typeof institutionService.listInstitutions>>);
    await act(async () => { await result.current.reload(); });
    expect(result.current.institutions).toHaveLength(1);
    expect(result.current.error).toBeNull();
  });
});
