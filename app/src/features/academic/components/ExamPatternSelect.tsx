import { SelectField } from "../../../design-system/components";
import type { ExamPattern } from "../api/examSetupApi";

/**
 * The optional exam pattern of a paper. Retired patterns are left out, except the one the paper already has.
 * With a pattern, the page shows the marks of `patternMarks` and does not let them be typed.
 */
export function ExamPatternSelect({
  id,
  patterns,
  value,
  current,
  error,
  onChange,
}: {
  id: string;
  patterns: ExamPattern[];
  value: string;
  current?: { id: string; name: string } | null;
  error?: string;
  onChange: (patternId: string) => void;
}) {
  const options = patterns
    .filter((item) => item.status === "ACTIVE" || item.id === current?.id)
    .map((item) => ({ value: item.id, label: `${item.patternName} v${item.versionNo}` }));
  if (current && !options.some((item) => item.value === current.id))
    options.push({ value: current.id, label: current.name });
  // A college or school that uses no patterns sees the form it always had.
  if (options.length === 0) return null;
  return (
    <SelectField
      id={id}
      label="Exam pattern (optional)"
      value={value}
      error={error}
      hint={value ? "The marks come from the parts of the pattern." : undefined}
      options={[{ value: "", label: "No pattern, one mark for the paper" }, ...options]}
      onChange={(e) => onChange(e.target.value)}
    />
  );
}
