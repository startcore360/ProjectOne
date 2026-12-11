import { useId, useRef, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { Icon } from "../../components/ui/Icon";
import { cn } from "../../lib/utils";
import Kicker from "./Kicker";
import { useDialogFocus } from "./useDialogFocus";

export type DrawerSide = "right" | "left";
export type DrawerSize = "sm" | "md" | "lg";

export interface DrawerProps {
  isOpen: boolean;
  onClose: () => void;
  title: string;
  /** One plain sentence under the title, like a Modal or page header. */
  description?: string;
  kicker?: string;
  footer?: ReactNode;
  children: ReactNode;
  side?: DrawerSide;
  size?: DrawerSize;
  closeOnBackdrop?: boolean;
  className?: string;
}

const SIDE_CLASS: Record<DrawerSide, string> = {
  right: "eds-drawer--right",
  left: "eds-drawer--left",
};

/**
 * A side panel for record details or a secondary task that keeps the list visible behind it.
 * Same keyboard rules as Modal (Escape, focus trap, focus return). On phones it fills the width.
 */
export function Drawer({
  isOpen,
  onClose,
  title,
  description,
  kicker,
  footer,
  children,
  side = "right",
  size = "md",
  closeOnBackdrop = true,
  className,
}: DrawerProps) {
  const panelRef = useRef<HTMLElement>(null);
  const reactId = useId();
  const titleId = `drawer-title-${reactId}`;
  const descriptionId = `drawer-description-${reactId}`;

  useDialogFocus(panelRef, isOpen, onClose);

  if (!isOpen) return null;

  const drawer = (
    <div
      className="eds-drawer-backdrop"
      role="presentation"
      onMouseDown={(e) => {
        if (closeOnBackdrop && e.target === e.currentTarget) onClose();
      }}
    >
      <section
        ref={panelRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={description ? descriptionId : undefined}
        data-size={size}
        tabIndex={-1}
        className={cn("eds-drawer", SIDE_CLASS[side], className)}
      >
        <header className="eds-drawer__header">
          <div>
            {kicker ? <Kicker>{kicker}</Kicker> : null}
            <h2 id={titleId} className="eds-drawer__title">
              {title}
            </h2>
            {description ? (
              <p id={descriptionId} className="eds-drawer__description">
                {description}
              </p>
            ) : null}
          </div>
          <button type="button" className="app-icon-button app-modal__close" onClick={onClose} aria-label="Close">
            <Icon name="x" size={16} />
          </button>
        </header>
        <div className="eds-drawer__body">{children}</div>
        {footer ? <footer className="eds-drawer__footer">{footer}</footer> : null}
      </section>
    </div>
  );

  return typeof document !== "undefined" ? createPortal(drawer, document.body) : drawer;
}

export default Drawer;
