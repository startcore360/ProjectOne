import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { Button, Panel } from "../../../design-system/components";
import type { DashboardSetupStep } from "../api/dashboardService";

const DISMISS_KEY = "edu360.setupGuide.dismissed";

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
          role="progressbar"
          aria-label="Setup progress"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={percent}
          style={{ height: "0.5rem", borderRadius: "var(--radius-sm)", background: "var(--color-bg-subtle)", overflow: "hidden", marginBottom: "var(--space-3)" }}
        >
          <div style={{ width: `${percent}%`, height: "100%", background: "var(--color-primary)" }} />
        </div>
        <ol style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: "var(--space-2)" }}>
          {steps.map((step) => {
            const isNext = next?.key === step.key;
            // Finished steps fold away behind "Show all steps"; the current step is always visible.
            if (!showAll && !isNext) return null;
            const collegeLabels: Record<string, string> = {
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
            const schoolLabels: Record<string, string> = {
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
            const label = (institutionType === "COLLEGE" ? collegeLabels : schoolLabels)[step.key] ?? step.label;
            return (
              <li
                key={step.key}
                style={{
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "space-between",
                  gap: "var(--space-3)",
                  flexWrap: "wrap",
                  padding: "var(--space-2) var(--space-3)",
                  border: `1px solid ${isNext ? "var(--color-primary)" : "var(--color-border-divider)"}`,
                  borderRadius: "var(--radius-sm)",
                  background: step.done ? "var(--color-bg-subtle)" : "var(--color-bg-surface)",
                }}
              >
                <div>
                  <strong style={{ textDecoration: step.done ? "line-through" : "none", color: step.done ? "var(--color-text-muted)" : "var(--color-text)" }}>
                    <span aria-hidden="true">{step.done ? "✓ " : "○ "}</span>
                    {label}
                  </strong>
                  <span style={{ marginLeft: "var(--space-2)", fontSize: "0.75rem", color: "var(--color-text-muted)" }}>{step.done ? "Done" : isNext ? "Next" : "To do"}</span>
                  <span className="sr-only">{step.done ? " (done)" : " (to do)"}</span>
                  {!step.done && (
                    <div style={{ fontSize: "0.8125rem", color: "var(--color-text-muted)" }}>{step.hint}</div>
                  )}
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
        <div style={{ marginTop: "var(--space-3)" }}>
          <Button type="button" size="sm" variant="secondary" onClick={() => setShowAll((value) => !value)} aria-expanded={showAll}>
            {showAll ? "Show only the next step" : "Show all steps"}
          </Button>
        </div>
      </div>
    </Panel>
  );
}

export default SetupGuideCard;
