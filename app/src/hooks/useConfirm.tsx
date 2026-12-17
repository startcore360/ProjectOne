import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import { ConfirmDialog } from "../design-system/components/ConfirmDialog";

export interface ConfirmRequest {
  title: string;
  message: ReactNode;
  kicker?: string;
  confirmLabel?: string;
  cancelLabel?: string;
  /** Defaults to "danger": this hook is meant for risky actions. */
  confirmTone?: "danger" | "primary";
}

/**
 * Promise-based confirmation for risky actions, in the app's own dialog style (never
 * `window.confirm`). `confirm()` resolves true when confirmed, false when cancelled/closed.
 *
 *   const { confirm, dialog } = useConfirm();
 *   if (!(await confirm({ title: "Archive this class?", message: "Students stay enrolled." }))) return;
 *   ...
 *   return <>{dialog}...</>;
 */
export function useConfirm(): { confirm: (request: ConfirmRequest) => Promise<boolean>; dialog: ReactNode } {
  const [request, setRequest] = useState<ConfirmRequest | null>(null);
  const resolver = useRef<((value: boolean) => void) | null>(null);

  const settle = useCallback((value: boolean) => {
    resolver.current?.(value);
    resolver.current = null;
    setRequest(null);
  }, []);

  const confirm = useCallback((next: ConfirmRequest) => {
    // A second request while one is open cancels the first, so no promise is left hanging.
    resolver.current?.(false);
    return new Promise<boolean>((resolve) => {
      resolver.current = resolve;
      setRequest(next);
    });
  }, []);

  // Unmounting with a dialog open answers "no".
  useEffect(() => () => resolver.current?.(false), []);

  const onClose = useCallback(() => settle(false), [settle]);
  const onConfirm = useCallback(() => settle(true), [settle]);

  const dialog = request ? (
    <ConfirmDialog
      isOpen
      onClose={onClose}
      onConfirm={onConfirm}
      title={request.title}
      message={request.message}
      kicker={request.kicker}
      confirmLabel={request.confirmLabel}
      cancelLabel={request.cancelLabel}
      confirmTone={request.confirmTone ?? "danger"}
    />
  ) : null;

  return { confirm, dialog };
}
