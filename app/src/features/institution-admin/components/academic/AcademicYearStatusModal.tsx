import { useState } from "react";
import { FormModal, TextAreaField } from "../../../../design-system/components";
import { getApiErrorMessage, getApiFieldErrors } from "../../../../services/apiHelper";
import { institutionService, type AcademicSessionItem } from "../../api/institutionService";

import { YEAR_ACTION_LABEL, yearStatusAction } from "./academicYearStatus";

/**
 * Confirms starting, closing or reopening an academic year. Starting or reopening makes the year Active
 * and current, and closes any other Active year of the same school (named here, so nothing is closed by
 * surprise). Reopening needs a reason, which is recorded. The server applies the same rules.
 */
export function AcademicYearStatusModal({
  tenantId,
  year,
  allYears,
  onClose,
  onChanged,
}: {
  tenantId: string;
  year: AcademicSessionItem | null;
  allYears: AcademicSessionItem[];
  onClose: () => void;
  onChanged: (message: string) => void;
}) {
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | undefined>();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  // Clear the form each time it opens for a (different) year.
  const [seenYearId, setSeenYearId] = useState<string | null>(null);
  const yearId = year?.academicSessionId ?? null;
  if (yearId !== seenYearId) {
    setSeenYearId(yearId);
    setReason("");
    setReasonError(undefined);
    setError(null);
  }

  if (!year) return null;
  const action = yearStatusAction(year.status);
  const becomesActive = action !== "close";
  const otherActive = becomesActive
    ? allYears.filter(
        (item) =>
          item.academicSessionId !== year.academicSessionId &&
          item.status === "ACTIVE" &&
          (item.institutionId ?? null) === (year.institutionId ?? null),
      )
    : [];

  const description =
    action === "start"
      ? `${year.sessionLabel} becomes the active and current year.`
      : action === "close"
        ? `${year.sessionLabel} is closed. It stays visible for records and reports.`
        : `${year.sessionLabel} becomes active and current again.`;

  const submit = async () => {
    setError(null);
    if (action === "reopen") {
      const trimmed = reason.trim();
      if (trimmed.length < 5 || trimmed.length > 500) {
        setReasonError("Give a reason of 5 to 500 characters for reopening this year.");
        return;
      }
    }
    setBusy(true);
    try {
      await institutionService.changeAcademicSessionStatus(
        tenantId,
        year.academicSessionId,
        becomesActive ? "ACTIVE" : "CLOSED",
        action === "reopen" ? reason : undefined,
      );
      onChanged(
        action === "close"
          ? `${year.sessionLabel} is closed.`
          : `${year.sessionLabel} is now the active year${otherActive.length ? `; ${otherActive.map((item) => item.sessionLabel).join(", ")} closed` : ""}.`,
      );
    } catch (cause) {
      const fieldErrors = getApiFieldErrors(cause);
      if (fieldErrors.reason) setReasonError(fieldErrors.reason);
      else setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  };

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title={`${YEAR_ACTION_LABEL[action]}: ${year.sessionLabel}`}
      description={description}
      onSubmit={submit}
      submitLabel={YEAR_ACTION_LABEL[action]}
      submitTone={action === "close" ? "danger" : "primary"}
      busy={busy}
      error={error}
    >
      {otherActive.length > 0 && (
        <p className="app-field-hint" role="note">
          {otherActive.map((item) => item.sessionLabel).join(", ")} {otherActive.length === 1 ? "is" : "are"} active
          now and will be closed, because a school has one active year at a time.
        </p>
      )}
      {action === "close" && (
        <p className="app-field-hint" role="note">
          Close a year only when its attendance, exams and fees are finished. You can reopen it later with a reason.
        </p>
      )}
      {action === "reopen" && (
        <TextAreaField
          id="year-reopen-reason"
          label="Why reopen this year?"
          required
          minLength={5}
          maxLength={500}
          value={reason}
          onChange={(event) => {
            setReason(event.target.value);
            setReasonError(undefined);
          }}
          error={reasonError}
          hint="Recorded in the audit log, for example: marks were entered late."
        />
      )}
    </FormModal>
  );
}
