import { useEffect, useState } from "react";
import { FormModal, SkeletonCard, SkeletonText } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { IdFormatField } from "../IdFormatField";
import { institutionService, type InstitutionIdFormats } from "../../api/institutionService";
import { useLoadStatus, useResetOnChange } from "../../../../lib/useLoadStatus";

/** Lets the admin who manages staff choose how Staff IDs look for their institution. */
export function StaffIdFormatModal({
  tenantId,
  institutionId,
  institutionCode,
  institutionName,
  isOpen,
  onClose,
  onSaved,
}: {
  tenantId: string;
  institutionId: string;
  institutionCode: string;
  institutionName: string;
  isOpen: boolean;
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const [formats, setFormats] = useState<InstitutionIdFormats | null>(null);
  const [value, setValue] = useState("");
  const loadKey = isOpen && institutionId ? `${tenantId}|${institutionId}` : null;
  const { loading, error: loadError, finish } = useLoadStatus(loadKey);
  const [saveError, setError] = useState("");
  const error = saveError || loadError;
  const [fieldError, setFieldError] = useState("");
  // Opening the form (or for another institution) starts without the last save's messages.
  useResetOnChange(loadKey, () => {
    setError("");
    setFieldError("");
  });

  useEffect(() => {
    if (!isOpen || !institutionId || !loadKey) return;
    let active = true;
    institutionService
      .getStaffIdFormat(tenantId, institutionId)
      .then((result) => {
        if (!active) return;
        setFormats(result);
        setValue(result.staffIdFormat ?? "");
        finish(loadKey);
      })
      .catch((cause: unknown) => {
        if (active) finish(loadKey, getApiErrorMessage(cause));
      });
    return () => {
      active = false;
    };
  }, [isOpen, tenantId, institutionId, loadKey, finish]);

  const submit = async () => {
    setError("");
    setFieldError("");
    try {
      const saved = await institutionService.setStaffIdFormat(tenantId, institutionId, value.trim());
      setFormats(saved);
      onSaved(
        saved.staffIdFormat
          ? "Staff ID style saved. New staff members get IDs in this style."
          : "Staff ID style cleared. New staff members get the standard style.",
      );
    } catch (cause: unknown) {
      const message = getApiErrorMessage(cause);
      const code = (cause as { response?: { data?: { code?: string } } })?.response?.data?.code;
      if (code === "VALIDATION_FAILED" || code === "ID_FORMAT_LOCKED") setFieldError(message);
      else setError(message);
    }
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={onClose}
      title="Staff ID style"
      description="Choose how Staff ID numbers are made for this institution. A person can still be given a different ID by hand."
      size="md"
      onSubmit={submit}
      submitLabel="Save style"
      cancelLabel="Close"
      error={error || null}
      submitDisabled={loading || Boolean(formats?.staffFormatLocked)}
    >
      <p className="app-note">
        {institutionName} · {institutionCode}
      </p>
      {loading ? (
        <div role="status" aria-busy="true" aria-label="Loading Staff ID style">
          <SkeletonCard>
            <SkeletonText height="1rem" width="50%" />
            <SkeletonText height="1.25rem" width="85%" />
          </SkeletonCard>
        </div>
      ) : (
        <IdFormatField
          id="staff-id-style"
          kind="staff"
          label="Staff ID style"
          disabled={Boolean(formats?.staffFormatLocked)}
          value={value}
          onChange={(next) => {
            setValue(next);
            setFieldError("");
          }}
          institutionCode={institutionCode}
          error={fieldError || undefined}
          hint={
            formats?.staffFormatLocked
              ? "Locked: the first Staff ID has already been made in this style."
              : "If you choose nothing, new staff get an ID like " + institutionCode + "-ST-26-0001."
          }
        />
      )}
    </FormModal>
  );
}
