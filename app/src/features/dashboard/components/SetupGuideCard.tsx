import { useNavigate } from "react-router-dom";
import { Button, Panel } from "../../../design-system/components";
import type { DashboardSetupStep } from "../api/dashboardService";

/**
 * "Get your school ready": the owner's first-day guide. Shows the steps in the order a school is
 * really set up, ticks them from live data, and points at the first step still open. Hidden once
 * everything is done so it never nags.
 */
export function SetupGuideCard({ steps, institutionType = "SCHOOL" }: { steps: DashboardSetupStep[]; institutionType?: "SCHOOL" | "COLLEGE" }) {
  const navigate = useNavigate();
  const done = steps.filter((step) => step.done).length;
  if (steps.length === 0 || done === steps.length) return null;
  const next = steps.find((step) => !step.done);
  const percent = Math.round((done / steps.length) * 100);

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
      </div>
    </Panel>
  );
}

export default SetupGuideCard;
