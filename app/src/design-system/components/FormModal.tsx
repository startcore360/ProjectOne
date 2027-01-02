import { useCallback, useId, useState, type FormEvent, type ReactNode } from "react";
import Button from "./Button";
import { Modal, type ModalSize } from "./Modal";
import { Notice } from "./Notice";
import { ErrorSummary } from "./ErrorSummary";
import { useFormSubmitGuard } from "./useFormSubmitGuard";

export interface FormModalProps {
  isOpen: boolean;
  onClose: () => void;
  title: string;
  /** One plain sentence under the title that says what saving does. */
  description: string;
  kicker?: string;
  /**
   * Called on submit (the default form submit is prevented). If it returns a promise, the
   * footer shows the busy state until it settles.
   */
  onSubmit: (event: FormEvent<HTMLFormElement>) => void | Promise<unknown>;
  children: ReactNode;
  submitLabel?: string;
  cancelLabel?: string;
  submitTone?: "primary" | "danger";
  /** Controlled busy state (for example from a mutation). Combined with the internal one. */
  busy?: boolean;
  /** Disable submit (for example while the form is invalid or unchanged). */
  submitDisabled?: boolean;
  /** A form-level error (server error, conflict). Shown as a banner above the fields. */
  error?: string | null;
  size?: ModalSize;
  /** See Modal: closing with typed text asks first; pass a value only to decide it yourself. */
  unsavedChanges?: boolean;
  className?: string;
}

/**
 * A Modal holding one form, with the standard footer: Cancel on the left of Submit, Submit
 * busy while saving, nothing closes the dialog mid-save, and form-level errors shown in one
 * banner at the top. Field errors still belong next to their fields.
 */
export function FormModal({
  isOpen,
  onClose,
  title,
  description,
  kicker,
  onSubmit,
  children,
  submitLabel = "Save",
  cancelLabel = "Cancel",
  submitTone = "primary",
  busy = false,
  submitDisabled = false,
  error,
  size = "md",
  unsavedChanges,
  className,
}: FormModalProps) {
  const formId = `form-modal-${useId()}`;
  const [pending, setPending] = useState(false);
  const working = busy || pending;
  const { summary, check, refresh, formRef } = useFormSubmitGuard();

  const handleClose = useCallback(() => {
    if (!working) onClose();
  }, [onClose, working]);

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (working) return;
    if (!check(event.currentTarget)) return;
    const result = onSubmit(event);
    if (result && typeof (result as Promise<unknown>).then === "function") {
      setPending(true);
      try {
        await result;
      } catch {
        // The caller reports the failure through the `error` prop; keep the dialog open.
      } finally {
        setPending(false);
      }
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={handleClose}
      title={title}
      description={description}
      kicker={kicker}
      size={size}
      className={className}
      busy={working}
      unsavedChanges={unsavedChanges}
      footer={
        <>
          <Button variant="secondary" onClick={handleClose} disabled={working}>
            {cancelLabel}
          </Button>
          <Button
            type="submit"
            form={formId}
            variant={submitTone === "danger" ? "danger" : "primary"}
            busy={working}
            disabled={submitDisabled}
          >
            {submitLabel}
          </Button>
        </>
      }
    >
      <form
        id={formId}
        ref={(node) => {
          formRef.current = node;
        }}
        className="app-form eds-form-modal__form"
        onSubmit={handleSubmit}
        onChange={refresh}
        onBlur={refresh}
        noValidate
        aria-busy={working || undefined}
      >
        <ErrorSummary items={summary} />
        {error ? (
          <Notice tone="danger" inline className="eds-form-modal__error">
            {error}
          </Notice>
        ) : null}
        {children}
      </form>
    </Modal>
  );
}

export default FormModal;
