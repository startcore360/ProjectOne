import { useEffect, useState } from "react";
import { FormModal, Notice, SelectField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  leaveApproverService,
  type ApproverKind,
  type LeaveApproverCandidate,
} from "../../api/leaveApproverService";
import { useLoadStatus, useResetOnChange } from "../../../../lib/useLoadStatus";

export interface ViceChancellorModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onSaved: (message: string) => void;
}

export function ViceChancellorModal({
  tenantId,
  isOpen,
  onClose,
  onSaved,
}: ViceChancellorModalProps) {
  const [approverKind, setApproverKind] = useState<ApproverKind>("GOVERNING_BODY_APPROVER");
  const [approverUserId, setApproverUserId] = useState("");
  const [candidates, setCandidates] = useState<LeaveApproverCandidate[]>([]);
  const [error, setError] = useState<string | null>(null);
  // One candidate list per opening + approver kind; a change resets the choice while rendering.
  const candidateKey = isOpen ? `${tenantId}|${approverKind}` : null;
  const { loading: loadingCandidates, error: candidateLoadError, finish: finishCandidates } = useLoadStatus(candidateKey);
  const candidateError = candidateLoadError || null;
  useResetOnChange(candidateKey, () => setApproverUserId(""));

  useEffect(() => {
    if (!isOpen || !candidateKey) return;
    let cancelled = false;
    leaveApproverService
      .listVcApproverCandidates(tenantId, approverKind)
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
  }, [tenantId, isOpen, approverKind, candidateKey, finishCandidates]);

  const handleSubmit = async () => {
    if (!approverUserId) {
      setError("Choose an eligible approver account.");
      return;
    }
    setError(null);
    try {
      await leaveApproverService.setVcLeaveApprover(tenantId, {
        approverKind,
        approverUserId,
      });
      onSaved("Vice-Chancellor leave approver configured successfully.");
      setApproverUserId("");
      onClose();
    } catch (err: unknown) {
      setError(getApiErrorMessage(err));
    }
  };

  const close = () => {
    setApproverUserId("");
    setError(null);
    onClose();
  };

  const wrongTenantType =
    !!candidateError &&
    (candidateError.includes("INVALID_TENANT_TYPE") ||
      candidateError.toLowerCase().includes("university group"));
  const noCandidates = !loadingCandidates && !candidateError && candidates.length === 0;

  return (
    <FormModal
      isOpen={isOpen}
      onClose={close}
      title="Configure Vice-Chancellor's leave approver"
      description="Choose who can approve leave requests submitted by the Vice-Chancellor."
      size="sm"
      onSubmit={handleSubmit}
      submitLabel="Save VC approver"
      submitDisabled={loadingCandidates || !approverUserId}
      error={error}
    >
      <SelectField
        id="vc-approver-kind"
        label="Approver role"
        required
        value={approverKind}
        onChange={(e) => setApproverKind(e.target.value as ApproverKind)}
      >
        <option value="GOVERNING_BODY_APPROVER">Governing Body Approver</option>
        <option value="MANAGEMENT">Management / Trustees</option>
      </SelectField>

      <SelectField
        id="vc-approver-user"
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
        <Notice tone={wrongTenantType ? "warning" : "danger"} inline>
          {wrongTenantType
            ? "Vice-Chancellor leave approval only applies to university group tenants. Individual colleges and schools set a principal leave approver instead."
            : candidateError}
        </Notice>
      )}
      {noCandidates && (
        <p className="app-empty-inline">
          No eligible accounts found. Create a Management or Governing Body Approver account first
          in Users &amp; Roles.
        </p>
      )}
      {!approverUserId && !noCandidates && !loadingCandidates && !candidateError && (
        <p className="app-empty-inline">Choose an approver to save.</p>
      )}
    </FormModal>
  );
}

export default ViceChancellorModal;
