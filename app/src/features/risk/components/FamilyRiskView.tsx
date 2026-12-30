import { useEffect, useState } from "react";
import { Badge, Button, EmptyState, ErrorState, Panel, SkeletonText } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { formatDay } from "../../../utils/dateUtils";
import { riskApi, type FamilyRisk } from "../api/riskApi";
import { FAMILY_LEVEL, familyReason, percentText } from "../riskText";
import "../risk.css";

/**
 * Progress and support: how a college student, or a parent's child, is doing, and what teachers shared. The words are
 * kind on purpose and nothing is coloured as an alarm (D10, student home).
 */
export function FamilyRiskView({ endpoint, teacherLabel }: { endpoint: string; teacherLabel: string }) {
  const [attempt, setAttempt] = useState(0);
  const key = `${endpoint}#${attempt}`;
  const [state, setState] = useState<{ key: string; data?: FamilyRisk; error?: string; retry?: boolean } | null>(null);

  useEffect(() => {
    let active = true;
    riskApi
      .family(endpoint)
      .then((data) => active && setState({ key, data }))
      .catch((error: unknown) => {
        if (!active) return;
        const denied = (error as { response?: { status?: number } })?.response?.status === 403;
        setState({
          key,
          retry: !denied,
          error: denied ? `This page is not available for your account. Ask the ${teacherLabel}.` : getApiErrorMessage(error),
        });
      });
    return () => {
      active = false;
    };
  }, [endpoint, key, teacherLabel]);

  const current = state?.key === key ? state : null;
  if (!current) {
    return (
      <Panel title="Progress and support">
        <div className="risk-panel-body" role="status" aria-busy="true">
          <span className="sr-only">Loading progress</span>
          <SkeletonText lines={4} />
        </div>
      </Panel>
    );
  }
  if (!current.data) {
    return (
      <ErrorState
        title="Progress could not be shown"
        message={current.error ?? ""}
        action={
          current.retry ? (
            <Button variant="secondary" onClick={() => setAttempt((value) => value + 1)}>
              Try again
            </Button>
          ) : undefined
        }
      />
    );
  }

  const data = current.data;
  const level = FAMILY_LEVEL[data.level ?? "NORMAL"];
  // Good attendance with another reason is not "on track", so the headline looks at all reasons.
  const headline =
    data.reasons.length === 0
      ? { label: "On track", tone: "success" as const }
      : data.level === "NORMAL" || !data.level
        ? { label: "Needs attention", tone: "info" as const }
        : level;
  return (
    <>
      <Panel title="How things are going">
        <div className="risk-panel-body app-stack--sm">
          {!data.ready ? (
            <p>There is nothing to show yet. Please look again after a few school days.</p>
          ) : (
            <>
              <p>
                <Badge tone={headline.tone}>{headline.label}</Badge> Attendance: {percentText(data.attendancePercent)}
              </p>
              {data.reasons.length === 0 ? (
                <p>All looks well. Keep it up.</p>
              ) : (
                <>
                  <ul className="risk-reasons">
                    {data.reasons.map((reason) => (
                      <li key={reason}>{familyReason(reason, data)}</li>
                    ))}
                  </ul>
                  <p>This can get better. Talk to {teacherLabel === "Faculty" ? "your teachers" : `the ${teacherLabel}`} if you need help.</p>
                </>
              )}
            </>
          )}
        </div>
      </Panel>
      <Panel title="Notes from teachers" description="Notes that teachers chose to share with you.">
        <div className="risk-panel-body">
          {data.remarks.length === 0 ? (
            <EmptyState icon="book" title="No notes yet" description="Notes will show here when a teacher shares one." />
          ) : (
            <ul className="risk-remarks">
              {data.remarks.map((item) => (
                <li key={item.id}>
                  <p>{item.remark}</p>
                  <small>
                    {item.author ?? "A teacher"}, {formatDay(item.createdAt)}
                  </small>
                </li>
              ))}
            </ul>
          )}
        </div>
      </Panel>
    </>
  );
}
