import { useState } from "react";
import { Button, ConfirmDialog, Notice } from "../../../design-system/components";

/** One period inside a problem, with what the user may do to it (the server checks again). */
export type ProblemPeriod = {
  slotId: string;
  label: string;
  sectionId?: string | null;
  dayOfWeek: number;
  periodNo: number;
  status: string;
  fromMadeTimetable: boolean;
  canMove: boolean;
  canRemove: boolean;
  canReturnToDraft: boolean;
};

export type TimetableProblem = {
  kind: "CLASS_CLASH" | "TEACHER_CLASH" | "ROOM_CLASH" | "PUBLISHED_ALONE" | "UNPLACED" | string;
  message: string;
  periods: ProblemPeriod[];
};

type Props = {
  problems: TimetableProblem[];
  loading: boolean;
  error: string;
  busy: boolean;
  canBuild: boolean;
  onShow: (slotId: string) => void;
  onRemove: (slotId: string) => Promise<void> | void;
  onReturnToDraft: (slotId: string) => Promise<void> | void;
  onOpenMake: () => void;
  onRetry: () => void;
};

/**
 * "Problems to fix": every problem in the timetable in plain words, each with a button that fixes it or takes the
 * user to where it is fixed. Nothing is changed without the user pressing a button, and removing asks first.
 */
export function TimetableProblems({
  problems,
  loading,
  error,
  busy,
  canBuild,
  onShow,
  onRemove,
  onReturnToDraft,
  onOpenMake,
  onRetry,
}: Props) {
  const [removing, setRemoving] = useState<ProblemPeriod | null>(null);

  if (loading && problems.length === 0) return null;
  if (error) {
    return (
      <Notice tone="danger" inline>
        Could not check the timetable for problems. {error}
        <span className="timetable-fix-actions">
          <Button size="sm" variant="secondary" onClick={onRetry}>
            Try again
          </Button>
        </span>
      </Notice>
    );
  }
  if (problems.length === 0) {
    return (
      <Notice tone="success" inline>
        No problems found: every class, teacher and room has one lesson at a time.
      </Notice>
    );
  }
  return (
    <section className="timetable-problems" aria-labelledby="timetable-problems-title">
      <h3 id="timetable-problems-title" className="timetable-problems__title">
        Problems to fix ({problems.length})
      </h3>
      <ul className="timetable-problems__list">
        {problems.map((problem, index) => (
          <li key={problem.kind + index} className="timetable-problems__item">
            <p className="timetable-problems__message">{problem.message}</p>
            <span className="timetable-fix-actions">
              {problem.periods.map((period) => (
                <Button
                  key={"show-" + period.slotId}
                  size="sm"
                  variant="secondary"
                  onClick={() => onShow(period.slotId)}
                >
                  {"Show " + period.label}
                </Button>
              ))}
              {canBuild &&
                problem.periods
                  .filter((period) => period.canRemove)
                  .map((period) => (
                    <Button
                      key={"remove-" + period.slotId}
                      size="sm"
                      variant="secondary"
                      disabled={busy}
                      onClick={() => setRemoving(period)}
                    >
                      {"Remove " + period.label}
                    </Button>
                  ))}
              {canBuild &&
                problem.periods
                  .filter((period) => period.canReturnToDraft)
                  .map((period) => (
                    <Button
                      key={"back-" + period.slotId}
                      size="sm"
                      disabled={busy}
                      onClick={() => void onReturnToDraft(period.slotId)}
                    >
                      Put back into the draft
                    </Button>
                  ))}
              {canBuild &&
                (problem.kind === "UNPLACED" ||
                  (problem.kind === "PUBLISHED_ALONE" &&
                    !problem.periods.some((period) => period.canReturnToDraft))) && (
                  <Button size="sm" variant="secondary" onClick={onOpenMake}>
                    Go to Make timetable
                  </Button>
                )}
            </span>
          </li>
        ))}
      </ul>
      <ConfirmDialog
        isOpen={removing !== null}
        onClose={() => setRemoving(null)}
        onConfirm={() => {
          const period = removing;
          setRemoving(null);
          if (period) void onRemove(period.slotId);
        }}
        title="Remove this period?"
        kicker="TIMETABLE"
        message={
          removing
            ? removing.label +
              " is removed from the draft. You can add it again later with Add a period."
            : ""
        }
        confirmLabel="Remove period"
        busy={busy}
      />
    </section>
  );
}

export default TimetableProblems;
