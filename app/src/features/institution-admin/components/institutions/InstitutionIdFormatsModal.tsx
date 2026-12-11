import { useEffect, useState } from "react";
import { FormModal, SkeletonCard, SkeletonText } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { IdFormatField } from "../IdFormatField";
import {
  institutionService,
  type InstitutionItem,
  type InstitutionIdFormats,
} from "../../api/institutionService";

export interface InstitutionIdFormatsModalProps {
  tenantId: string;
  institution: InstitutionItem | null;
  onClose: () => void;
  onSaved: (formats: InstitutionIdFormats) => void;
}

export function InstitutionIdFormatsModal({
  tenantId,
  institution,
  onClose,
  onSaved,
}: InstitutionIdFormatsModalProps) {
  const [studentFormat, setStudentFormat] = useState("");
  const [staffFormat, setStaffFormat] = useState("");
  const [formats, setFormats] = useState<InstitutionIdFormats | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    if (!institution) return;
    let active = true;
    setLoading(true);
    setError("");
    void institutionService
      .getIdFormats(tenantId, institution.institutionId)
      .then((value) => {
        if (!active) return;
        setFormats(value);
        setStudentFormat(value.studentIdFormat ?? "");
        setStaffFormat(value.staffIdFormat ?? "");
      })
      .catch((cause: unknown) => {
        if (active) setError(getApiErrorMessage(cause) || "Could not load institution ID formats.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institution]);

  const submit = async () => {
    if (!institution) return;
    setError("");
    try {
      const saved = await institutionService.setIdFormats(tenantId, institution.institutionId, {
        studentIdFormat: studentFormat.trim(),
        staffIdFormat: staffFormat.trim() || undefined,
      });
      setFormats(saved);
      onSaved(saved);
    } catch (cause: unknown) {
      setError(getApiErrorMessage(cause) || "Could not save institution ID formats.");
    }
  };

  return (
    <FormModal
      isOpen={Boolean(institution)}
      onClose={onClose}
      title="Institution ID formats"
      description="Choose how student and staff ID numbers are made for this institution."
      size="md"
      onSubmit={submit}
      submitLabel="Save formats"
      cancelLabel="Close"
      error={error || null}
      submitDisabled={
        loading || Boolean(formats?.studentFormatLocked && formats?.staffFormatLocked)
      }
    >
      {institution && (
        <>
          <p className="app-note">
            {institution.institutionName} · {institution.institutionCode}
          </p>
          {loading ? (
            <div role="status" aria-busy="true" aria-label="Loading ID formats">
              <span className="sr-only">Loading ID formats...</span>
              <SkeletonCard>
                <SkeletonText height="1rem" width="50%" />
                <SkeletonText height="1.25rem" width="85%" />
                <SkeletonText height="1rem" width="65%" />
              </SkeletonCard>
            </div>
          ) : (
            <>
              <IdFormatField
                id="edit-student-id-format"
                kind="student"
                label="Student ID style"
                required
                disabled={Boolean(formats?.studentFormatLocked)}
                value={studentFormat}
                onChange={setStudentFormat}
                institutionCode={institution.institutionCode}
                hint={
                  formats?.studentFormatLocked
                    ? "Locked after the first student ID was created."
                    : undefined
                }
              />
              <IdFormatField
                id="edit-staff-id-format"
                kind="staff"
                label="Staff ID style (optional)"
                disabled={Boolean(formats?.staffFormatLocked)}
                value={staffFormat}
                onChange={setStaffFormat}
                institutionCode={institution.institutionCode}
                hint={
                  formats?.staffFormatLocked
                    ? "Locked after the first staff ID was created."
                    : undefined
                }
              />
            </>
          )}
        </>
      )}
    </FormModal>
  );
}
