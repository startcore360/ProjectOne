import { useCallback, useEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import Button from "./Button";
import { Icon, type IconName } from "../../components/ui/Icon";
import { cn } from "../../lib/utils";
import { TOAST_DURATION, type ToastAction, type ToastPosition, type ToastVariant } from "./toastRegistry";

/**
 * One toast card. All sizes, colours and motion come from the `.eds-toast*` classes in
 * components.css (design tokens only); this file sets classes, never inline styles.
 *
 * - success/info/warning/neutral: role="status", polite; error: role="alert", assertive.
 * - Auto-dismiss defaults by variant (TOAST_DURATION): ~4s, errors ~8s. The timer pauses while
 *   the pointer or keyboard focus is on the toast, so it can be read and its button reached.
 * - A close button is shown for floating toasts and whenever `onDismiss` is given.
 * - prefers-reduced-motion turns off the enter/exit motion (CSS).
 */
export type ToastProps = {
  variant?: ToastVariant;
  title?: string;
  description?: string;
  content?: ReactNode;

  /** @deprecated Extra class names for the card; use `className`. */
  width?: string;
  className?: string;
  style?: CSSProperties;

  action?: ToastAction;
  showAction?: boolean;

  /** Render as a floating popup in its own fixed wrapper (top centre). */
  alert?: boolean;
  /** Alias for `alert`. */
  popup?: boolean;
  /**
   * Controls only the auto-dismiss timer, independent of whether this toast renders its own
   * fixed wrapper (`alert`/`popup`). Defaults to whatever `alert`/`popup` resolve to. ToastHost
   * passes `autoDismiss` with `alert={false}` and `floating` to avoid a nested fixed wrapper.
   */
  autoDismiss?: boolean;
  /** Floating look (surface + shadow) without the fixed wrapper. Used by ToastHost. */
  floating?: boolean;
  /** Milliseconds before auto-dismiss. Defaults by variant (TOAST_DURATION). */
  alertDuration?: number;
  onDismiss?: () => void;
  /** Kept for API compatibility; placement is owned by ToastHost / the popup wrapper. */
  position?: ToastPosition;
};

// Literal class names: Tailwind drops components.css rules whose class it cannot find as a plain
// string in the source, so `eds-toast--${variant}` would lose its colours.
const VARIANT_CLASS: Record<ToastVariant, string> = {
  info: "eds-toast--info",
  success: "eds-toast--success",
  warning: "eds-toast--warning",
  error: "eds-toast--error",
  neutral: "eds-toast--neutral",
};

const VARIANT_ICON: Record<ToastVariant, IconName> = {
  info: "info",
  success: "check-circle",
  warning: "alert",
  error: "error",
  neutral: "info",
};

const EXIT_MS = 200;

const Toast = ({
  variant = "info",
  title,
  description,
  content,
  width,
  action,
  showAction = true,
  alert = false,
  popup = false,
  autoDismiss,
  floating = false,
  alertDuration,
  onDismiss,
  className,
  style,
}: ToastProps) => {
  const safeVariant: ToastVariant = VARIANT_CLASS[variant] ? variant : "info";
  const isPopup = alert || popup;
  const shouldAutoDismiss = autoDismiss ?? isPopup;
  const duration = alertDuration ?? TOAST_DURATION[safeVariant];
  const [visible, setVisible] = useState(true);
  const [leaving, setLeaving] = useState(false);
  const [paused, setPaused] = useState(false);
  const exitTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);

  const dismiss = useCallback(() => {
    setLeaving(true);
    clearTimeout(exitTimer.current);
    exitTimer.current = setTimeout(() => {
      setVisible(false);
      onDismiss?.();
    }, EXIT_MS);
  }, [onDismiss]);

  useEffect(() => () => clearTimeout(exitTimer.current), []);

  useEffect(() => {
    if (!shouldAutoDismiss || paused || leaving) return;
    const timer = setTimeout(dismiss, duration);
    return () => clearTimeout(timer);
  }, [shouldAutoDismiss, paused, leaving, duration, dismiss]);

  if (!visible) return null;

  const isError = safeVariant === "error";
  const showClose = isPopup || floating || Boolean(onDismiss);

  const card = (
    <div
      role={isError ? "alert" : "status"}
      aria-live={isError ? "assertive" : "polite"}
      aria-atomic="true"
      data-testid="toast"
      className={cn(
        "eds-toast",
        VARIANT_CLASS[safeVariant],
        (isPopup || floating) && "eds-toast--popup",
        leaving && "is-leaving",
        width,
        className,
      )}
      style={style}
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
      onFocus={() => setPaused(true)}
      onBlur={() => setPaused(false)}
    >
      <span className="eds-toast__icon" aria-hidden="true">
        <Icon name={VARIANT_ICON[safeVariant]} size={18} />
      </span>

      <div className="eds-toast__body">
        {title && <p className="eds-toast__title">{title}</p>}
        {content ? (
          <div className="eds-toast__desc">{content}</div>
        ) : description ? (
          <p className="eds-toast__desc">{description}</p>
        ) : null}
      </div>

      {showAction && action && (
        <div className="eds-toast__action">
          <Button onClick={action.onClick} size="sm" variant="primary">
            {action.label}
          </Button>
        </div>
      )}

      {showClose && (
        <button type="button" onClick={dismiss} aria-label="Dismiss" className="eds-toast__close">
          <Icon name="close" size={14} />
        </button>
      )}
    </div>
  );

  if (!isPopup) return card;

  return (
    <div data-testid="toast-alert-wrapper" className="eds-toast-popup">
      {card}
    </div>
  );
};

export default Toast;
