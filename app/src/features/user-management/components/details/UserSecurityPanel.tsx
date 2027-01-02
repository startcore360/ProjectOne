import { useEffect, useState } from "react";
import { Button, ErrorState, Notice, Panel, SelectField } from "../../../../design-system/components";
import { ConfirmDialog } from "../../../../design-system/components/ConfirmDialog";
import { useFeedback, useInstitutions } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { MfaResetDialog } from "../../../auth/components/MfaResetDialog";
import { serverMessage } from "../../../auth/serverMessage";
import { userManagementService, type UserSummary } from "../../api/userManagementService";
import { CreatedCredentialsModal } from "../users/CreatedCredentialsModal";

type Confirming = "deactivate" | "reset" | "unlock" | "mfa" | null;

export interface UserSecurityPanelProps {
  tenantId: string;
  userId: string;
  user: UserSummary;
  currentUserId?: string;
  initialInstitutionId?: string;
  onDeactivated: () => void;
  /** Called after a reset, so the Sign-in account card can load the new password. */
  onPasswordReset?: () => void;
}

/** Password reset, unlock, two-step reset and deactivate for one user. Logic unchanged; split out of the page. */
export function UserSecurityPanel({ tenantId, userId, user, currentUserId, initialInstitutionId = "", onDeactivated, onPasswordReset }: UserSecurityPanelProps) {
  const notify = useFeedback();
  const { institutions, loading: institutionsLoading, error: institutionsError, reload } = useInstitutions(tenantId);
  const [chosenInstitutionId, setChosenInstitutionId] = useState(initialInstitutionId);
  const [confirming, setConfirming] = useState<Confirming>(null);
  const [mfaError, setMfaError] = useState("");
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState("");
  const [temporaryPassword, setTemporaryPassword] = useState<string | null>(null);

  // With only one institution there is nothing to choose, so it is picked for the person.
  const actionInstitutionId = chosenInstitutionId || (institutions.length === 1 ? institutions[0].institutionId : "");
  const deactivated = user.status === "DEACTIVATED";
  const isSelf = userId === currentUserId;

  useEffect(() => {
    setActionError("");
    setTemporaryPassword(null);
  }, [userId]);

  const run = async (work: () => Promise<void>) => {
    setBusy(true);
    setActionError("");
    try {
      await work();
    } catch (error) {
      setConfirming(null);
      setActionError(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const runDeactivate = () => run(async () => {
    const { data } = await userManagementService.deactivateUser(tenantId, userId, actionInstitutionId);
    if (data.reasonCode === "ALREADY_DEACTIVATED") notify.info(data.message);
    else {
      notify.success(data.message);
      onDeactivated();
    }
    setConfirming(null);
  });

  const runResetPassword = () => run(async () => {
    const { data } = await userManagementService.resetPassword(tenantId, userId, actionInstitutionId);
    setTemporaryPassword(data.temporaryPassword);
    setConfirming(null);
    onPasswordReset?.();
  });

  const runUnlock = () => run(async () => {
    const { data } = await userManagementService.unlockUser(tenantId, userId, actionInstitutionId);
    notify.success(data.message);
    setConfirming(null);
  });

  const runMfaReset = async (reason: string) => {
    setBusy(true);
    setMfaError("");
    try {
      const { data } = await userManagementService.resetMfa(tenantId, userId, actionInstitutionId, reason);
      notify.success(data.message);
      setConfirming(null);
    } catch (error) {
      setMfaError(serverMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const closePassword = () => {
    setTemporaryPassword(null);
    notify.info("Password reset. The new temporary password stays under Sign-in account on this page until the person signs in.");
  };

  const needInstitution = !actionInstitutionId;
  const mfaReason = isSelf ? "You cannot reset your own two-step login." : undefined;

  return (
    <Panel title="Sign-in and security" description="Reset a password, unlock the account, reset two-step login or deactivate.">
      <div className="app-form app-stack">
        {institutionsError ? (
          <ErrorState
            title="Could not load institutions"
            message={getApiErrorMessage(institutionsError)}
            action={<Button variant="secondary" size="sm" onClick={() => void reload()}>Try again</Button>}
          />
        ) : (
          <SelectField
            autoSingle
            id="action-institution"
            label="Institution"
            required
            value={actionInstitutionId}
            disabled={institutionsLoading || institutions.length === 0}
            onChange={(e) => setChosenInstitutionId(e.target.value)}
          >
            <option value="">{institutionsLoading ? "Loading institutions…" : "Choose an institution"}</option>
            {institutions.map((institution) => (
              <option key={institution.institutionId} value={institution.institutionId}>
                {institution.institutionName} · {institution.institutionCode}
              </option>
            ))}
          </SelectField>
        )}
        <div className="app-inline-actions">
          <Button variant="danger" disabled={needInstitution || deactivated} onClick={() => setConfirming("deactivate")}>
            Deactivate user
          </Button>
          <Button variant="secondary" disabled={needInstitution} onClick={() => setConfirming("reset")}>
            Reset password
          </Button>
          <Button variant="secondary" disabled={needInstitution} onClick={() => setConfirming("unlock")}>
            Unlock account
          </Button>
          <Button
            variant="secondary"
            disabled={needInstitution || deactivated || isSelf}
            onClick={() => { setMfaError(""); setConfirming("mfa"); }}
          >
            Reset two-step login
          </Button>

        </div>
        {needInstitution && !institutionsLoading && !institutionsError && (
          <p className="um-meta">Choose an institution to turn these actions on.</p>
        )}
        {isSelf && <p className="um-meta">{mfaReason}</p>}
        {deactivated && <p className="um-meta">This user is already deactivated.</p>}
        {actionError && <Notice tone="danger" inline>{actionError}</Notice>}
      </div>

      <ConfirmDialog
        isOpen={confirming === "deactivate"}
        title="Deactivate this user?"
        message="This is permanent: the account cannot be switched on again. Their records are kept."
        confirmLabel="Deactivate"
        confirmTone="danger"
        busy={busy}
        onConfirm={() => void runDeactivate()}
        onClose={() => setConfirming(null)}
      />
      <ConfirmDialog
        isOpen={confirming === "reset"}
        title="Reset this user's password?"
        message="A new temporary password is created and shown to you once. The user's current password stops working immediately."
        confirmLabel="Reset password"
        confirmTone="primary"
        busy={busy}
        onConfirm={() => void runResetPassword()}
        onClose={() => setConfirming(null)}
      />
      <ConfirmDialog
        isOpen={confirming === "unlock"}
        title="Unlock this user's account?"
        message="This lets the person sign in again with a fresh password."
        confirmLabel="Unlock"
        confirmTone="primary"
        busy={busy}
        onConfirm={() => void runUnlock()}
        onClose={() => setConfirming(null)}
      />
      <MfaResetDialog
        isOpen={confirming === "mfa"}
        personName={user.displayName}
        busy={busy}
        error={mfaError}
        onConfirm={(reason) => void runMfaReset(reason)}
        onCancel={() => setConfirming(null)}
      />
      <CreatedCredentialsModal
        isOpen={!!temporaryPassword}
        onClose={closePassword}
        user={{ displayName: user.displayName, email: user.email, temporaryPassword: temporaryPassword ?? undefined }}
        title="Copy this password now"
        kicker="Password reset"
        description="This temporary password will not be shown again after you close this dialog. It is not stored anywhere in this browser."
        summary={<>New temporary password for <strong>{user.displayName}</strong>.</>}
      />
    </Panel>
  );
}
