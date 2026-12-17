import { useId, useRef, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { Icon } from "../../components/ui/Icon";
import Kicker from "./Kicker";
import { useDialogFocus } from "./useDialogFocus";

export type ModalSize = "sm" | "md" | "lg" | "xl";

export interface ModalProps {
  isOpen: boolean;
  onClose: () => void;
  title?: string;
  titleId?: string;
  kicker?: string;
  description?: string;
  footer?: ReactNode;
  children: ReactNode;
  size?: ModalSize;
  className?: string;
  closeOnBackdrop?: boolean;
}

// Width is controlled exclusively by the data-size CSS attribute selectors in components.css.
// No Tailwind utility classes needed here — having both mechanisms caused cascade conflicts.

export function Modal({
  isOpen,
  onClose,
  title,
  titleId: customTitleId,
  kicker,
  description,
  footer,
  children,
  size = "md",
  className = "",
  closeOnBackdrop = true,
}: ModalProps) {
  const contentRef = useRef<HTMLElement>(null);
  const reactId = useId();
  const titleId = customTitleId ?? `modal-title-${reactId}`;
  const descriptionId = `modal-description-${reactId}`;

  // Escape closes, Tab stays inside, focus moves in on open and back out on close.
  useDialogFocus(contentRef, isOpen, onClose);

  if (!isOpen) return null;

  const modalElement = (
    <div
      className="app-modal-backdrop"
      role="presentation"
      onMouseDown={(e) => {
        if (closeOnBackdrop && e.target === e.currentTarget) {
          onClose();
        }
      }}
    >
      <section
        ref={contentRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={title ? titleId : undefined}
        aria-describedby={description ? descriptionId : undefined}
        data-size={size}
        tabIndex={-1}
        className={`app-modal ${className}`.trim()}
      >
        {(title || kicker || description) && (
          <header>
            <div>
              {kicker && <Kicker>{kicker}</Kicker>}
              {title && <h2 id={titleId}>{title}</h2>}
              {description && <p id={descriptionId}>{description}</p>}
            </div>
            <button
              type="button"
              className="app-icon-button app-modal__close"
              onClick={onClose}
              aria-label="Close"
            >
              <Icon name="x" size={16} />
            </button>
          </header>
        )}
        <div className="app-modal__body">{children}</div>
        {footer && <footer className="app-modal__footer">{footer}</footer>}
      </section>
    </div>
  );

  if (typeof document !== "undefined") {
    return createPortal(modalElement, document.body);
  }
  return modalElement;
}

export default Modal;
