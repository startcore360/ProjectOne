import { useEffect, useState } from "react";
import { PercentBars } from "../../../components/common/PercentBars";
import { EmptyState, Kpi, Notice, Panel, SkeletonTable } from "../../../design-system/components";
import { studentApi, type StudentAttendance, type StudentResults } from "../api/studentApi";
import { useLoadStatus } from "../../../lib/useLoadStatus";

type Props = {
  tenantId: string;
  studentId: string;
  canViewAttendance: boolean;
  canViewResults: boolean;
};
/** Below this share of sessions, attendance is pointed out on screen. */
const LOW_ATTENDANCE = 75;

const percent = (part: number, whole: number) => (whole ? Math.round((part / whole) * 100) : 0);
const monthLabel = (month: string) =>
  new Date(`${month}-01T00:00:00`).toLocaleDateString("en-GB", { month: "short" });

export function StudentOverviewTab({
  tenantId,
  studentId,
  canViewAttendance,
  canViewResults,
}: Props) {
  const [attendance, setAttendance] = useState<StudentAttendance | null>(null);
  const [results, setResults] = useState<StudentResults | null>(null);
  const loadKey = `${tenantId}/${studentId}/${canViewAttendance}/${canViewResults}`;
  const { loading, error: loadError, finish } = useLoadStatus(loadKey);
  const failed = loadError !== "";

  useEffect(() => {
    let active = true;
    // Either part may fail on its own; the other is still shown, with a note that some data is missing.
    let anyFailed = false;
    const read = <T,>(allowed: boolean, task: () => Promise<{ data: T }>) =>
      allowed
        ? task()
            .then((response) => response.data)
            .catch(() => {
              anyFailed = true;
              return null;
            })
        : Promise.resolve(null);
    void Promise.all([
      read(canViewAttendance, () => studentApi.attendance(tenantId, studentId)),
      read(canViewResults, () => studentApi.results(tenantId, studentId)),
    ]).then(([attendanceData, resultData]) => {
      if (!active) return;
      setAttendance(attendanceData);
      setResults(resultData);
      finish(loadKey, anyFailed ? "failed" : "");
    });
    return () => {
      active = false;
    };
  }, [tenantId, studentId, canViewAttendance, canViewResults, loadKey, finish]);

  if (loading) return <SkeletonTable rows={4} />;

  const summary = attendance?.summary;
  const held = summary?.held ?? 0;
  const months = (attendance?.months ?? []).map((month) => ({
    label: monthLabel(month.month),
    value: percent(month.present, month.held),
  }));
  const share =
    summary && held
      ? [
          { label: "Present", value: percent(summary.present, held) },
          { label: "Absent", value: percent(summary.absent, held) },
          { label: "Leave", value: percent(summary.on_leave, held) },
        ]
      : [];
  const exams = (results?.results ?? []).filter((result) => result.percentage != null);
  const marks = exams
    .map((result) => ({ label: result.exam_name, value: Math.round(Number(result.percentage)) }))
    .reverse();
  const latest = exams[0];
  const passed = (results?.results ?? []).filter(
    (result) => result.overall_outcome === "PASS",
  ).length;
  const lowMonths = months.filter((month) => month.value < LOW_ATTENDANCE);

  return (
    <>
      {failed && (
        <Notice tone="warning">
          Some figures could not be loaded. Open this page again in a moment.
        </Notice>
      )}
      <div className="kpi-grid">
        {canViewAttendance && (
          <Kpi
            label="Attendance"
            value={held ? `${percent(summary!.present, held)}%` : "—"}
            context={held ? `${summary!.present} of ${held} sessions` : "No attendance yet"}
            icon="check-circle"
            showSparkline={false}
            progress={held ? [summary!.present, held, "Share of sessions present"] : undefined}
          />
        )}
        {canViewAttendance && (
          <Kpi
            label="Sessions absent"
            value={held ? String(summary!.absent) : "—"}
            context={held ? `${summary!.on_leave} on approved leave` : "No attendance yet"}
            icon="alert"
            showSparkline={false}
          />
        )}
        {canViewResults && (
          <Kpi
            label="Latest result"
            value={latest ? `${Math.round(Number(latest.percentage))}%` : "—"}
            context={latest?.exam_name ?? "No published results"}
            icon="chart"
            showSparkline={false}
          />
        )}
        {canViewResults && (
          <Kpi
            label="Exams passed"
            value={results?.results.length ? `${passed} of ${results.results.length}` : "—"}
            context="Published results only"
            icon="file-text"
            showSparkline={false}
          />
        )}
      </div>

      {lowMonths.length > 0 && (
        <Notice tone="warning">
          Attendance was below {LOW_ATTENDANCE}% in{" "}
          {lowMonths.map((month) => month.label).join(", ")}.
        </Notice>
      )}

      <div className="app-two-col">
        {canViewAttendance && (
          <Panel title="Attendance by month" description="Share of sessions present">
            {months.length ? (
              <PercentBars title="Attendance by month" items={months} />
            ) : (
              <EmptyState
                title="No data yet"
                description="This fills in after a teacher submits a register."
              />
            )}
          </Panel>
        )}
        {canViewAttendance && (
          <Panel title="Where the days went" description="All submitted sessions">
            {share.length ? (
              <PercentBars title="Attendance split" items={share} />
            ) : (
              <EmptyState
                title="No data yet"
                description="Present, absent and leave appear here."
              />
            )}
          </Panel>
        )}
      </div>

      {canViewResults && (
        <Panel
          title="Marks across exams"
          description="Percentage in each published exam, oldest first"
        >
          {marks.length ? (
            <PercentBars title="Marks across exams" items={marks} />
          ) : (
            <EmptyState
              title="No data yet"
              description="Marks appear here after results are published."
            />
          )}
        </Panel>
      )}
    </>
  );
}
