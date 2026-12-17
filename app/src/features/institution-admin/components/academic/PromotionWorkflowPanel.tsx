import { useCallback, useEffect, useState } from "react";
import {
  Button,
  EmptyState,
  Notice,
  Panel,
  SelectField,
  TextField,
} from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  academicService,
  type PromotionPreview,
  type PromotionStudentDecision,
} from "../../api/academicService";

type Props = {
  tenantId: string;
  runId: string;
  institutionType: "SCHOOL" | "COLLEGE";
  initialStatus?: string;
};
const labelFor = (decision: PromotionStudentDecision["decision"], type: "SCHOOL" | "COLLEGE") => {
  if (decision === "PROMOTE")
    return type === "SCHOOL" ? "Promote to next class" : "Promote to next semester";
  if (decision === "DETAIN")
    return type === "SCHOOL" ? "Repeat the same class" : "Repeat the same semester";
  if (decision === "GRADUATE") return "Graduate · Alumni";
  return "Hold back · placement needs review";
};

export default function PromotionWorkflowPanel({
  tenantId,
  runId,
  institutionType,
  initialStatus = "DRAFT",
}: Props) {
  const [preview, setPreview] = useState<PromotionPreview | null>(null);
  const [status, setStatus] = useState(initialStatus);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [decisions, setDecisions] = useState<Record<string, string>>({});
  const [reasons, setReasons] = useState<Record<string, string>>({});

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    setMessage("");
    try {
      setPreview(await academicService.previewPromotionRun(tenantId, runId));
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setLoading(false);
    }
  }, [tenantId, runId]);
  useEffect(() => {
    void load();
  }, [load]);
  useEffect(() => {
    setStatus(initialStatus);
  }, [initialStatus]);

  const saveOverride = async (student: PromotionStudentDecision) => {
    const reason = (reasons[student.promotionRunItemId] ?? "").trim();
    if (!reason) {
      setError("Enter a reason before changing an individual student decision.");
      return;
    }
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await academicService.overridePromotionDecision(tenantId, runId, student.promotionRunItemId, {
        decision: (decisions[student.promotionRunItemId] ??
          student.decision) as PromotionStudentDecision["decision"],
        reason,
      });
      setMessage("The student's decision was updated and the reason was recorded.");
      await load();
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const apply = async () => {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const result = await academicService.applyPromotionRun(tenantId, runId);
      setStatus(result.status);
      await load();
      setMessage(
        result.message ?? "The promotion run was processed. Review the student outcomes below.",
      );
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const undo = async () => {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const result = await academicService.undoPromotionRun(tenantId, runId);
      setStatus(result.status);
      await load();
      setMessage(result.message ?? "The eligible student placements were restored.");
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const denied = /denied|forbidden|permission/i.test(error);
  return (
    <Panel title="Year-end promotion preview and results">
      {error &&
        (denied ? (
          <Notice tone="warning" title="Access denied">
            You cannot complete this action with your current permissions. Ask the institution
            administrator to review your active role and approval scope.
          </Notice>
        ) : (
          <Notice tone="danger">
            {error} Correct the issue and contact the institution administrator if it continues.
          </Notice>
        ))}
      {message && <Notice tone="success">{message}</Notice>}
      {preview && (
        <Notice tone="info">
          This student-by-student preview is saved for this run so approval and application use the
          same decisions. If results or promotion rules change, create a new run and review a new
          preview; contact the institution administrator if the saved results look incorrect.
        </Notice>
      )}
      {loading && <Notice tone="info">Loading results and matching next-year sections…</Notice>}
      {!loading && !preview && !error && (
        <EmptyState
          title="No preview available"
          description="Create a promotion run and load its preview. Contact the institution administrator if the run cannot be opened."
        />
      )}
      {preview && (
        <>
          <p>
            Review every section before applying the run. One student's processing error will not
            stop other students.
          </p>
          <div className="app-inline-actions" aria-label="Promotion totals">
            <strong>Promote: {preview.promotedCount}</strong>
            <strong>Repeat: {preview.detainedCount}</strong>
            <strong>Hold back: {preview.heldBackCount}</strong>
            <strong>Graduate: {preview.graduatingCount}</strong>
          </div>
          {preview.sections.length === 0 ? (
            <EmptyState
              title="No active enrollments found"
              description="There are no active student enrollments in the selected academic year."
            />
          ) : (
            preview.sections.map((section) => (
              <section key={section.sourceSectionId} className="app-section-block">
                <h3>{section.sectionName}</h3>
                <div
                  className="app-inline-actions"
                  aria-label={section.sectionName + " promotion totals"}
                >
                  <strong>Promote: {section.promotedCount}</strong>
                  <strong>Repeat: {section.detainedCount}</strong>
                  <strong>Hold back: {section.heldBackCount}</strong>
                  <strong>Graduate: {section.graduatingCount}</strong>
                </div>
                {section.students.length === 0 && (
                  <p>
                    No active students are enrolled in this section for the selected academic year.
                  </p>
                )}
                {section.students.map((student) => (
                  <article key={student.promotionRunItemId} className="app-list-row">
                    <div>
                      <strong>{student.studentName || "Student"}</strong>
                      <p>
                        {student.studentCode || "Admission number unavailable"} · Result{" "}
                        {student.resultPercentage == null
                          ? "Not available"
                          : String(student.resultPercentage) + "%"}
                      </p>
                      <p>
                        {labelFor(student.decision, institutionType)} · {student.reason}
                      </p>
                      {student.executionStatus !== "PENDING" && (
                        <p>
                          <strong>{student.executionStatus}</strong>
                          {student.executionMessage ? " · " + student.executionMessage : ""}
                        </p>
                      )}
                    </div>
                    {status === "DRAFT" && (
                      <div className="app-form-grid">
                        <SelectField
                          id={"promotion-decision-" + student.promotionRunItemId}
                          label="Individual decision"
                          value={decisions[student.promotionRunItemId] ?? student.decision}
                          onChange={(e) =>
                            setDecisions((v) => ({
                              ...v,
                              [student.promotionRunItemId]: e.target.value,
                            }))
                          }
                        >
                          <option value="PROMOTE">
                            Promote to next {institutionType === "SCHOOL" ? "class" : "semester"}
                          </option>
                          <option value="DETAIN">
                            Repeat same {institutionType === "SCHOOL" ? "class" : "semester"}
                          </option>
                          <option value="LEFT_OUT">Hold back for review</option>
                          <option value="GRADUATE">Graduate · Alumni</option>
                        </SelectField>
                        <TextField
                          id={"promotion-reason-" + student.promotionRunItemId}
                          label="Reason required for override"
                          value={reasons[student.promotionRunItemId] ?? ""}
                          onChange={(e) =>
                            setReasons((v) => ({
                              ...v,
                              [student.promotionRunItemId]: e.target.value,
                            }))
                          }
                        />
                        <Button
                          size="sm"
                          variant="secondary"
                          busy={busy}
                          onClick={() => void saveOverride(student)}
                        >
                          Save student decision
                        </Button>
                      </div>
                    )}
                  </article>
                ))}
              </section>
            ))
          )}
          <div className="app-inline-actions">
            <Button variant="secondary" onClick={() => void load()} busy={loading || busy}>
              Reload saved preview
            </Button>
            {status === "APPROVED" && (
              <Button onClick={() => void apply()} busy={busy}>
                Apply promotion run
              </Button>
            )}
            {(status === "EXECUTED" || status === "PARTIAL_EXECUTED") && (
              <Button variant="danger" onClick={() => void undo()} busy={busy}>
                Undo within seven days
              </Button>
            )}
          </div>
          {status === "APPROVED" && (
            <Notice tone="warning">
              Applying the run creates next-year enrollments. The approver must be different from
              the person who created the run.
            </Notice>
          )}
          {(status === "EXECUTED" || status === "PARTIAL_EXECUTED") && (
            <Notice tone="info">
              Undo is available for seven days only while no attendance, marks or invoice records
              exist in the new year.
            </Notice>
          )}
        </>
      )}
    </Panel>
  );
}
