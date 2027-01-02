import { useEffect, useState } from "react";
import {
  Button,
  EmptyState,
  Notice,
  Panel,
  SelectField,
  PageHeader,
  SkeletonCard,
  SkeletonText,
} from "../../../design-system/components";
import { useConfirm, useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { institutionService, type AcademicSessionItem } from "../api/institutionService";
import { academicService, type PromotionRunItem } from "../api/academicService";
import AcademicYearRolloverWizard from "../components/academic/AcademicYearRolloverWizard";
import PromotionWorkflowPanel from "../components/academic/PromotionWorkflowPanel";

export default function YearEndOperationsPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const {
    institutions,
    loading: institutionsLoading,
    error: institutionsError,
  } = useInstitutions(tenantId);
  const [pickedInstitutionId, setInstitutionId] = useState("");
  // Only one institution: use it so the user does not have to pick it.
  const institutionId =
    pickedInstitutionId || (institutions.length === 1 ? institutions[0].institutionId : "");
  const { confirm, dialog: confirmDialog } = useConfirm();
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [fromSessionId, setFromSessionId] = useState("");
  const [toSessionId, setToSessionId] = useState("");
  const [run, setRun] = useState<PromotionRunItem | null>(null);
  const [runs, setRuns] = useState<PromotionRunItem[]>([]);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(false);
  const [actionError, setError] = useState("");
  const error = actionError || (institutionsError ? getApiErrorMessage(institutionsError) : "");
  const [message, setMessage] = useState("");
  const institution = institutions.find((x) => x.institutionId === institutionId);
  const denied = /denied|forbidden|permission/i.test(error);
  useEffect(() => {
    if (!tenantId || !institutionId) {
      setSessions([]);
      setFromSessionId("");
      setToSessionId("");
      return;
    }
    let active = true;
    setLoading(true);
    institutionService
      .listAcademicSessions(tenantId, institutionId)
      .then((items) => {
        if (active) setSessions(items.filter((x) => x.status !== "ARCHIVED"));
      })
      .catch((e) => {
        if (active) setError(getApiErrorMessage(e));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);
  useEffect(() => {
    if (!tenantId || !institutionId) {
      setRuns([]);
      return;
    }
    let active = true;
    academicService
      .listPromotionRuns(tenantId, institutionId)
      .then((items) => {
        if (active) setRuns(items);
      })
      .catch((e) => {
        if (active) setError(getApiErrorMessage(e));
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);
  const createRun = async () => {
    if (!tenantId || !institutionId || !fromSessionId || !toSessionId) {
      setError("Choose the institution and both academic years before creating a promotion run.");
      return;
    }
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const created = await academicService.createPromotionRun(tenantId, {
        institutionId,
        fromSessionId,
        toSessionId,
      });
      setRun(created);
      setRuns((current) => [
        created,
        ...current.filter((x) => x.promotionRunId !== created.promotionRunId),
      ]);
      setMessage(
        "Promotion run created. Review the student-by-student preview before submitting it for approval.",
      );
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  const submit = async () => {
    if (!tenantId || !run) return;
    setBusy(true);
    setError("");
    try {
      const updated = await academicService.submitPromotionRun(tenantId, run.promotionRunId);
      setRun(updated);
      setRuns((current) =>
        current.map((x) => (x.promotionRunId === updated.promotionRunId ? updated : x)),
      );
      setMessage(
        "The preview was submitted for approval. A different authorised person must approve it.",
      );
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  const approve = async () => {
    if (!tenantId || !run) return;
    const ok = await confirm({
      title: "Approve this promotion run?",
      message:
        "Students are placed in the next academic year as shown in the preview. You can undo within seven days only if no new-year records exist.",
      confirmLabel: "Approve promotion",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    try {
      const updated = await academicService.decidePromotionRun(tenantId, run.promotionRunId, {
        decision: "APPROVED",
      });
      setRun(updated);
      setRuns((current) =>
        current.map((x) => (x.promotionRunId === updated.promotionRunId ? updated : x)),
      );
      setMessage("The promotion run was approved. The requester cannot approve their own run.");
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="app-page">
      <PageHeader
        title="Year-end promotion"
        description="Open the next academic year, preview each student's outcome, obtain independent approval, apply placements, and undo within seven days when no new-year records exist."
      />
      {institutionsLoading && (
        <div role="status" aria-label="Loading institutions">
          <SkeletonCard>
            <SkeletonText lines={3} />
          </SkeletonCard>
        </div>
      )}
      {error &&
        (denied ? (
          <Notice tone="warning" title="Access denied">
            Your current role cannot perform this year-end action. Contact the institution
            administrator to review promotion and calendar permissions.
          </Notice>
        ) : (
          <Notice tone="danger">
            {error} Correct the institution or academic-year selection and contact the institution
            administrator if the issue continues.
          </Notice>
        ))}
      {message && <Notice tone="success">{message}</Notice>}
      <Panel title="Select institution and academic year">
        <SelectField
          autoSingle
          id="year-end-institution"
          label="Institution"
          value={institutionId}
          onChange={(e) => {
            setInstitutionId(e.target.value);
            setRun(null);
            setRuns([]);
            setFromSessionId("");
            setToSessionId("");
          }}
        >
          <option value="">Choose an institution</option>
          {institutions.map((i) => (
            <option key={i.institutionId} value={i.institutionId}>
              {i.institutionName} ({i.institutionType === "SCHOOL" ? "School" : "College"})
            </option>
          ))}
        </SelectField>
        <SelectField
          id="year-end-from"
          label="Current academic year"
          value={fromSessionId}
          onChange={(e) => {
            setFromSessionId(e.target.value);
            setRun(null);
          }}
          disabled={!institutionId || loading}
        >
          <option value="">Choose current academic year</option>
          {sessions.map((s) => (
            <option key={s.academicSessionId} value={s.academicSessionId}>
              {s.sessionLabel}
            </option>
          ))}
        </SelectField>
        <SelectField
          id="year-end-to"
          label="Next academic year"
          value={toSessionId}
          onChange={(e) => {
            setToSessionId(e.target.value);
            setRun(null);
          }}
          disabled={!institutionId || loading}
        >
          <option value="">Choose next academic year</option>
          {sessions
            .filter((s) => s.academicSessionId !== fromSessionId)
            .map((s) => (
              <option key={s.academicSessionId} value={s.academicSessionId}>
                {s.sessionLabel}
              </option>
            ))}
        </SelectField>
        <SelectField
          id="year-end-existing-run"
          label="Existing promotion run (optional)"
          value={run?.promotionRunId ?? ""}
          onChange={(e) => {
            const selected = runs.find((x) => x.promotionRunId === e.target.value) ?? null;
            setRun(selected);
            if (selected) {
              setFromSessionId(selected.fromSessionId);
              setToSessionId(selected.toSessionId);
            }
          }}
          disabled={!institutionId || runs.length === 0}
        >
          <option value="">Start a new promotion run</option>
          {runs.map((x) => (
            <option key={x.promotionRunId} value={x.promotionRunId}>
              {sessions.find((s) => s.academicSessionId === x.fromSessionId)?.sessionLabel ??
                "Previous year"}{" "}
              →{" "}
              {sessions.find((s) => s.academicSessionId === x.toSessionId)?.sessionLabel ??
                "Next year"}{" "}
              · {x.status}
            </option>
          ))}
        </SelectField>
        <p>
          Open the next year first if its sections and structures have not been created. The
          rollover copies existing structures as drafts and skips existing records.
        </p>
      </Panel>
      {institution && fromSessionId && (
        <AcademicYearRolloverWizard
          tenantId={tenantId ?? ""}
          institutionId={institutionId}
          fromSessionId={fromSessionId}
          institutionType={institution.institutionType}
          onOpened={(id) => {
            setToSessionId(id);
            if (tenantId && institutionId)
              institutionService
                .listAcademicSessions(tenantId, institutionId)
                .then(setSessions)
                .catch((e) => setError(getApiErrorMessage(e)));
          }}
        />
      )}
      {institution && fromSessionId && toSessionId && !run && (
        <Panel title="Start promotion preview">
          <p>
            Preview outcomes for the selected{" "}
            {institution.institutionType === "SCHOOL" ? "school classes" : "college programmes"}{" "}
            before submitting for approval.
          </p>
          <Button onClick={() => void createRun()} busy={busy}>
            Create promotion preview
          </Button>
        </Panel>
      )}
      {run && (
        <Panel title="Promotion approval">
          <p>Run status: {run.status}. The person who requests the run cannot approve it.</p>
          <div className="app-inline-actions">
            {run.status === "DRAFT" && (
              <Button onClick={() => void submit()} busy={busy}>
                Submit for approval
              </Button>
            )}
            {(run.status === "PENDING_APPROVAL" || run.status === "SUBMITTED") && (
              <Button onClick={() => void approve()} busy={busy}>
                Approve promotion run
              </Button>
            )}
          </div>
          <PromotionWorkflowPanel
            tenantId={tenantId ?? ""}
            runId={run.promotionRunId}
            institutionType={institution?.institutionType ?? "SCHOOL"}
            initialStatus={run.status}
          />
        </Panel>
      )}
      {!institutionsLoading && institutions.length === 0 && (
        <EmptyState
          title="No institutions available"
          description="No active school or college is available in your account. Ask the tenant administrator to activate an institution or grant you access."
        />
      )}
      {institution && !loading && sessions.length === 0 && (
        <EmptyState
          title="No academic years found"
          description="This institution has no available academic years. Ask the institution administrator to configure the current academic year before opening the next one."
        />
      )}
      {!institution && institutions.length > 0 && (
        <EmptyState
          title="Choose an institution"
          description="Select a school or college to open the next academic year and manage year-end student placements."
        />
      )}
      {confirmDialog}
    </div>
  );
}
