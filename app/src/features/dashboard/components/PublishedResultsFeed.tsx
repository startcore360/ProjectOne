import { useCallback, useEffect, useRef, useState } from "react";
import { Badge, Button, DataTable, EmptyState, ErrorState, Panel, SkeletonText } from "../../../design-system/components";
import { useFeedback } from "../../../hooks";
import api from "../../../services/axios";
import { sharedGet } from "../api/sharedGet";
import { formatDateTime } from "../../../utils/dateUtils";

/** One subject line of a published result (PublishedResultsReader `lines`). */
type ResultLine = {
  exam_name?: string | null;
  subject_name?: string | null;
  marks_obtained?: number | string | null;
  max_marks?: number | string | null;
  is_absent?: boolean | null;
  is_pass?: boolean | null;
  grade_label?: string | null;
};

/** A published exam result or report card, as the student and guardian results endpoints return it. */
export type PublishedResult = {
  item_key?: string;
  exam_name?: string | null;
  kind?: string | null;
  published_at?: string | null;
  total_marks?: number | string | null;
  max_total_marks?: number | string | null;
  percentage?: number | string | null;
  grade_letter?: string | null;
  overall_outcome?: string | null;
  lines?: ResultLine[] | null;
};

function num(value: unknown): number | null {
  if (value == null || value === "") return null;
  const n = Number(value);
  return Number.isFinite(n) ? n : null;
}

/** "42" or "42.5" — no trailing ".00" for whole marks. */
function marks(value: unknown): string {
  const n = num(value);
  if (n == null) return "—";
  return Number.isInteger(n) ? String(n) : n.toFixed(2).replace(/0+$/, "").replace(/\.$/, "");
}

function lineResult(line: ResultLine): { label: string; tone: "success" | "danger" | "neutral" } {
  if (line.is_absent) return { label: "Absent", tone: "neutral" };
  if (line.is_pass === true) return { label: "Pass", tone: "success" };
  if (line.is_pass === false) return { label: "Fail", tone: "danger" };
  return { label: "—", tone: "neutral" };
}

/**
 * RT-03: published results for a student or a guardian's child, shown subject by subject (marks, out of,
 * pass or fail) with the total, percentage and grade — not one bare "Total marks" figure. Only approved
 * and published marks ever reach this endpoint; the server enforces own-record / linked-child access.
 */
