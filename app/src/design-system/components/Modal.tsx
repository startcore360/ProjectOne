import { useId, useRef, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { Icon } from "../../components/ui/Icon";
import Kicker from "./Kicker";
import Button from "./Button";
import { DialogContext } from "./dialogContext";
import { useDialogFocus } from "./useDialogFocus";
import { useUnsavedGuard } from "./useUnsavedGuard";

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
  /** While true (saving), the X button, Escape and a click outside do nothing. */
  busy?: boolean;
  /**
   * Closing with typed text asks first; the dialog works this out by itself. Pass true or false only when the
   * caller knows better (for example true on a last step that shows no fields).
   */
  unsavedChanges?: boolean;
}

/** "Close without saving?", shown on top of a Modal or Drawer that still holds typed text. */
export function DiscardPrompt({ isOpen, onKeep, onDiscard }: { isOpen: boolean; onKeep: () => void; onDiscard: () => void }) {
  return (
    <Modal
      isOpen={isOpen}
      onClose={onKeep}
      title="Close without saving?"
      description="What you typed here will be lost."
      size="sm"
      unsavedChanges={false}
      footer={
        <>
          <Button variant="secondary" onClick={onKeep}>Keep editing</Button>
          <Button variant="danger" onClick={onDiscard}>Close without saving</Button>
        </>
      }
    >
      {null}
    </Modal>
  );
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
  busy = false,
  unsavedChanges,
}: ModalProps) {
  const contentRef = useRef<HTMLElement>(null);
  const reactId = useId();
  const titleId = customTitleId ?? `modal-title-${reactId}`;
  const descriptionId = `modal-description-${reactId}`;

  const guard = useUnsavedGuard(contentRef, isOpen, onClose, unsavedChanges);
  const requestClose = () => {
    if (!busy) guard.requestClose();
  };

  // Escape closes, Tab stays inside, focus moves in on open and back out on close.
  useDialogFocus(contentRef, isOpen, requestClose);

  if (!isOpen) return null;

  const modalElement = (
    <div
      className="app-modal-backdrop"
      role="presentation"
      onMouseDown={(e) => {
        if (closeOnBackdrop && e.target === e.currentTarget) {
          requestClose();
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
              onClick={requestClose}
              disabled={busy}
              aria-label="Close"
            >
              <Icon name="x" size={16} />
            </button>
          </header>
        )}
        <DialogContext.Provider value={true}>
          <div className="app-modal__body">{children}</div>
          {footer && <footer className="app-modal__footer">{footer}</footer>}
        </DialogContext.Provider>
      </section>
    </div>
  );

  return (
    <>
      {typeof document !== "undefined" ? createPortal(modalElement, document.body) : modalElement}
      {guard.asking && <DiscardPrompt isOpen onKeep={guard.keepEditing} onDiscard={guard.discard} />}
    </>
  );
}

export default Modal;
