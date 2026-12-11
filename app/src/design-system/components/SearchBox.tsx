import { useId } from "react";
import { Icon } from "../../components/ui/Icon";

export interface SearchBoxProps {
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
  className?: string;
  /** A visible label. Use it in filter rows, so the search lines up with the other fields. */
  label?: string;
}

export function SearchBox({
  value,
  onChange,
  placeholder = "Search records",
  className = "",
  label,
}: SearchBoxProps) {
  const id = useId();
  const Box = label ? "div" : "label";
  const box = (
    <Box className={`app-search ${className}`.trim()}>
      <span aria-hidden="true">
        <Icon name="search" size={17} />
      </span>
      {!label && <span className="visually-hidden">Search</span>}
      <input
        id={label ? id : undefined}
        className="app-search__input"
        value={value}
        onChange={(e) => onChange(e.target.value)}
        placeholder={placeholder}
      />
    </Box>
  );
  if (!label) return box;
  return (
    <div className="app-search-field">
      <label htmlFor={id}>{label}</label>
      {box}
    </div>
  );
}
