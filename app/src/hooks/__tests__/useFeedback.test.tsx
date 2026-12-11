import { act, render, renderHook, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import ToastHost from "../../design-system/components/ToastHost";
import { toastRegistry } from "../../design-system/components/toastRegistry";
import { API_ERROR_TEXT } from "../../lib/apiErrors";
import { FIELD_ERRORS_SUMMARY, feedback, useFeedback } from "../useFeedback";
import { useFeedback as fromIndex } from "..";

const http = (status: number, data: Record<string, unknown> = {}) => ({ isAxiosError: true, response: { status, data } });

describe("useFeedback", () => {
  afterEach(() => toastRegistry.clear());

  it("is exported from the hooks index and returns a stable object", () => {
    expect(fromIndex).toBe(useFeedback);
    const { result, rerender } = renderHook(() => useFeedback());
    const first = result.current;
    rerender();
    expect(result.current).toBe(first);
    expect(first).toBe(feedback);
  });

  it("success and info show polite toasts", () => {
    render(<ToastHost />);
    const { result } = renderHook(() => useFeedback());
    act(() => {
      result.current.success("Timetable saved.");
      result.current.info("Sync started.", { description: "This can take a minute." });
    });
    expect(screen.getByText("Timetable saved.")).toBeInTheDocument();
    expect(screen.getByText("This can take a minute.")).toBeInTheDocument();
    expect(screen.getAllByRole("status")).toHaveLength(2);
  });

  it("error turns a caught error into plain language under an optional title", () => {
    render(<ToastHost />);
    act(() => {
      feedback.error(http(404), { title: "Could not open the student" });
    });
    const alert = screen.getByRole("alert");
    expect(alert).toHaveTextContent("Could not open the student");
    expect(alert).toHaveTextContent(API_ERROR_TEXT.notFound);
    expect(screen.getByRole("button", { name: /dismiss/i })).toBeInTheDocument();
  });

  it("error accepts a plain message and uses the fallback only for the generic case", () => {
    feedback.error("Could not copy the link.");
    feedback.error(new TypeError("x is undefined"), { fallback: "Could not copy the summary." });
    expect(toastRegistry.get().map((t) => t.title)).toEqual(["Could not copy the link.", "Could not copy the summary."]);
  });

  it("stays silent for a 401 because the session layer already handles it", () => {
    expect(feedback.error(http(401))).toBeNull();
    expect(toastRegistry.get()).toHaveLength(0);
  });

  it("never reports the same failure twice", () => {
    const err = http(500);
    const a = feedback.error(err);
    const b = feedback.error(err);
    expect(a).toBe(b);
    expect(toastRegistry.get()).toHaveLength(1);
  });

  it("formError returns inline text and never toasts", () => {
    const validation = http(400, { code: "VALIDATION_FAILED", fieldErrors: { email: "must be a well-formed email address" } });
    expect(feedback.formError(validation)).toBe(FIELD_ERRORS_SUMMARY);
    expect(feedback.fieldErrors(validation)).toEqual({ email: "Enter a valid email address." });
    expect(feedback.formError(http(409, { code: "TERM_LOCKED", error: "The term is locked for this date." }))).toBe(
      "The term is locked for this date.",
    );
    expect(feedback.formError(new TypeError("boom"), "Could not save the class.")).toBe("Could not save the class.");
    expect(toastRegistry.get()).toHaveLength(0);
  });
});
