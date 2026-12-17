import { focusFormField } from "../../lib/focusFormField";
import { Notice } from "./Notice";

export interface ErrorSummaryItem {
  /** The field's element id, so the link can move the cursor to it. */
  fieldId: string;
  /** The field's visible label, for example "Official email (login)". */
  label: string;
  /** The same message shown under the field. */
  message: string;
}

export interface ErrorSummaryProps {
  items: ErrorSummaryItem[];
  /** Heading override; defaults to "Fix 1 detail before saving" / "Fix N details before saving". */
  title?: string;
}

/**
 * D9 form-validation pattern: a persistent summary at the top of the form (never a toast) that names every
 * field needing attention; each entry jumps to its field, opening a collapsed section if needed. The same
 * message is shown inline under the field. Renders nothing when there is nothing to fix.
 */
export function ErrorSummary({ items, title }: ErrorSummaryProps) {
  if (items.length === 0) return null;
  const heading = title ?? `Fix ${items.length} ${items.length === 1 ? "detail" : "details"} before saving`;
  return (
    <Notice tone="danger" inline title={`${heading}:`} className="eds-error-summary">
      <ul className="eds-error-summary__list">
        {items.map((item) => (
          <li key={item.fieldId}>
            <a
              href={`#${item.fieldId}`}
              className="eds-error-summary__link"
              onClick={(event) => {
                event.preventDefault();
                focusFormField(item.fieldId);
              }}
            >
              <strong>{item.label}</strong>
            </a>
            {": "}
            {item.message}
          </li>
        ))}
      </ul>
    </Notice>
  );
}

export default ErrorSummary;
