import { useCallback, useEffect, useState } from "react";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Kpi,
  Panel,
  SkeletonTable,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { studentApi, type StudentAttendance, type StudentResults } from "../api/studentApi";

type Props = { tenantId: string; studentId: string };

const readable = (code: unknown) =>
  String(code ?? "")
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/^./, (c) => c.toUpperCase());
const showDate = (value: string) =>
  new Date(`${value}T00:00:00`).toLocaleDateString("en-GB", {
    day: "numeric",
    month: "short",
    year: "numeric",
  });

/** Loads one read-only view, with a retry when it fails. */
function useLoad<T>(task: () => Promise<{ data: T }>) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState("");
  const fetchData = useCallback(() => {
    task()
      .then((response) => {
        setData(response.data);
        setError("");
      })
      .catch((cause) => setError(getApiErrorMessage(cause)));
  }, [task]);
  // A retry clears the error first, so the loading state shows while it runs.
  const load = useCallback(() => {
    setError("");
    fetchData();
  }, [fetchData]);
  useEffect(() => {
    fetchData();
  }, [fetchData]);
  return { data, error, load };
}

export function StudentAttendanceTab({ tenantId, studentId }: Props) {
  const task = useCallback(() => studentApi.attendance(tenantId, studentId), [tenantId, studentId]);
  const { data, error, load } = useLoad<StudentAttendance>(task);
  if (error)
    return (
      <ErrorState
        title="Attendance could not be loaded"
        message={error}
        action={
          <Button variant="secondary" onClick={load}>
            Try again
          </Button>
        }
      />
    );
  if (!data) return <SkeletonTable rows={4} />;
  const { held, present, absent, on_leave: onLeave } = data.summary;
  if (!held)
    return (
      <Panel title="Attendance">
        <EmptyState
          title="No attendance yet"
          description="It appears here after a teacher submits a register."
        />
      </Panel>
    );
  return (
    <>
      <div className="kpi-grid">
        <Kpi
          label="Present"
          value={`${Math.round((present / held) * 100)}%`}
          context={`${present} of ${held}`}
          icon="check-circle"
          showSparkline={false}
          progress={[present, held, "Share of sessions present"]}
        />
        <Kpi
          label="Absent"
          value={String(absent)}
          context="Sessions missed"
          icon="alert"
          showSparkline={false}
        />
        <Kpi
          label="On approved leave"
          value={String(onLeave)}
          context="Sessions"
          icon="calendar"
          showSparkline={false}
        />
      </div>
      <Panel title="Recent attendance" description="Latest submitted registers.">
        <DataTable headers={["Date", "Session", "Status"]} empty={!data.entries.length}>
          {data.entries.map((entry, index) => (
            <tr key={`${entry.attendance_date}-${entry.session_kind}-${index}`}>
              <td>{showDate(entry.attendance_date)}</td>
              <td>{readable(entry.session_kind)}</td>
              <td>{readable(entry.status)}</td>
            </tr>
          ))}
        </DataTable>
      </Panel>
    </>
  );
}

export function StudentResultsTab({ tenantId, studentId }: Props) {
  const task = useCallback(() => studentApi.results(tenantId, studentId), [tenantId, studentId]);
  const { data, error, load } = useLoad<StudentResults>(task);
  const [downloadError, setDownloadError] = useState("");

  const download = async (reportCardId: string, label: string) => {
    setDownloadError("");
    try {
      const response = await studentApi.reportCardPdf(tenantId, reportCardId);
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = `report-card-${label}.pdf`;
      link.click();
      URL.revokeObjectURL(url);
    } catch (cause) {
      setDownloadError(getApiErrorMessage(cause));
    }
  };

  if (error)
    return (
      <ErrorState
        title="Results could not be loaded"
        message={error}
        action={
          <Button variant="secondary" onClick={load}>
            Try again
          </Button>
        }
      />
    );
  if (!data) return <SkeletonTable rows={4} />;
  return (
    <>
      <Panel title="Exam results" description="Only published results are shown.">
        {data.results.length === 0 ? (
          <EmptyState
            title="No published results"
            description="Results appear here after they are published."
          />
        ) : (
          <DataTable headers={["Exam", "Marks", "Percentage", "Grade", "Outcome"]}>
            {data.results.map((result) => (
              <tr key={result.exam_id}>
                <td>{result.exam_name}</td>
                <td>
                  {result.total_marks ?? "—"} / {result.max_total_marks ?? "—"}
                </td>
                <td>{result.percentage == null ? "—" : `${result.percentage}%`}</td>
                <td>{result.grade_letter ?? "—"}</td>
                <td>{result.overall_outcome ? readable(result.overall_outcome) : "—"}</td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
      {data.reportCards.length > 0 && (
        <Panel
          title="Report cards"
          description={downloadError || "Download the published report card."}
        >
          <DataTable headers={["Academic year", "Grade", "Download"]}>
            {data.reportCards.map((card) => (
              <tr key={card.report_card_id}>
                <td>{card.session_label}</td>
                <td>{card.grade_letter ?? "—"}</td>
                <td>
                  <Button
                    size="sm"
                    variant="secondary"
                    onClick={() => void download(card.report_card_id, card.session_label)}
                  >
                    Download PDF
                  </Button>
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
    </>
  );
}
