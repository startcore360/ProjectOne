import { useEffect, useState } from "react";
import { Button, FormModal, Notice, Panel, SelectField, SkeletonText, StatusBadge, TextAreaField } from "../../../../design-system/components";
import { useConfirm, useFeedback } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { academicService } from "../../../institution-admin/api/academicService";
import { studentStatusLabel } from "../../labels";

/** Changes that are hard to undo ask for a second confirmation. */
const CONFIRM_FIRST = new Set(["EXPELLED", "WITHDRAWN"]);

export interface StudentStatusPanelProps {
  tenantId?: string;
  studentId: string;
}

export function StudentStatusPanel({
  tenantId,
  studentId,
}: StudentStatusPanelProps) {
  const currentTenantId = tenantId ?? "";
  const notify = useFeedback();
  const { confirm, dialog } = useConfirm();
  const [currentStatus, setCurrentStatus] = useState<string | null>(null);
  // The last finished status lookup, keyed by tenant + student; loading and the error are worked out from it.
  const statusKey = currentTenantId && studentId ? `${currentTenantId}/${studentId}` : null;
  const [settled, setSettled] = useState<{ key: string; error: string | null } | null>(null);
  const statusLoading = statusKey !== null && settled?.key !== statusKey;
  const statusLoadError = statusKey !== null && settled?.key === statusKey ? settled.error : null;
  const [showModal, setShowModal] = useState(false);
  const [newStatus, setNewStatus] = useState("LEAVE_OF_ABSENCE");
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    if (!currentTenantId || !studentId || !statusKey) return undefined;
    let active = true;
    academicService.getStudentStatus(currentTenantId, studentId)
      .then((data) => {
        if (!active) return;
        setCurrentStatus(data.status);
        setSettled({ key: statusKey, error: null });
      })
      .catch((err: unknown) => { if (active) setSettled({ key: statusKey, error: getApiErrorMessage(err) }); });
    return () => { active = false; };
  }, [currentTenantId, studentId, statusKey]);

  const closeModal = () => {
    setShowModal(false);
    setReason("");
    setReasonError(null);
    setFormError(null);
    setNewStatus("LEAVE_OF_ABSENCE");
  };

  const handleSubmit = async () => {
    if (!currentTenantId) return;
    setFormError(null);
    if (!reason.trim()) {
      setReasonError("Enter the reason for this change.");
      return;
    }
    setReasonError(null);
    if (CONFIRM_FIRST.has(newStatus)) {
      const ok = await confirm({
        title: `Mark this student as ${studentStatusLabel(newStatus).toLowerCase()}?`,
        message: "This is hard to undo and may stop the student's access. The reason you entered is kept in the record.",
        confirmLabel: `Mark as ${studentStatusLabel(newStatus).toLowerCase()}`,
      });
      if (!ok) return;
    }
    try {
      const res = await academicService.changeStudentStatus(currentTenantId, studentId, {
        status: newStatus,
        reason: reason.trim(),
      });
      setCurrentStatus(res.status);
      notify.success(`Student status changed to ${studentStatusLabel(res.status).toLowerCase()}.`);
      closeModal();
    } catch (err: unknown) {
      setFormError(getApiErrorMessage(err));
    }
  };

  return (
    <Panel
      title="Student academic status"
      description="Manage a student's standing, including leave, suspension, transfer and graduation. A reason is required for each change."
      action={
        <Button onClick={() => setShowModal(true)} disabled={!currentTenantId}>
          Change status
        </Button>
      }
    >
      <div className="app-panel__body">
        {!currentTenantId && <Notice tone="danger" inline>We could not tell which school you are in, so the status cannot be changed. Sign in again.</Notice>}
        <div className="app-panel__status">
          <span className="app-panel__status-label">Current status:</span>
          {statusLoading && !currentStatus ? (
            <span role="status" aria-label="Loading student status"><SkeletonText height="1rem" width="7rem" /></span>
          ) : statusLoadError ? (
            <span className="app-panel__status-error">{statusLoadError}</span>
          ) : currentStatus ? (
            <StatusBadge status={currentStatus} label={studentStatusLabel(currentStatus)} />
          ) : (
            <span className="app-panel__status-label">—</span>
          )}
        </div>
      </div>

      <FormModal
        isOpen={showModal && Boolean(currentTenantId)}
        onClose={closeModal}
        kicker="Student academic status"
        title="Change the student's status"
        description="Move the student to a new status, such as on leave or transferred. Give a reason; it is kept in the record."
        size="sm"
        submitLabel="Update status"
        onSubmit={handleSubmit}
        error={formError}
      >
        <SelectField
          id="new-student-status"
          label="New status"
          required
          value={newStatus}
          onChange={(e) => setNewStatus(e.target.value)}
        >
          <option value="ACTIVE">Active (normal standing)</option>
          <option value="LEAVE_OF_ABSENCE">Leave of absence (approved break)</option>
          <option value="SUSPENDED">Suspended (disciplinary)</option>
          <option value="EXPELLED">Expelled (permanent exclusion)</option>
          <option value="WITHDRAWN">Withdrawn (left by choice)</option>
          <option value="TRANSFERRED">Transferred (to another institution)</option>
          <option value="GRADUATED">Graduated (programme completed)</option>
        </SelectField>

        <TextAreaField
          id="status-reason"
          label="Reason for the change"
          required
          maxLength={500}
          rows={3}
          value={reason}
          onChange={(e) => { setReason(e.target.value); setReasonError(null); }}
          placeholder="e.g. Medical leave approved by the Academic Council."
          error={reasonError ?? undefined}
        />
      </FormModal>
      {dialog}
    </Panel>
  );
}

export default StudentStatusPanel;
