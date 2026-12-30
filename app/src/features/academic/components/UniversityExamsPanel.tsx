import { useCallback, useEffect, useState } from "react";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Panel,
  PermissionDeniedState,
  SkeletonTable,
  StatusBadge,
} from "../../../design-system/components";
import { feedback, useConfirm } from "../../../hooks";
import {
  getApiErrorMessage,
  getPermissionDenialDetails,
  type PermissionDenialDetails,
} from "../../../services/apiHelper";
import { formatDay } from "../../../utils/dateUtils";
import { examSetupApi, type UniversityExam, type UniversityExamOptions } from "../api/examSetupApi";
import { UniversityExamForm } from "./UniversityExamForm";

/** University exams: the Controller of Examinations plans one exam for many colleges. */
export function UniversityExamsPanel({
  tenantId,
  onChanged,
}: {
  tenantId: string;
  /** The cycles of the colleges changed too. */
  onChanged: () => void;
}) {
  const { confirm, dialog } = useConfirm();
  const [exams, setExams] = useState<UniversityExam[] | null>(null);
  const [options, setOptions] = useState<UniversityExamOptions | null>(null);
  const [loadError, setLoadError] = useState("");
  const [denied, setDenied] = useState<PermissionDenialDetails | null>(null);
  const [planning, setPlanning] = useState(false);
  const [deletingId, setDeletingId] = useState("");
  const [publishingId, setPublishingId] = useState("");

  const load = useCallback(
    () =>
      Promise.all([
        examSetupApi.listUniversityExams(tenantId),
        examSetupApi.universityOptions(tenantId),
      ])
        .then(([rows, choices]) => {
          setExams(rows);
          setOptions(choices);
          setLoadError("");
          setDenied(null);
        })
        .catch((cause: unknown) => {
          setDenied(getPermissionDenialDetails(cause));
          setLoadError(getApiErrorMessage(cause));
        }),
    [tenantId],
  );
  useEffect(() => {
    void load();
  }, [load]);

  async function remove(exam: UniversityExam) {
    const ok = await confirm({
      title: `Delete "${exam.name}"?`,
      message: `It is deleted for ${exam.colleges.length === 1 ? "1 college" : `all ${exam.colleges.length} colleges`}, with its papers. This cannot be undone.`,
      confirmLabel: "Delete university exam",
    });
    if (!ok) return;
    setDeletingId(exam.universityExamId);
    try {
      await examSetupApi.deleteUniversityExam(tenantId, exam.universityExamId);
      feedback.success(`"${exam.name}" was deleted.`);
      onChanged();
    } catch (cause) {
      feedback.error(getApiErrorMessage(cause));
    }
    await load();
    setDeletingId("");
  }

  async function publish(exam: UniversityExam) {
    const ok = await confirm({
      title: `Publish "${exam.name}"?`,
      message: `Students and parents of ${exam.colleges.length === 1 ? "1 college" : `${exam.colleges.length} colleges`} will see the exam dates. After publishing, the exam cannot be changed or deleted.`,
      confirmLabel: "Publish exam",
      confirmTone: "primary",
    });
    if (!ok) return;
    setPublishingId(exam.universityExamId);
    try {
      await examSetupApi.publishUniversityExam(tenantId, exam.universityExamId);
      feedback.success(`"${exam.name}" was published.`);
      onChanged();
    } catch (cause) {
      feedback.error(getApiErrorMessage(cause));
    }
    await load();
    setPublishingId("");
  }

  const ready = Boolean(options && options.colleges.length > 0 && options.courses.length > 0);

  return (
    <Panel
      title="University exams"
      description="Plan one exam for many colleges. Each college gets its own exam cycle with the same papers."
      action={
        ready && !denied ? (
          <Button type="button" size="sm" onClick={() => setPlanning(true)}>
            Plan a university exam
          </Button>
        ) : undefined
      }
    >
      {denied ? (
        <PermissionDeniedState details={denied} />
      ) : loadError ? (
        <ErrorState
          title="We could not load the university exams"
          message={loadError}
          action={
            <Button type="button" variant="secondary" onClick={() => void load()}>
              Try again
            </Button>
          }
        />
      ) : exams === null ? (
        <SkeletonTable rows={2} columns={5} />
      ) : exams.length === 0 ? (
        <EmptyState
          title="No university exams yet"
          icon="calendar"
          description={
            ready
              ? "Use Plan a university exam to make the first one."
              : "No college of the university has subjects in a semester yet."
          }
        />
      ) : (
        <DataTable
          headers={["Exam", "Dates", "Colleges", "Status", "Actions"]}
          ariaLabel="University exams"
        >
          {exams.map((exam) => (
            <tr key={exam.universityExamId}>
              <td>{exam.name}</td>
              <td>
                {formatDay(exam.startDate)} to {formatDay(exam.endDate)}
              </td>
              <td>
                {exam.colleges
                  .map(
                    (college) =>
                      `${college.institutionName} (${college.paperCount === 1 ? "1 paper" : `${college.paperCount} papers`})`,
                  )
                  .join(", ")}
              </td>
              <td>
                {[...new Set(exam.colleges.map((college) => college.status))].map((status) => (
                  <StatusBadge key={status} status={status} />
                ))}
              </td>
              <td>
                {exam.colleges.every((college) => college.status === "DRAFT") && (
                  <div className="app-inline-actions">
                    <Button
                      type="button"
                      size="sm"
                      variant="secondary"
                      aria-label={`Publish ${exam.name} for all colleges`}
                      busy={publishingId === exam.universityExamId}
                      disabled={Boolean(publishingId || deletingId)}
                      onClick={() => void publish(exam)}
                    >
                      Publish
                    </Button>
                    <Button
                      type="button"
                      size="sm"
                      variant="tertiary"
                      aria-label={`Delete ${exam.name} for all colleges`}
                      busy={deletingId === exam.universityExamId}
                      disabled={Boolean(publishingId || deletingId)}
                      onClick={() => void remove(exam)}
                    >
                      Delete
                    </Button>
                  </div>
                )}
              </td>
            </tr>
          ))}
        </DataTable>
      )}
      {dialog}
      {planning && options && (
        <UniversityExamForm
          tenantId={tenantId}
          options={options}
          onClose={() => setPlanning(false)}
          onSaved={(colleges) => {
            setPlanning(false);
            feedback.success(
              `The exam was created for ${colleges === 1 ? "1 college" : `${colleges} colleges`}.`,
            );
            void load();
            onChanged();
          }}
        />
      )}
    </Panel>
  );
}
