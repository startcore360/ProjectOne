import type { ReactNode } from "react";
import { Icon } from "../../components/ui/Icon";

export type SetupStepStatus = "done" | "next" | "waiting";

export interface SetupChecklistStep {
  id: string;
  title: string;
  /** One plain sentence: what this step is for. */
  description: string;
  status: SetupStepStatus;
  /** A short count, for example "10 classes, 40 sections". */
  detail?: string;
  /** The button for this step, usually a link styled as a button. */
  action?: ReactNode;
}

export interface SetupChecklistProps {
  steps: readonly SetupChecklistStep[];
  ariaLabel: string;
}

const STATUS_TEXT: Record<SetupStepStatus, string> = {
  done: "Done",
  next: "Next",
  waiting: "Later",
};

/**
 * A short ordered list of setup steps with an overall progress bar. It only shows state; every step still
 * opens its own screen, so nobody is ever locked out of a step.
 */
export function SetupChecklist({ steps, ariaLabel }: SetupChecklistProps) {
  const doneCount = steps.filter((step) => step.status === "done").length;
  const percent = steps.length ? Math.round((doneCount / steps.length) * 100) : 0;
  return (
    <section className="eds-setup" aria-label={ariaLabel}>
      <div className="eds-setup__summary">
        <strong>
          {doneCount} of {steps.length} steps done
        </strong>
        <div
          className="eds-setup__bar"
          role="progressbar"
          aria-label="Setup progress"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={percent}
        >
          <span style={{ width: `${percent}%` }} />
        </div>
      </div>
      <ol className="eds-setup__list">
        {steps.map((step, index) => (
          <li key={step.id} className="eds-setup__step" data-status={step.status}>
            <span className="eds-setup__mark" aria-hidden="true">
              {step.status === "done" ? <Icon name="check-circle" size={20} /> : index + 1}
            </span>
            <div className="eds-setup__text">
              <h3>
                {step.title}
                <span className="eds-setup__badge">{STATUS_TEXT[step.status]}</span>
              </h3>
              <p>{step.description}</p>
              {step.detail && <p className="eds-setup__detail">{step.detail}</p>}
            </div>
            {step.action && <div className="eds-setup__action">{step.action}</div>}
          </li>
        ))}
      </ol>
    </section>
  );
}
