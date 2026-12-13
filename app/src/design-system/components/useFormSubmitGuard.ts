import { useCallback, useEffect, useRef, useState } from "react";
import { focusFormField } from "../../lib/focusFormField";
import type { ErrorSummaryItem } from "./ErrorSummary";
import { sameSummary, validateFormElement, type FormCheckOptions } from "./formSubmitGuard";

/**
 * The submit guard behind Form and FormModal: on submit it checks every field, and when something is
 * wrong it stops the submit, shows the error summary and moves the cursor to the first field to fix.
 * While the summary is open it follows the fields (wire `refresh` to the form's change, input and blur
 * events), so an entry goes away as soon as that field is fixed.
 */
export function useFormSubmitGuard(checkOptions: Pick<FormCheckOptions, "requiredHandledByForm"> = {}) {
  const requiredHandledByForm = Boolean(checkOptions.requiredHandledByForm);
  const formRef = useRef<HTMLFormElement | null>(null);
  const timer = useRef<number | null>(null);
  const [summary, setSummary] = useState<ErrorSummaryItem[]>([]);

  /** Returns true when the form may be submitted. */
  const check = useCallback((form: HTMLFormElement): boolean => {
    formRef.current = form;
    const items = validateFormElement(form, { requiredHandledByForm });
    setSummary(items);
    if (items.length > 0) {
      focusFormField(items[0].fieldId);
      return false;
    }
    return true;
  }, [requiredHandledByForm]);

  /** Re-reads the open summary after the fields have synced their validity (they do so in effects). */
  const refresh = useCallback(() => {
    if (timer.current !== null) window.clearTimeout(timer.current);
    timer.current = window.setTimeout(() => {
      timer.current = null;
      const form = formRef.current;
      if (!form) return;
      setSummary((current) => {
        if (current.length === 0) return current;
        const next = validateFormElement(form, { announce: false, requiredHandledByForm });
        return sameSummary(next, current) ? current : next;
      });
    }, 0);
  }, [requiredHandledByForm]);

  useEffect(
    () => () => {
      if (timer.current !== null) window.clearTimeout(timer.current);
    },
    [],
  );

  return { summary, check, refresh, formRef };
}