export function PublishedResultsFeed({ endpoint, title = "Published results", description, emptyMessage, canDownload = false }: {
  endpoint: string; title?: string; description: string; emptyMessage: string;
  /** EX-27: shows "Download PDF" on each result. The server gives only the student's own, or the linked child's, published results. */
  canDownload?: boolean;
}) {
  const [rows, setRows] = useState<PublishedResult[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [denied, setDenied] = useState(false);
  const requestVersion = useRef(0);
  const [downloading, setDownloading] = useState("");
  const notify = useFeedback();

  const download = async (row: PublishedResult) => {
    if (!row.item_key) return;
    setDownloading(row.item_key);
    try {
      const { data } = await api.get<Blob>(`${endpoint}/${row.item_key}/pdf`, { responseType: "blob" });
      const url = URL.createObjectURL(data);
      const link = document.createElement("a");
      link.href = url;
      link.download = `${(row.exam_name ?? "Result").replace(/[^\w -]+/g, "").trim() || "Result"}.pdf`;
      link.click();
      URL.revokeObjectURL(url);
    } catch {
      notify.error("Could not download the PDF. Refresh the page and try again.");
    } finally {
      setDownloading("");
    }
  };

  const load = useCallback(async () => {
    const version = ++requestVersion.current;
    setLoading(true); setError(null); setDenied(false);
    try {
      const { data } = await sharedGet<PublishedResult[]>(endpoint);
      if (version === requestVersion.current) setRows(Array.isArray(data) ? data : []);
    } catch (cause) {
      if (version !== requestVersion.current) return;
      const status = (cause as { response?: { status?: number } })?.response?.status;
      const noAccess = status === 401 || status === 403;
      setDenied(noAccess);
      setError(noAccess
        ? "You don't have access to these results. Ask your school admin if you need it."
        : "Couldn't load the results. Check your connection and try again.");
    } finally {
      if (version === requestVersion.current) setLoading(false);
    }
  }, [endpoint]);
  useEffect(() => { void load(); return () => { requestVersion.current += 1; }; }, [load]);

  return (
    <Panel title={title} description={description}>
      {loading && (
        <div role="status" aria-busy="true" className="app-dashboard__data-status">
          <span className="sr-only">Loading results…</span>
          <SkeletonText lines={3} />
        </div>
      )}
      {!loading && error && (
        <ErrorState
          title={denied ? "No access" : "Could not load results"}
          message={error}
          action={denied ? undefined : <Button size="sm" variant="secondary" onClick={() => void load()}>Retry</Button>}
        />
      )}
      {!loading && !error && rows.length === 0 && (
        <EmptyState title="No published results yet" description={emptyMessage} icon="check-circle" />
      )}
      {!loading && !error && rows.length > 0 && (
        <div className="app-results-feed">
          {rows.map((row, index) => {
            const lines = Array.isArray(row.lines) ? row.lines : [];
            const isReportCard = row.kind === "REPORT_CARD";
            const showGrade = lines.some((line) => Boolean(line.grade_label));
            const pct = num(row.percentage);
            const max = num(row.max_total_marks);
            return (
              <section key={row.item_key ?? `${row.exam_name}-${index}`} className="app-results-feed__item"
                aria-label={row.exam_name ?? "Result"}>
                <header className="app-results-feed__head">
                  <div>
                    <strong>{row.exam_name ?? "Result"}</strong>
                    <span>{isReportCard ? "Report card" : "Exam result"}
                      {row.published_at ? ` · Published ${formatDateTime(row.published_at)}` : ""}</span>
                  </div>
                  {row.overall_outcome && (
                    <Badge tone={row.overall_outcome === "PASS" ? "success" : "danger"}>
                      {row.overall_outcome === "PASS" ? "Passed" : "Not passed"}
                    </Badge>
                  )}
                </header>
                {lines.length > 0 && (
                  <DataTable headers={[...(isReportCard ? ["Exam"] : []), "Subject", "Marks", "Out of", ...(showGrade ? ["Grade"] : []), "Result"]}
                    ariaLabel={`${row.exam_name ?? "Result"} marks by subject`} pagination={false} mobileCards={false} tableClassName="app-table--fit">
                    {lines.map((line, i) => {
                      const r = lineResult(line);
                      return (
                        <tr key={`${line.exam_name ?? ""}-${line.subject_name ?? ""}-${i}`}>
                          {isReportCard && <td>{line.exam_name ?? "—"}</td>}
                          <td>{line.subject_name ?? "—"}</td>
                          <td>{line.is_absent ? "—" : marks(line.marks_obtained)}</td>
                          <td>{marks(line.max_marks)}</td>
                          {showGrade && <td>{line.grade_label ?? "—"}</td>}
                          <td><Badge tone={r.tone}>{r.label}</Badge></td>
                        </tr>
                      );
                    })}
                  </DataTable>
                )}
                <p className="app-results-feed__total">
                  Total <strong>{marks(row.total_marks)}{max != null ? ` / ${marks(max)}` : ""}</strong>
                  {pct != null ? ` (${marks(pct)}%)` : ""}
                  {row.grade_letter ? <> · Grade <strong>{row.grade_letter}</strong></> : null}
                </p>
                {canDownload && row.item_key && (
                  <div className="app-inline-actions">
                    <Button size="sm" variant="secondary" busy={downloading === row.item_key} disabled={Boolean(downloading)}
                      aria-label={`Download PDF of ${row.exam_name ?? "result"}`} onClick={() => void download(row)}>
                      Download PDF
                    </Button>
                  </div>
                )}
              </section>
            );
          })}
        </div>
      )}
    </Panel>
  );
}
