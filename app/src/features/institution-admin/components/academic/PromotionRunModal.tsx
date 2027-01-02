import { useEffect, useState } from "react";
import { FormModal, Notice, SelectField } from "../../../../design-system/components";
import { useInstitutions } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { InstitutionPicker } from "../InstitutionPicker";
import { institutionService, type AcademicSessionItem } from "../../api/institutionService";
import { formatDay } from "../../lib/formatDate";
import { useLoadStatus, useResetOnChange } from "../../../../lib/useLoadStatus";

export interface PromotionRunModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (data: {
    institutionId: string;
    fromSessionId: string;
    toSessionId: string;
  }) => Promise<void>;
  saving: boolean;
}

const sessionLabel = (item: AcademicSessionItem) =>
  `${item.sessionLabel} (${formatDay(item.startDate)} – ${formatDay(item.endDate)})`;

export function PromotionRunModal({
  tenantId,
  isOpen,
  onClose,
  onSubmit,
  saving,
}: PromotionRunModalProps) {
  const {
    institutions,
    loading: institutionsLoading,
    error: institutionsError,
  } = useInstitutions(tenantId, { enabled: isOpen });
  const [pickedInstitutionId, setInstitutionId] = useState("");
  const institutionId = pickedInstitutionId || institutions[0]?.institutionId || "";
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [fromSessionId, setFromSessionId] = useState("");
  const [toSessionId, setToSessionId] = useState("");
  const lookupKey = isOpen && institutionId ? `${tenantId}|${institutionId}` : null;
  const { loading: sessionsLoading, error: lookupError, finish: finishLookup } = useLoadStatus(lookupKey);
  // Opening the form or choosing another institution starts the session choice again.
  useResetOnChange(lookupKey, () => {
    setFromSessionId("");
    setToSessionId("");
  });
  const [modalError, setModalError] = useState("");
  const loading = institutionsLoading || sessionsLoading;
  const lookupMessage =
    lookupError || (institutionsError ? getApiErrorMessage(institutionsError) : "");

  useEffect(() => {
    if (!isOpen || !institutionId || !lookupKey) return undefined;
    let cancelled = false;
    institutionService
      .listAcademicSessions(tenantId, institutionId)
      .then((items) => {
        if (cancelled) return;
        setSessions(items.filter((item) => item.status !== "ARCHIVED"));
        finishLookup(lookupKey);
      })
      .catch((error: unknown) => {
        if (cancelled) return;
        setSessions([]);
        finishLookup(lookupKey, getApiErrorMessage(error));
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, isOpen, institutionId, lookupKey, finishLookup]);

  const missing = !institutionId
    ? "Choose an institution."
    : !fromSessionId || !toSessionId
      ? "Choose both academic sessions."
      : "";

  const handleClose = () => {
    setModalError("");
    onClose();
  };
  const handleSubmit = async () => {
    setModalError("");
    if (missing) {
      setModalError(missing);
      return;
    }
    if (fromSessionId === toSessionId) {
      setModalError("Choose two different academic sessions.");
      return;
    }
    try {
      await onSubmit({ institutionId, fromSessionId, toSessionId });
      setFromSessionId("");
      setToSessionId("");
      handleClose();
    } catch (error: unknown) {
      setModalError(getApiErrorMessage(error));
    }
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={handleClose}
      kicker="YEAR-END PROMOTION"
      title="Start a promotion run"
      description="Choose the academic session students move from and the one they move to."
      onSubmit={handleSubmit}
      submitLabel="Create run"
      busy={saving}
      submitDisabled={loading || Boolean(missing)}
      error={modalError || lookupMessage || null}
      size="sm"
    >
      <InstitutionPicker
        id="prom-institution"
        institutions={institutions}
        value={institutionId}
        onChange={setInstitutionId}
      />
      <SelectField
        id="prom-from-session"
        label="Promote students from"
        required
        value={fromSessionId}
        disabled={loading || !institutionId || sessions.length === 0}
        onChange={(event) => setFromSessionId(event.target.value)}
      >
        <option value="">
          {loading ? "Loading sessions…" : "Choose current academic session"}
        </option>
        {sessions.map((item) => (
          <option key={item.academicSessionId} value={item.academicSessionId}>
            {sessionLabel(item)}
          </option>
        ))}
      </SelectField>
      <SelectField
        id="prom-to-session"
        label="Promote students to"
        required
        value={toSessionId}
        disabled={loading || !institutionId || sessions.length === 0}
        onChange={(event) => setToSessionId(event.target.value)}
      >
        <option value="">{loading ? "Loading sessions…" : "Choose next academic session"}</option>
        {sessions
          .filter((item) => item.academicSessionId !== fromSessionId)
          .map((item) => (
            <option key={item.academicSessionId} value={item.academicSessionId}>
              {sessionLabel(item)}
            </option>
          ))}
      </SelectField>
      {!loading && !lookupMessage && institutionId && sessions.length < 2 && (
        <Notice tone="warning" inline>
          At least two academic sessions are needed to start a promotion run.
        </Notice>
      )}
      {!loading && missing ? <p className="eds-field__hint">{missing}</p> : null}
    </FormModal>
  );
}
export default PromotionRunModal;
