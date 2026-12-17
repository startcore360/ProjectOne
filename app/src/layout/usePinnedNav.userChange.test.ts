import { act, renderHook } from "@testing-library/react";
import { beforeEach, describe, expect, it } from "vitest";
import { usePinnedNav } from "./usePinnedNav";

describe("usePinnedNav when the signed-in person changes in the same mounted menu", () => {
  beforeEach(() => localStorage.clear());

  it("shows only the new person's pins and never copies the previous person's", () => {
    localStorage.setItem("edu360-pinned-nav-v1:user-a", JSON.stringify(["/staff"]));
    const { result, rerender } = renderHook(({ id }) => usePinnedNav(id), { initialProps: { id: "user-a" } });
    expect(result.current.pinned).toEqual(["/staff"]);

    rerender({ id: "user-b" });
    expect(result.current.pinned).toEqual([]);

    act(() => result.current.toggle("/students"));
    expect(result.current.pinned).toEqual(["/students"]);
    expect(JSON.parse(localStorage.getItem("edu360-pinned-nav-v1:user-b") ?? "[]")).toEqual(["/students"]);
    expect(JSON.parse(localStorage.getItem("edu360-pinned-nav-v1:user-a") ?? "[]")).toEqual(["/staff"]);
  });
});
