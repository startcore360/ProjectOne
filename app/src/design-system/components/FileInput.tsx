import { useState, type ChangeEvent } from "react";
import { Icon } from "../../components/ui/Icon";
import { FormField } from "./FormField";

export interface FileInputProps {
  id: string;
  label: string;
  /** Called with the chosen files (an empty array when the choice is cleared or rejected). */
  onChange: (files: File[]) => void;
  accept?: string;
  multiple?: boolean;
  hint?: string;
  /** Error from the caller (for example a server rejection). Shown in place of the size error. */
  error?: string | null;
  required?: boolean;
  disabled?: boolean;
  /** Files larger than this are rejected with an inline error and not passed to onChange. */
  maxSizeBytes?: number;
  name?: string;
}

function formatSize(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${Math.round((bytes / (1024 * 1024)) * 10) / 10} MB`;
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

/**
 * A labelled native file picker with hint, error, size limit and the chosen file names.
 * For drag-and-drop uploads use `components/common/FileDrop`.
 */
export function FileInput({
  id,
  label,
  onChange,
  accept,
  multiple = false,
  hint,
  error,
  required,
  disabled,
  maxSizeBytes,
  name,
}: FileInputProps) {
  const [chosen, setChosen] = useState<File[]>([]);
  const [sizeError, setSizeError] = useState<string | null>(null);

  const handleChange = (event: ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(event.target.files ?? []);
    const tooBig = maxSizeBytes ? files.find((file) => file.size > maxSizeBytes) : undefined;
    if (tooBig && maxSizeBytes) {
      setSizeError(`${tooBig.name} is larger than ${formatSize(maxSizeBytes)}.`);
      setChosen([]);
      event.target.value = "";
      onChange([]);
      return;
    }
    setSizeError(null);
    setChosen(files);
    onChange(files);
  };

  return (
    <FormField id={id} label={label} hint={hint} error={error || sizeError} required={required} className="eds-file-input">
      {(control) => (
        <>
          <input
            {...control}
            name={name}
            type="file"
            accept={accept}
            multiple={multiple}
            disabled={disabled}
            onChange={handleChange}
            className="eds-file-input__control"
          />
          {chosen.length > 0 ? (
            <ul className="eds-file-input__list" aria-label="Chosen files">
              {chosen.map((file) => (
                <li key={`${file.name}-${file.size}`}>
                  <Icon name="file-text" size={14} /> <span>{file.name}</span>{" "}
                  <span className="eds-file-input__size">{formatSize(file.size)}</span>
                </li>
              ))}
            </ul>
          ) : null}
        </>
      )}
    </FormField>
  );
}

export default FileInput;
