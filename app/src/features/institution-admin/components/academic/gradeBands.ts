export type BandRow = { label: string; lowerPercent: string; gradePoints: string; pass: boolean };

// Retest 22 Dec (school results): a scheme needs grade bands before it can be made active. These defaults are a
// common school scale; the Admin can change any row before saving.
export const DEFAULT_BANDS: BandRow[] = [
  { label: "A1", lowerPercent: "91", gradePoints: "10", pass: true },
  { label: "A2", lowerPercent: "81", gradePoints: "9", pass: true },
  { label: "B1", lowerPercent: "71", gradePoints: "8", pass: true },
  { label: "B2", lowerPercent: "61", gradePoints: "7", pass: true },
  { label: "C1", lowerPercent: "51", gradePoints: "6", pass: true },
  { label: "C2", lowerPercent: "41", gradePoints: "5", pass: true },
  { label: "D", lowerPercent: "33", gradePoints: "4", pass: true },
  { label: "E", lowerPercent: "0", gradePoints: "0", pass: false },
];

/** The same checks the server makes, in plain words. Returns the first problem, or "". */
export function gradeBandProblem(rows: BandRow[]): string {
  if (rows.length === 0) return "Add at least one grade band.";
  const labels = new Set<string>();
  const starts = new Set<number>();
  for (const [i, row] of rows.entries()) {
    const n = i + 1;
    const label = row.label.trim();
    if (!label) return `Row ${n}: enter a grade, for example A1.`;
    if (label.length > 5) return `Row ${n}: keep the grade to 5 characters or fewer.`;
    if (labels.has(label.toUpperCase())) return `The grade ${label} is used twice.`;
    labels.add(label.toUpperCase());
    const start = Number(row.lowerPercent);
    if (row.lowerPercent.trim() === "" || Number.isNaN(start) || start < 0 || start > 100)
      return `Row ${n}: the start mark must be a number from 0 to 100.`;
    if (starts.has(start)) return `Two grades start at ${start}%.`;
    starts.add(start);
    const points = Number(row.gradePoints);
    if (row.gradePoints.trim() === "" || Number.isNaN(points) || points < 0)
      return `Row ${n}: grade points must be 0 or more.`;
  }
  if (!starts.has(0)) return "One grade must start at 0%, so every mark gets a grade.";
  if (!rows.some((row) => row.pass)) return "Tick Pass for at least one grade.";
  const lowestPass = Math.min(...rows.filter((r) => r.pass).map((r) => Number(r.lowerPercent)));
  const highFail = rows.find((r) => !r.pass && Number(r.lowerPercent) > lowestPass);
  if (highFail) return `The fail grade ${highFail.label.trim()} starts above a pass grade. Fail grades must be the lowest.`;
  return "";
}
