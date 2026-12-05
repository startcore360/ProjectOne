import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { Button, Panel } from "../../../design-system/components";
import type { DashboardSetupStep } from "../api/dashboardService";
import "./SetupGuideCard.css";

const DISMISS_KEY = "edu360.setupGuide.dismissed";

const COLLEGE_LABELS: Record<string, string> = {
  program: "Program",
  semester: "Semester",
  classes: "Program and Semester",
  subjects: "Course",
  staff: "Faculty added",
  staff_category: "Staff category set",
  principal_approver: "Principal’s approver assigned",
  attendance_location: "Attendance location set",
  leave_policy: "Leave policy set",
  fees: "First fee structure",
  students: "Students added",
};

const SCHOOL_LABELS: Record<string, string> = {
  classes: "Class and Section",
  subjects: "Subject",
  staff: "Staff added",
  staff_category: "Staff category set",
  principal_approver: "Principal’s approver assigned",
  attendance_location: "Attendance location set",
  leave_policy: "Leave policy set",
  fees: "First fee structure",
  students: "Students added",
};

/**
 * "Get your school ready": the owner's first-day guide. Shows the one step to do now, with the
 * full list a click away. Steps tick from live data (the dashboard re-reads them each time it is
 * opened). When everything is done it says so once and can be dismissed.
 */
export function SetupGuideCard({ steps, institutionType = "SCHOOL", startExpanded = false }: { steps: DashboardSetupStep[]; institutionType?: "SCHOOL" | "COLLEGE"; startExpanded?: boolean }) {
  const navigate = useNavigate();
  const [showAll, setShowAll] = useState(startExpanded);
  const [dismissed, setDismissed] = useState(() => {
    try { return window.localStorage.getItem(DISMISS_KEY) === "1"; } catch { return false; }
  });
  const done = steps.filter((step) => step.done).length;
  if (steps.length === 0) return null;
  const allDone = done === steps.length;
  if (allDone && dismissed) return null;
  const next = steps.find((step) => !step.done);
  const percent = Math.round((done / steps.length) * 100);
  const labels = institutionType === "COLLEGE" ? COLLEGE_LABELS : SCHOOL_LABELS;

  if (allDone) {
    return (
      <Panel title={institutionType === "COLLEGE" ? "Your college is ready" : "Your school is ready"} description={`All ${steps.length} setup steps are done.`}>
        <div className="app-panel__body">
          <Button
            type="button"
            variant="secondary"
            onClick={() => {
              try { window.localStorage.setItem(DISMISS_KEY, "1"); } catch { /* ignore */ }
              setDismissed(true);
            }}
          >
            Dismiss
          </Button>
        </div>
      </Panel>
    );
  }

  return (
    <Panel
      title={institutionType === "COLLEGE" ? "Get your college ready" : "Get your school ready"}
      description={`${done} of ${steps.length} steps done. Do them in this order. Each step opens the right screen.`}
    >
      <div className="app-panel__body">
        <div
          className="setup-guide__progress"
          role="progressbar"
          aria-label="Setup progress"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={percent}
        >
          <div className="setup-guide__progress-fill" style={{ width: `${percent}%` }} />
        </div>
        <ol className="setup-guide__list">
          {steps.map((step) => {
            const isNext = next?.key === step.key;
            // Finished steps fold away behind "Show all steps"; the current step is always visible.
            if (!showAll && !isNext) return null;
            const label = labels[step.key] ?? step.label;
            const stepClass = ["setup-guide__step", isNext && "setup-guide__step--next", step.done && "setup-guide__step--done"].filter(Boolean).join(" ");
            return (
              <li key={step.key} className={stepClass}>
                <div>
                  <strong className={step.done ? "setup-guide__label--done" : undefined}>
                    <span aria-hidden="true">{step.done ? "✓ " : "○ "}</span>
                    {label}
                  </strong>
                  <span className="setup-guide__state">{step.done ? "Done" : isNext ? "Next" : "To do"}</span>
                  <span className="sr-only">{step.done ? " (done)" : " (to do)"}</span>
                  {!step.done && <div className="setup-guide__hint">{step.hint}</div>}
                </div>
                {!step.done && (
                  <Button type="button" size="sm" variant={isNext ? "primary" : "secondary"} onClick={() => navigate(step.path)}>
                    {isNext ? "Do this next" : "Open"}
                  </Button>
                )}
              </li>
            );
          })}
        </ol>
        <div className="setup-guide__toggle">
          <Button type="button" size="sm" variant="secondary" onClick={() => setShowAll((value) => !value)} aria-expanded={showAll}>
            {showAll ? "Show only the next step" : "Show all steps"}
          </Button>
        </div>
      </div>
    </Panel>
  );
}

export default SetupGuideCard;
