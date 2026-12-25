import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import Button from "./Button";
import Modal from "./Modal";
import TextAreaField from "./TextAreaField";

export interface ReasonRequest {
  title: string;
  /** One plain sentence under the title that says what happens next. */
  description: string;
  /** Label of the text box, for example "Reason for rejecting". */
  label?: string;
  confirmLabel?: string;
  confirmTone?: "danger" | "primary";
  /** Shorter, single-line answers (a receipt number) use a one-line box. */
  singleLine?: boolean;
  placeholder?: string;
  /** Text to start with, for example the value the person typed before an error. */
  initialValue?: string;
  /** A problem with the previous answer, shown under the box (the box stays open for a correction). */
  error?: string;
}

/**
 * Asks the person for a written reason in the same window style as every other dialog, instead of the
 * browser's own pop-up box. `ask()` resolves with the trimmed text, or null when they cancel.
 *
 *   const { ask, dialog } = useReasonDialog();
 *   const why = await ask({ title: "Reject this request", description: "…" });
 *   if (!why) return;
 *   …render {dialog} once in the page…
 */
export function useReasonDialog() {
  const [request, setRequest] = useState<ReasonRequest | null>(null);
  const [text, setText] = useState("");
  const resolver = useRef<((value: string | null) => void) | null>(null);

  // FE-UX-039: if the page goes away while the box is open, answer "cancelled" so callers are not left waiting.
  useEffect(() => () => { resolver.current?.(null); resolver.current = null; }, []);

  const ask = useCallback((next: ReasonRequest) => new Promise<string | null>((resolve) => {
    resolver.current = resolve;
    setText(next.initialValue ?? "");
    setRequest(next);
  }), []);

  const finish = (value: string | null) => {
    resolver.current?.(value);
    resolver.current = null;
    setRequest(null);
  };

  const dialog: ReactNode = (
    <Modal isOpen={Boolean(request)} onClose={() => finish(null)} size="md" title={request?.title ?? ""} description={request?.description}>
      <form className="app-form" onSubmit={(event) => { event.preventDefault(); if (text.trim()) finish(text.trim()); }}>
        <TextAreaField id="reason-dialog-text" label={request?.label ?? "Reason"} rows={request?.singleLine ? 1 : 3} required
          value={text} placeholder={request?.placeholder} error={request?.error} onChange={(event) => setText(event.target.value)} />
        <footer className="app-modal__footer">
          <Button type="button" variant="secondary" onClick={() => finish(null)}>Cancel</Button>
          <Button type="submit" variant={request?.confirmTone === "danger" ? "danger" : "primary"} disabled={!text.trim()}>{request?.confirmLabel ?? "Confirm"}</Button>
        </footer>
      </form>
    </Modal>
  );

  return { ask, dialog };
}
