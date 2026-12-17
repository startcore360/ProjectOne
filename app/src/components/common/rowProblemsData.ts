export type RowProblem = { field: string; message: string };

/** Every problem the server saved for a row ({"problems":[{field,message}]}); empty when it saved none. */
export function problemsIn(rowData: string | null | undefined): RowProblem[] {
  if (!rowData) return [];
  try {
    const list = (JSON.parse(rowData) as { problems?: unknown }).problems;
    if (!Array.isArray(list)) return [];
    return list
      .filter((p): p is RowProblem => typeof p?.field === "string" && typeof p?.message === "string")
      .map((p) => ({ field: p.field, message: p.message }));
  } catch {
    return [];
  }
}

/** "guardian1Mobile" becomes "Guardian 1 mobile" when there is no friendlier label for it. */
export function plainField(field: string, labels: Record<string, string> = {}): string {
  if (labels[field]) return labels[field];
  const spaced = field.replace(/([a-z])([A-Z0-9])/g, "$1 $2").replace(/([0-9])([A-Z])/g, "$1 $2").toLowerCase();
  return spaced.charAt(0).toUpperCase() + spaced.slice(1);
}
