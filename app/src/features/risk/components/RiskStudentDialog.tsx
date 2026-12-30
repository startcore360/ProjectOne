import { useEffect, useState, type FormEvent } from "react";
import {
  Badge,
  Button,
  CheckboxField,
  ErrorState,
  Form,
  Modal,
  Notice,
  SkeletonText,
  TextAreaField,
} from "../../../design-system/components";
import { useFeedback } from "../../../hooks";
import { getApiFieldErrors } from "../../../lib/apiErrors";
import { formatDateTime } from "../../../utils/dateUtils";
import { riskApi, type RiskRow, type RiskStudent } from "../api/riskApi";
import { STAFF_LEVEL, percentText, staffReason } from "../riskText";

/** Why one student is at risk, and the remarks of the teachers. */
export function RiskStudentDialog({
  tenantId,
  institutionId,
  row,
  onClose,
  onChanged,
}: {
  tenantId: string;
  institutionId: string;
  row: RiskRow;
  onClose: () => void;
  onChanged: () => void;
}) {
  const toast = useFeedback();
  const [student, setStudent] = useState<RiskStudent | null>(null);
  const [loadError, setLoadError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [remark, setRemark] = useState("");
  const [share, setShare] = useState(false);
  const [fieldError, setFieldError] = useState("");
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let active = true;
    riskApi
      .student(tenantId, institutionId, row.enrollmentId)
      .then((data) => active && setStudent(data))
      .catch((error: unknown) => active && setLoadError(toast.message(error)));
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, row.enrollmentId, attempt, toast]);

  async function save(event: FormEvent) {
    event.preventDefault();
    setFormError("");
    if (!remark.trim()) {
      setFieldError("Write a remark.");
      return;
    }
    setFieldError("");
    setBusy(true);
    try {
      setStudent(
        await riskApi.addRemark(tenantId, institutionId, row.enrollmentId, { remark: remark.trim(), shareWithFamily: share }),
      );
      setRemark("");
      setShare(false);
      toast.success(share ? "Remark added and shared with the family." : "Remark added.");
      onChanged();
    } catch (error) {
      const problem = getApiFieldErrors(error).remark;
      if (problem) setFieldError(problem);
      else setFormError(toast.formError(error, "The remark could not be saved."));
    } finally {
      setBusy(false);
    }
  }

  const facts = student ?? row;
  const level = STAFF_LEVEL[facts.level ?? "NORMAL"];
  return (
    <Modal
      isOpen
      size="lg"
      onClose={busy ? () => undefined : onClose}
      title={row.studentName}
      description={`${row.className} · ${row.studentCode}`}
      closeOnBackdrop={!remark}
      footer={
        <Button variant="secondary" onClick={onClose} disabled={busy}>
          Close
        </Button>
      }
    >
      <div className="app-stack">
        <section aria-label="Reasons" className="app-stack--sm">
          <p>
            <Badge tone={level.tone}>{level.label}</Badge> Attendance: {percentText(facts.attendancePercent)}
          </p>
          {facts.reasons.length > 0 ? (
            <ul className="risk-reasons">
              {facts.reasons.map((reason) => (
                <li key={reason}>{staffReason(reason, facts)}</li>
              ))}
            </ul>
          ) : (
            <p className="app-hint">This student is on track.</p>
          )}
        </section>

        {loadError ? (
          <ErrorState
            title="Remarks could not be loaded"
            message={loadError}
            action={
              <Button
                variant="secondary"
                onClick={() => {
                  setLoadError("");
                  setAttempt((value) => value + 1);
                }}
              >
                Try again
              </Button>
            }
          />
        ) : !student ? (
          <div role="status" aria-busy="true">
            <span className="sr-only">Loading remarks</span>
            <SkeletonText lines={3} />
          </div>
        ) : (
          <>
            {student.canAddRemark && (
              <Form onSubmit={save} className="app-form risk-remark-form" noValidate>
                {formError && (
                  <Notice tone="danger" inline>
                    {formError}
                  </Notice>
                )}
                <TextAreaField
                  id="risk-remark"
                  label="New remark"
                  hint="A remark cannot be changed or removed after you save it."
                  required
                  maxLength={1000}
                  rows={3}
                  value={remark}
                  error={fieldError}
                  onChange={(event) => setRemark(event.target.value)}
                />
                <CheckboxField
                  id="risk-remark-share"
                  label="Share with family"
                  hint="When ticked, the parents can read this remark. A college student can read it too."
                  checked={share}
                  onChange={(event) => setShare(event.target.checked)}
                />
                <div>
                  <Button type="submit" busy={busy} disabled={busy}>
                    Add remark
                  </Button>
                </div>
              </Form>
            )}
            <section aria-label="Remarks" className="app-stack--sm">
              <h3 className="risk-remarks-title">Remarks</h3>
              {student.remarks.length === 0 ? (
                <p className="app-hint">No remarks yet.</p>
              ) : (
                <ul className="risk-remarks">
                  {student.remarks.map((item) => (
                    <li key={item.id}>
                      <p>{item.remark}</p>
                      <small>
                        {item.author ?? "A teacher"}, {formatDateTime(item.createdAt)}
                      </small>
                      <Badge tone={item.sharedWithFamily ? "info" : "neutral"}>
                        {item.sharedWithFamily ? "Shared with family" : "Staff only"}
                      </Badge>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </>
        )}
      </div>
    </Modal>
  );
}
