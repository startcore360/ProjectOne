import { Children, isValidElement, useContext, useEffect, useRef, useState, type ReactNode } from "react";
import { Icon } from "../../components/ui/Icon";
import { cn } from "../../lib/utils";
import { DialogContext } from "./dialogContext";
import Toast from "./Toast";
import { toastRegistry, type ToastPosition, type ToastVariant } from "./toastRegistry";

export interface NoticeProps {
  tone?: "info" | "danger" | "success" | "warning";
  children: ReactNode;
  /** Optional short heading shown in bold above the message (for example "Access denied"). */
  title?: string;
  className?: string;
  style?: React.CSSProperties;
  /**
   * When true (default for tone="success" and tone="danger"), renders as an elevated top popup toast message floating upon the screen.
   */
  popup?: boolean;
  /**
   * Alias for popup / toast alert mode.
   */
  alert?: boolean;
  /**
   * Explicitly keep the notice inline within the page instead of popping up.
   */
  inline?: boolean;
  /**
   * Alias for popup.
   */
  asToast?: boolean;
  /**
   * Placement on screen when popup is true. Defaults to "top".
   */
  position?: ToastPosition;
  onDismiss?: () => void;
  /**
   * Automatically dismiss popup notice after duration. Defaults to true when popup.
   */
  autoDismiss?: boolean;
  /**
   * Duration in ms before auto-dismissing. Defaults by tone (~4s, danger ~8s; see TOAST_DURATION).
   */
  duration?: number;
}

// Literal class names: Tailwind removes rules from components.css whose class it cannot find
// as a plain string in the source, so a dynamic `eds-notice--${tone}` lost the tone colours.
const TONE_CLASS: Record<NonNullable<NoticeProps["tone"]>, string> = {
  info: "eds-notice--info",
  success: "eds-notice--success",
  warning: "eds-notice--warning",
  danger: "eds-notice--danger",
};

const VARIANT_MAP: Record<NonNullable<NoticeProps["tone"]>, ToastVariant> = {
  info: "info",
  success: "success",
  warning: "warning",
  danger: "error",
};

/** Plain text of a message, used to give the same message the same toast (so it never shows twice). */
function textOf(node: ReactNode): string {
  if (node === null || node === undefined || typeof node === "boolean") return "";
  if (typeof node === "string" || typeof node === "number") return String(node);
  if (Array.isArray(node)) return node.map(textOf).join("");
  if (isValidElement<{ children?: ReactNode }>(node)) return Children.toArray(node.props.children).map(textOf).join("");
  return "";
}

/**
 * Which message goes where (one home per message, never both):
 * - success / danger = the result of something you just did: a toast (top, one shared stack, same text shown once).
 * - warning / info = the state of the page or help text: stays in the page. Use `inline` on a danger notice
 *   for a failure that must stay on screen (for example "could not load", with a Try again button).
 * - danger inside a Modal or Drawer stays in that window, above or beside the form it is about (a toast would
 *   vanish and cover the title). It scrolls into view.
 * - a wrong field = red text under the field, never a toast.
 */
export function Notice({
  tone = "info",
  title,
  children,
  className,
  style,
  popup,
  alert,
  inline = false,
  asToast = false,
  position = "top",
  onDismiss,
  autoDismiss = true,
  duration,
}: NoticeProps) {
  // Results of an action (success, error) pop up as a toast so they are easy to spot; guidance (info, warning)
  // stays in the page. `inline` or `popup={false}` keeps any notice in the page.
  const wantsPopup = alert || popup || asToast || (popup === undefined && (tone === "success" || tone === "danger"));
  const inDialog = useContext(DialogContext);
  const askedForPopup = Boolean(alert || popup || asToast);
  const staysInDialog = inDialog && tone === "danger" && !askedForPopup;
  const isPopup = !inline && !staysInDialog && popup !== false && Boolean(wantsPopup);
  const variant = VARIANT_MAP[tone] ?? "info";
  const message = `${title ?? ""} ${textOf(children)}`.trim();
  // Pop-ups go to the shared toast stack. Only when no stack is on the page (a small test, an isolated screen) does
  // the toast draw itself where the notice is. It never shows both places: the page copy disappears the moment the stack takes the message.
  const [routed, setRouted] = useState(() => toastRegistry.hasHost());
  useEffect(() => {
    if (!isPopup) return;
    // The stack may have mounted in the same commit as this notice (app start): hand over to it.
    if (!routed) {
      if (toastRegistry.hasHost()) setRouted(true);
      return;
    }
    toastRegistry.show({
      id: message ? `notice:${variant}:${message.slice(0, 160)}` : undefined,
      variant,
      popup: true,
      content: title ? <><strong>{title}</strong> {children}</> : children,
      alertDuration: duration,
      onDismiss,
    });
    // The message text decides identity; re-running for new children objects would repeat the toast.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isPopup, routed, variant, message]);

  const boxRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (staysInDialog && !isPopup) boxRef.current?.scrollIntoView?.({ block: "nearest" });
  }, [staysInDialog, isPopup, message]);

  if (isPopup) {
    if (routed) return null;
    return (
      <Toast
        alert
        variant={variant}
        content={title ? <><strong>{title}</strong> {children}</> : children}
        position={position}
        autoDismiss={autoDismiss}
        alertDuration={duration}
        onDismiss={onDismiss}
        className={className}
        style={style}
      />
    );
  }

  const iconName = tone === "danger" || tone === "warning" ? "alert" : tone === "success" ? "check-circle" : "info";

  return (
    <div
      ref={boxRef}
      role={tone === "danger" ? "alert" : "status"}
      aria-live={tone === "danger" ? "assertive" : "polite"}
      className={cn("eds-notice", TONE_CLASS[tone], className)}
      style={style}
    >
      <span className="eds-notice__icon" aria-hidden="true">
        <Icon name={iconName} size={18} />
      </span>
      <div className="eds-notice__content">{title && <strong className="eds-notice__title">{title}</strong>}{title && " "}{children}</div>
    </div>
  );
}

export default Notice;
