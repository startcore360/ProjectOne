import { useCallback, useEffect, useLayoutEffect, useState, type CSSProperties } from "react";
import { cn } from "../../lib/utils";
import Toast from "./Toast";
import { toastRegistry, type ToastItem, type ToastPosition } from "./toastRegistry";

type ToastHostItemProps = {
  item: ToastItem;
  position: ToastPosition;
};

/**
 * A toast item's own `onDismiss` reference must stay stable across re-renders
 * of ToastHost (e.g. a new toast arriving elsewhere), otherwise every
 * already-visible toast's auto-dismiss timer in Toast.tsx would be reset
 * every time ToastHost re-renders, and toasts would never time out on their
 * own. Isolating each item in its own component lets useCallback key off the
 * `item` object itself, which the registry keeps referentially stable for as
 * long as that toast exists.
 */
function ToastHostItem({ item, position }: ToastHostItemProps) {
  const handleDismiss = useCallback(() => {
    item.onDismiss?.();
    toastRegistry.hide(item.id);
  }, [item]);

  return (
    <Toast
      variant={item.variant}
      title={item.title}
      description={item.description}
      content={item.content}
      action={item.action}
      showAction={item.showAction}
      alert={false}
      popup={false}
      floating
      autoDismiss
      position={item.position ?? position}
      alertDuration={item.alertDuration}
      onDismiss={handleDismiss}
    />
  );
}

export type ToastHostProps = {
  /**
   * Screen placement of toasts. Defaults to "top" (centered top popup).
   * Supports: "top" | "top-center" | "top-right" | "top-left" | "bottom" | "bottom-center" | "bottom-right" | "bottom-left"
   */
  position?: ToastPosition;
  /**
   * When true (default), renders toasts as elevated popups floating upon the screen.
   */
  popup?: boolean;
  className?: string;
  style?: CSSProperties;
};

// Literal class names so Tailwind keeps the components.css rules (see Toast.tsx). On phones
// (<=640px) every position is drawn at the top so toasts never cover the bottom action bar.
const POSITION_CLASS: Record<ToastPosition, string> = {
  top: "eds-toast-host--top",
  "top-center": "eds-toast-host--top-center",
  "top-right": "eds-toast-host--top-right",
  "top-left": "eds-toast-host--top-left",
  bottom: "eds-toast-host--bottom",
  "bottom-center": "eds-toast-host--bottom-center",
  "bottom-right": "eds-toast-host--bottom-right",
  "bottom-left": "eds-toast-host--bottom-left",
};

export default function ToastHost({
  position = "top",
  className = "",
  style,
}: ToastHostProps = {}) {
  const [toasts, setToasts] = useState<ToastItem[]>(toastRegistry.get());

  useLayoutEffect(() => toastRegistry.registerHost(), []);

  useEffect(() => {
    return toastRegistry.subscribe((nextToasts) => {
      setToasts(nextToasts);
    });
  }, []);

  if (toasts.length === 0) return null;

  return (
    <aside
      aria-label="Notifications"
      data-testid="toast-host"
      data-position={position}
      className={cn("eds-toast-host", POSITION_CLASS[position] ?? POSITION_CLASS.top, className)}
      style={style}
    >
      {toasts.map((item) => (
        <ToastHostItem key={item.id} item={item} position={position} />
      ))}
    </aside>
  );
}
