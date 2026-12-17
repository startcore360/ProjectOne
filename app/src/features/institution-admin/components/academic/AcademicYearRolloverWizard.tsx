import { useState } from "react";
import {
  Button,
  DateField,
  Notice,
  Panel,
  TextField,
  EmptyState,
} from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  academicYearRolloverService,
  type AcademicYearRolloverResult,
  type OpenAcademicYearRequest,
} from "../../api/academicYearRolloverService";

type Props = {
  tenantId: string;
  institutionId: string;
  fromSessionId: string;
  institutionType: "SCHOOL" | "COLLEGE";
  onOpened?: (sessionId: string) => void;
};
export default function AcademicYearRolloverWizard({
  tenantId,
  institutionId,
  fromSessionId,
  institutionType,
  onOpened,
}: Props) {
  const [sessionLabel, setSessionLabel] = useState("");
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [academicYear, setAcademicYear] = useState("");
  const [preview, setPreview] = useState<AcademicYearRolloverResult | null>(null);
  // FE-ROLLOVER-001: the exact inputs the preview was made for. Opening is allowed only while the form still matches them.
  const [previewKey, setPreviewKey] = useState("");
  const [result, setResult] = useState<AcademicYearRolloverResult | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const request = (): OpenAcademicYearRequest => ({
    institutionId,
    fromSessionId,
    sessionLabel: sessionLabel.trim(),
    startDate,
    endDate,
    academicYear: Number(academicYear),
  });
  const validate = () =>
    !!sessionLabel.trim() &&
    !!startDate &&
    !!endDate &&
    !!academicYear &&
    Number.isInteger(Number(academicYear)) &&
    Number(academicYear) >= 2000 &&
    Number(academicYear) <= 2200 &&
    endDate > startDate;
  const runPreview = async () => {
    if (!validate()) {
      setError("Enter a year label, valid academic year, and an end date after the start date.");
      return;
    }
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const key = JSON.stringify(request());
      setPreview(await academicYearRolloverService.preview(tenantId, request()));
      setPreviewKey(key);
      setResult(null);
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  const open = async () => {
    if (!preview || previewKey !== JSON.stringify(request())) {
      setError("Preview the next academic year again. The details changed after the last preview.");
      return;
    }
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const opened = await academicYearRolloverService.openNextYear(tenantId, request());
      setResult(opened);
      setMessage(opened.message);
      if (opened.academicSessionId) onOpened?.(opened.academicSessionId);
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  const denied = /denied|forbidden|permission/i.test(error);
  const counts = (values: Record<string, number>) =>
    Object.entries(values).map(([key, value]) => (
      <li key={key}>
        <span>
          {key
            .replace(/([A-Z])/g, " $1")
            .trim()
            .toLowerCase()
            .replace(/^./, (s) => s.toUpperCase())}
        </span>
        <strong>{value}</strong>
      </li>
    ));
  return (
    <Panel title="Open next academic year">
      <div className="app-panel__body">
        <p>
          Prepare the next{" "}
          {institutionType === "SCHOOL"
            ? "school year and class sections"
            : "college year and programme sections"}
          . Preview the copy before opening it. Fee structures are copied as drafts and are never
          published by this action.
        </p>
        {busy && (
          <Notice tone="info">
            Preparing the academic-year preview or copying eligible records…
          </Notice>
        )}
        {error &&
          (denied ? (
            <Notice tone="warning" title="Access denied">
              You cannot open an academic year with your current permissions. Ask the institution
              administrator to review your active role and calendar scope.
            </Notice>
          ) : (
            <Notice tone="danger">
              {error} Correct the year details or contact the institution administrator if it
              continues.
            </Notice>
          ))}
        {message && <Notice tone="success">{message}</Notice>}
        <div className="app-form-grid">
          <TextField
            id="rollover-label"
            label="Next academic year label"
            value={sessionLabel}
            onChange={(e) => setSessionLabel(e.target.value)}
            placeholder="e.g. 2027-28"
          />
          <TextField
            id="rollover-year"
            label="Academic year (start year)"
            type="number"
            value={academicYear}
            onChange={(e) => setAcademicYear(e.target.value)}
          />
          <DateField
            id="rollover-start"
            label="Next year starts"
            value={startDate}
            onChange={(e) => setStartDate(e.target.value)}
          />
          <DateField
            id="rollover-end"
            label="Next year ends"
            value={endDate}
            onChange={(e) => setEndDate(e.target.value)}
          />
        </div>
        <div className="app-inline-actions">
          <Button
            variant="secondary"
            onClick={() => void runPreview()}
            busy={busy}
            disabled={!institutionId || !fromSessionId}
          >
            Preview next year
          </Button>
          <Button
            onClick={() => void open()}
            busy={busy}
            disabled={!preview || previewKey !== JSON.stringify(request()) || !!result}
          >
            Open next academic year
          </Button>
        </div>
        {preview && (
          <section>
            <h3>Preview counts</h3>
            <ul className="app-rollover-counts">{counts(preview.copied)}</ul>
            <p>
              Existing target records will be skipped. Unpaid balances remain on the student's
              existing fee account; no duplicate receivable is created.
            </p>
          </section>
        )}
        {result && (
          <section>
            <h3>What was copied</h3>
            <ul className="app-rollover-counts">{counts(result.copied)}</ul>
            <h3>What was skipped</h3>
            {Object.keys(result.skipped).length ? (
              <ul className="app-rollover-counts">{counts(result.skipped)}</ul>
            ) : (
              <EmptyState
                title="Nothing was skipped"
                description="All eligible source items were copied."
              />
            )}
          </section>
        )}
      </div>
    </Panel>
  );
}
