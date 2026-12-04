import { useId, useRef, useState } from "react";

type Props = {
  label: string;
  onFile: (file: File | null) => void;
  error?: string;
  maxBytes?: number;
  accept?: string;
  helpText?: string;
};

const DEFAULT_MAX_BYTES = 10_485_760;
const DEFAULT_ACCEPT = ".pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.jpg,.jpeg,.png,.txt";

function formatAcceptList(accept: string): string {
  if (accept === DEFAULT_ACCEPT) {
    return "PDF, Office documents, JPG, PNG or TXT";
  }
  const parts = accept
    .split(",")
    .map((p) => p.trim())
    .filter(Boolean);
  const extensions = parts.map((p) => p.replace(/^\./, "").toUpperCase());
  if (extensions.length === 0) return "Supported files";
  if (extensions.length === 1) return extensions[0];
  if (extensions.length === 2) return `${extensions[0]} or ${extensions[1]}`;
  return `${extensions.slice(0, -1).join(", ")}, or ${extensions[extensions.length - 1]}`;
}

function formatMiB(bytes: number) {
  if (bytes < 104_858) return `${bytes.toLocaleString()} bytes`;
  const value = bytes / (1024 * 1024);
  return `${Number.isInteger(value) ? value : value.toFixed(1)} MiB`;
}

export function FileDrop({
  label,
  onFile,
  error,
  maxBytes = DEFAULT_MAX_BYTES,
  accept = DEFAULT_ACCEPT,
  helpText,
}: Props) {
  const input = useRef<HTMLInputElement>(null);
  const id = useId();
  const [validationError, setValidationError] = useState<string | null>(null);
  const [fileName, setFileName] = useState("");
  const [dragging, setDragging] = useState(false);
  const helpId = `${id}-help`;
  const errorId = `${id}-error`;
  const visibleError = error ?? validationError;

  // FE-UX-002: the picker filters by type, a drop does not, so check dropped files here.
  const typeAllowed = (file: File) => {
    const rules = accept.split(",").map((x) => x.trim().toLowerCase()).filter(Boolean);
    if (rules.length === 0) return true;
    const name = file.name.toLowerCase();
    const mime = (file.type || "").toLowerCase();
    return rules.some((rule) => rule.startsWith(".") ? name.endsWith(rule) : rule.endsWith("/*") ? mime.startsWith(rule.slice(0, -1)) : mime === rule);
  };

  const select = (file?: File, dropped = false) => {
    if (file && dropped && !typeAllowed(file)) {
      setValidationError(`That file type is not allowed. ${formatAcceptList(accept)}.`);
      setFileName("");
      onFile(null);
      if (input.current) input.current.value = "";
      return;
    }
    if (file && file.size > maxBytes) {
      setValidationError(`The selected file is too large. Choose a file no larger than ${formatMiB(maxBytes)}.`);
      setFileName("");
      onFile(null);
      if (input.current) input.current.value = "";
      return;
    }
    setValidationError(null);
    setFileName(file?.name ?? "");
    onFile(file ?? null);
  };

  return (
    <div className="file-drop">
      <label htmlFor={id}>{label}</label>
      <div
        className="file-drop__zone"
        data-dragging={dragging}
        onDragOver={(event) => { event.preventDefault(); setDragging(true); }}
        onDragLeave={() => setDragging(false)}
        onDrop={(event) => { event.preventDefault(); setDragging(false); select(event.dataTransfer.files?.[0], true); }}
      >
        <button type="button" className="eds-button eds-button--secondary eds-button--sm" aria-controls={id} onClick={() => input.current?.click()}>
          {fileName ? "Change file" : "Choose file"}
        </button>
        <span className="file-drop__name" aria-live="polite">{fileName || "or drag a file here"}</span>
      <input
        className="sr-only"
        tabIndex={-1}
        ref={input}
        id={id}
        type="file"
        accept={accept}
        aria-invalid={Boolean(visibleError)}
        aria-describedby={visibleError ? `${helpId} ${errorId}` : helpId}
        onChange={(event) => select(event.target.files?.[0])}
      />
      </div>
      <p id={helpId}>{helpText ?? `${formatAcceptList(accept)}. Maximum ${formatMiB(maxBytes)}.`}</p>
      {visibleError && <p id={errorId} role="alert">{visibleError}</p>}
    </div>
  );
}
