import type { FormEvent, FormHTMLAttributes, Ref } from "react";
import { ErrorSummary } from "./ErrorSummary";
import { useFormSubmitGuard } from "./useFormSubmitGuard";

export type FormProps = FormHTMLAttributes<HTMLFormElement> & {
  /** Heading override for the error summary. */
  summaryTitle?: string;
  ref?: Ref<HTMLFormElement>;
};

/**
 * A <form> with the D9 validation pattern built in: fields validate while typing (design-system fields) and
 * on submit every field is checked, the error summary is shown at the top, and the first invalid field gets
 * focus. The submit handler runs only when every field is valid. The browser's own bubbles are turned off.
 */
export function Form({ onSubmit, onChange, onBlur, summaryTitle, children, ref, noValidate, ...rest }: FormProps) {
  // `noValidate` from the caller means the form already checks its required fields with its own messages:
  // leave empty fields to it and block only format problems (the browser's bubbles are off either way).
  const { summary, check, refresh, formRef } = useFormSubmitGuard({ requiredHandledByForm: Boolean(noValidate) });

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    if (!check(event.currentTarget)) {
      event.preventDefault();
      event.stopPropagation();
      return;
    }
    onSubmit?.(event as Parameters<NonNullable<FormProps["onSubmit"]>>[0]);
  };

  return (
    <form
      {...rest}
      ref={(node) => {
        formRef.current = node;
        if (typeof ref === "function") ref(node);
        else if (ref) ref.current = node;
      }}
      noValidate
      onSubmit={handleSubmit}
      onChange={(event) => {
        refresh();
        onChange?.(event);
      }}
      onBlur={(event) => {
        refresh();
        onBlur?.(event);
      }}
    >
      <ErrorSummary items={summary} title={summaryTitle} />
      {children}
    </form>
  );
}

export default Form;
