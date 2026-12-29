import { useCallback, useEffect, useRef, useState } from "react";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  MetricCard,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
} from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";

type Figures = {
  students: number;
  absent: number;
  passPercent: number;
  average: number;
  highest: number;
  lowest: number;
  grades: { grade: string; students: number }[];
};

/** GET /api/tenants/{tenantId}/results/analysis: published results of one exam. */
export type ResultAnalysis = {
  exams: { examCycleId: string; examName: string }[];
  examCycleId: string | null;
  /** True when the figures cover only what this person teaches, or their department. */
  limited: boolean;
  classOptions: { sectionId: string; classLabel: string; published: boolean }[];
  summary: Figures | null;
  subjects: (Figures & { subjectId: string; subjectName: string })[];
  classes: (Figures & { sectionId: string; classLabel: string })[];
};

const percent = (value: number) => `${Number(value.toFixed(1))}%`;

function Bar({ value, label }: { value: number; label: string }) {
  return (
    <>
      <span>{percent(value)}</span>
      <progress className="progress progress--thin" value={value} max={100} aria-label={label} />
    </>
  );
}

function FiguresTable({
  kind,
  rows,
}: {
  kind: string;
  rows: (Figures & { key: string; name: string })[];
}) {
  return (
    <DataTable
      headers={[kind, "Students", "Pass", "Average", "Highest", "Lowest", "Absent", "Grades"]}
      ariaLabel={`Results by ${kind.toLowerCase()}`}
      pagination={false}
    >
      {rows.map((row) => (
        <tr key={row.key}>
          <td>{row.name}</td>
          <td>{row.students}</td>
          <td>
            <Bar value={row.passPercent} label={`${row.name} pass rate`} />
          </td>
          <td>
            <Bar value={row.average} label={`${row.name} average`} />
          </td>
          <td>{percent(row.highest)}</td>
          <td>{percent(row.lowest)}</td>
          <td>{row.absent}</td>
          <td>{row.grades.map((item) => `${item.grade}: ${item.students}`).join(", ") || "—"}</td>
        </tr>
      ))}
    </DataTable>
  );
}

