import { useEffect, useState } from "react";
import { FormModal, Notice, SelectField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  leaveApproverService,
  type ApproverKind,
  type LeaveApproverCandidate,
} from "../../api/leaveApproverService";
import type { InstitutionItem } from "../../api/institutionService";
import { useLoadStatus, useResetOnChange } from "../../../../lib/useLoadStatus";

export interface PrincipalLeaveApproverModalProps {
  tenantId: string;
  institution: InstitutionItem | null;
  onClose: () => void;
  onSaved: (message: string) => void;
}

export function PrincipalLeaveApproverModal({
  tenantId,
  institution,
  onClose,
  onSaved,
}: PrincipalLeaveApproverModalProps) {
  const [approverKind, setApproverKind] = useState<ApproverKind>("MANAGEMENT");
  const [approverUserId, setApproverUserId] = useState("");
  const [candidates, setCandidates] = useState<LeaveApproverCandidate[]>([]);
  const [error, setError] = useState<string | null>(null);
  const institutionId = institution?.institutionId;
  // One candidate list per institution + approver kind; a change resets the choice while rendering.
  const candidateKey = institutionId ? `${tenantId}|${institutionId}|${approverKind}` : null;
  const { loading: loadingCandidates, error: candidateLoadError, finish: finishCandidates } = useLoadStatus(candidateKey);
  const candidateError = candidateLoadError || null;
  useResetOnChange(candidateKey, () => {
    setCandidates([]);
    setApproverUserId("");
  });

  useEffect(() => {
    if (!institutionId || !candidateKey) return;
    let cancelled = false;
    leaveApproverService
      .listPrincipalApproverCandidates(tenantId, institutionId, approverKind)
      .then((items) => {
        if (cancelled) return;
        setCandidates(items);
        finishCandidates(candidateKey);
      })
      .catch((err: unknown) => {
        if (cancelled) return;
        setCandidates([]);
        finishCandidates(candidateKey, getApiErrorMessage(err));
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, institutionId, approverKind, candidateKey, finishCandidates]);

  if (!institution) return null;

  const close = () => {
    setApproverUserId("");
    setError(null);
    onClose();
  };

  const handleSubmit = async () => {
    if (!approverUserId) {
      setError("Choose an eligible approver account.");
      return;
    }
    setError(null);
    try {
      await leaveApproverService.setPrincipalLeaveApprover(tenantId, institution.institutionId, {
        approverKind,
        approverUserId,
      });
      onSaved(`Leave approver configured successfully for '${institution.institutionName}'.`);
      setApproverUserId("");
      onClose();
    } catch (err: unknown) {
      setError(getApiErrorMessage(err));
    }
  };

  const noCandidates = !loadingCandidates && !candidateError && candidates.length === 0;

  return (
    <FormModal
      isOpen={!!institution}
      onClose={close}
      title={`Configure leave approver: ${institution.institutionName}`}
      description="Choose who can approve leave requests submitted by the head or principal of this institution."
      size="sm"
      onSubmit={handleSubmit}
      submitLabel="Save approver"
      submitDisabled={loadingCandidates || !approverUserId}
      error={error}
    >
      <SelectField
        id="approver-kind"
        label="Approver role"
        required
        value={approverKind}
        onChange={(e) => setApproverKind(e.target.value as ApproverKind)}
      >
        <option value="MANAGEMENT">Management / Trustees</option>
        <option value="VICE_CHANCELLOR">Vice Chancellor</option>
        <option value="GOVERNING_BODY_APPROVER">Governing Body Approver</option>
      </SelectField>

      <SelectField
        id="approver-user"
        label="Select approver"
        required
        value={approverUserId}
        disabled={loadingCandidates || candidates.length === 0}
        onChange={(e) => setApproverUserId(e.target.value)}
      >
        <option value="">
          {loadingCandidates ? "Loading eligible accounts…" : "Choose an approver"}
        </option>
        {candidates.map((candidate) => (
          <option key={candidate.userAccountId} value={candidate.userAccountId}>
            {candidate.displayName} · {candidate.email}
          </option>
        ))}
      </SelectField>
      {candidateError && (
        <Notice tone="danger" inline>
          {candidateError}
        </Notice>
      )}
      {noCandidates && (
        <p className="app-empty-inline">
          No eligible accounts found for this role. The person must be a governance user who holds
          this role for the whole school (not for one place only) and whose account is not
          deactivated. Check this in Users &amp; Roles.
        </p>
      )}
      {!approverUserId && !noCandidates && !loadingCandidates && (
        <p className="app-empty-inline">Choose an approver to save.</p>
      )}
    </FormModal>
  );
}

export default PrincipalLeaveApproverModal;
