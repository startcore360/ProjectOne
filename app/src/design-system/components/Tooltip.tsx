import { cloneElement, isValidElement, useEffect, useId, useRef, useState, type ReactElement, type ReactNode } from "react";
import { cn } from "../../lib/utils";

export type TooltipPlacement = "top" | "bottom" | "left" | "right";

export interface TooltipProps {
  /** Short supporting text. Never put essential information or actions only in a tooltip. */
  content: ReactNode;
  /** One focusable element (a button, link or input). It gets `aria-describedby` automatically. */
  children: ReactElement;
  placement?: TooltipPlacement;
  /** Delay before showing on hover, in ms. Focus shows it immediately. */
  delay?: number;
  className?: string;
}

const PLACEMENT_CLASS: Record<TooltipPlacement, string> = {
  top: "eds-tooltip__bubble--top",
  bottom: "eds-tooltip__bubble--bottom",
  left: "eds-tooltip__bubble--left",
  right: "eds-tooltip__bubble--right",
};

/** Shows a small hint on hover and keyboard focus; Escape hides it. */
export function Tooltip({ content, children, placement = "top", delay = 300, className }: TooltipProps) {
  const [open, setOpen] = useState(false);
  const timer = useRef<number | undefined>(undefined);
  const tooltipId = `tooltip-${useId()}`;

  const clear = () => window.clearTimeout(timer.current);
  const show = (wait: number) => {
    clear();
    if (wait <= 0) setOpen(true);
    else timer.current = window.setTimeout(() => setOpen(true), wait);
  };
  const hide = () => {
    clear();
    setOpen(false);
  };

  useEffect(() => () => window.clearTimeout(timer.current), []);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open]);

  const trigger = isValidElement<{ "aria-describedby"?: string }>(children)
    ? cloneElement(children, {
        "aria-describedby": [children.props["aria-describedby"], open ? tooltipId : undefined].filter(Boolean).join(" ") || undefined,
      })
    : children;

  return (
    <span
      className={cn("eds-tooltip", className)}
      onMouseEnter={() => show(delay)}
      onMouseLeave={hide}
      onFocus={() => show(0)}
      onBlur={hide}
    >
      {trigger}
      {open ? (
        <span role="tooltip" id={tooltipId} className={cn("eds-tooltip__bubble", PLACEMENT_CLASS[placement])}>
          {content}
        </span>
      ) : null}
    </span>
  );
}

export default Tooltip;