export default function ResultsAnalysisPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const {
    institutions,
    loading: institutionsLoading,
    error: institutionsError,
    reload,
  } = useInstitutions(tenantId);
  const [chosenInstitution, setInstitutionId] = useState("");
  const institutionId =
    chosenInstitution || (institutions.length === 1 ? institutions[0].institutionId : "");
  const [examCycleId, setExamCycleId] = useState("");
  const [sectionId, setSectionId] = useState("");
  const [data, setData] = useState<ResultAnalysis | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<{ message: string; denied: boolean } | null>(null);
  const request = useRef(0);

  const load = useCallback(async () => {
    const version = ++request.current;
    setError(null);
    if (!tenantId || !institutionId) {
      setData(null);
      return;
    }
    setLoading(true);
    try {
      const response = await api.get<ResultAnalysis>(`/api/tenants/${tenantId}/results/analysis`, {
        params: {
          institutionId,
          examCycleId: examCycleId || undefined,
          sectionId: sectionId || undefined,
        },
      });
      if (version === request.current) setData(response.data);
    } catch (cause) {
      if (version !== request.current) return;
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setData(null);
      setError({ message: getApiErrorMessage(cause), denied: status === 403 });
    } finally {
      if (version === request.current) setLoading(false);
    }
  }, [tenantId, institutionId, examCycleId, sectionId]);

  useEffect(() => {
    void load();
  }, [load]);

  const chosenClass = data?.classOptions.find((item) => item.sectionId === sectionId);
  const summary = data?.summary;

  return (
    <div className="app-page">
      <PageHeader
        title="Results analysis"
        description="How each subject and class did in a published exam."
      />
      {institutionsError ? (
        <ErrorState
          title="Could not load this"
          message="The list of schools and colleges could not be loaded."
          action={
            <Button size="sm" variant="secondary" onClick={() => void reload()}>
              Try again
            </Button>
          }
        />
      ) : null}
      <Panel title="Choose what to see">
        <div className="app-filter-bar">
          {institutions.length > 1 && (
            <SelectField
              id="analysis-institution"
              label="School or college"
              value={institutionId}
              onChange={(event) => {
                setInstitutionId(event.target.value);
                setExamCycleId("");
                setSectionId("");
                setData(null);
              }}
            >
              <option value="">
                {institutionsLoading ? "Loading…" : "Choose a school or college"}
              </option>
              {institutions.map((item) => (
                <option key={item.institutionId} value={item.institutionId}>
                  {item.institutionName}
                </option>
              ))}
            </SelectField>
          )}
          <SelectField
            id="analysis-exam"
            label="Exam"
            value={examCycleId || data?.examCycleId || ""}
            disabled={!data || data.exams.length === 0}
            onChange={(event) => {
              setExamCycleId(event.target.value);
              setSectionId("");
            }}
          >
            {(!data || data.exams.length === 0) && <option value="">No published exam</option>}
            {data?.exams.map((exam) => (
              <option key={exam.examCycleId} value={exam.examCycleId}>
                {exam.examName}
              </option>
            ))}
          </SelectField>
          <SelectField
            id="analysis-class"
            label="Class"
            value={sectionId}
            disabled={!data || data.classOptions.length === 0}
            onChange={(event) => setSectionId(event.target.value)}
          >
            <option value="">All classes</option>
            {data?.classOptions.map((item) => (
              <option key={item.sectionId} value={item.sectionId}>
                {item.published ? item.classLabel : `${item.classLabel} (not published)`}
              </option>
            ))}
          </SelectField>
        </div>
      </Panel>

      {(loading || (institutionsLoading && !institutionId)) && <SkeletonCard />}
      {!loading && error && (
        <ErrorState
          title={error.denied ? "No access" : "Could not load this"}
          message={error.message}
          action={
            error.denied ? undefined : (
              <Button size="sm" variant="secondary" onClick={() => void load()}>
                Try again
              </Button>
            )
          }
        />
      )}
      {!institutionsLoading && !institutionsError && !institutionId && (
        <EmptyState
          title="Choose a school or college"
          description="The figures appear once you choose one."
        />
      )}
      {!loading && data && data.exams.length === 0 && (
        <EmptyState
          title="No published results yet"
          description="Figures appear here after exam results are published."
        />
      )}
      {!loading && data && data.exams.length > 0 && !summary && (
        <EmptyState
          title={
            chosenClass
              ? `No published results for ${chosenClass.classLabel} yet`
              : "No published results to show"
          }
          description={
            data.limited
              ? "Figures appear here after results are published for the classes and subjects you handle."
              : "Figures appear here after this exam's results are published."
          }
        />
      )}
      {!loading && data && summary && (
        <>
          {data.limited && (
            <p className="app-hint">
              These figures cover only the classes and subjects you handle.
            </p>
          )}
          <div className="app-stat-row">
            <MetricCard label="Students" icon="users" value={summary.students} />
            <MetricCard label="Passed" icon="check-circle" value={percent(summary.passPercent)} />
            <MetricCard label="Average" icon="chart" value={percent(summary.average)} />
            <MetricCard label="Highest" icon="star" value={percent(summary.highest)} />
            <MetricCard label="Lowest" icon="chart" value={percent(summary.lowest)} />
            <MetricCard label="Absent in a paper" icon="clock" value={summary.absent} />
          </div>
          <Panel title="By subject" description="An absent paper counts as 0 in the figures.">
            <FiguresTable
              kind="Subject"
              rows={data.subjects.map((row) => ({
                ...row,
                key: row.subjectId,
                name: row.subjectName,
              }))}
            />
          </Panel>
          <Panel
            title="By class"
            description="Each student's total across the subjects shown here."
          >
            <FiguresTable
              kind="Class"
              rows={data.classes.map((row) => ({
                ...row,
                key: row.sectionId,
                name: row.classLabel,
              }))}
            />
          </Panel>
        </>
      )}
    </div>
  );
}
