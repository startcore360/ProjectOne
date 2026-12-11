import type { ReactNode } from "react";
import { plainField, problemsIn } from "./rowProblemsData";

/**
 * What is wrong in one row, one problem per line: the column, then what to change. Falls back to the single
 * saved message for rows saved before problems were kept separately.
 */
export function RowProblems({
  rowData,
  fallback,
  labels,
}: {
  rowData: string | null | undefined;
  fallback: ReactNode;
  labels?: Record<string, string>;
}) {
  const problems = problemsIn(rowData);
  if (problems.length === 0) return <>{fallback}</>;
  return (
    <ul className="app-cell-lines" style={{ margin: 0, paddingLeft: "1.1rem" }}>
      {problems.map((p, i) => (
        <li key={`${p.field}-${i}`}>
          <strong>{plainField(p.field, labels)}:</strong> {p.message}
        </li>
      ))}
    </ul>
  );
}
