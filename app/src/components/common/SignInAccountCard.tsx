import { useEffect, useState } from "react";
import { PendingCredentials } from "./PendingCredentials";
import { Button, ConfirmDialog, Notice, Panel } from "../../design-system/components";
import { useAppSelector } from "../../store/hooks";
import { institutionService } from "../../features/institution-admin/api/institutionService";
import { userManagementService } from "../../features/user-management/api/userManagementService";
import { getApiErrorMessage } from "../../services/apiHelper";

type Banner = { tone: "success" | "danger"; message: string } | null;

/**
 * Sign-in help for one person: reset the password or unlock the account.
 * Shown the same way on the user, staff and student pages. The server still checks who may do this.
 */
export function SignInAccountCard({ userAccountId, noAccountText, buttons = true, name = "This person", email }: { userAccountId: string | null | undefined; noAccountText: string; buttons?: boolean; name?: string; email?: string }) {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [confirming, setConfirming] = useState<"reset" | "unlock" | null>(null);
  const [busy, setBusy] = useState(false);
  const [banner, setBanner] = useState<Banner>(null);
  const [password, setPassword] = useState<string | null>(null);

  useEffect(() => {
    if (!tenantId || !userAccountId) return;
    let active = true;
    // The server needs one institution to check the permission against; with one school it is that school.
    institutionService.listInstitutions(tenantId).then((response) => { if (active) setInstitutionId(response.items?.[0]?.institutionId ?? ""); }).catch(() => undefined);
    return () => { active = false; };
  }, [tenantId, userAccountId]);

  if (!tenantId) return null;
  if (!userAccountId) {
    return <Panel title="Sign-in account" description="Password and lock status."><p className="app-note">{noAccountText}</p></Panel>;
  }

  const run = async () => {
    setBusy(true); setBanner(null);
    try {
      if (confirming === "reset") {
        const { data } = await userManagementService.resetPassword(tenantId, userAccountId, institutionId);
        setPassword(data.temporaryPassword);
      } else {
        const { data } = await userManagementService.unlockUser(tenantId, userAccountId, institutionId);
        setBanner({ tone: "success", message: data.message });
      }
      setConfirming(null);
    } catch (cause) {
      setBanner({ tone: "danger", message: getApiErrorMessage(cause) });
      setConfirming(null);
    } finally { setBusy(false); }
  };

  return (
    <Panel title="Sign-in account" description="Use these if the person cannot sign in."
      action={!buttons ? undefined : <div className="app-inline-actions">
        <Button variant="secondary" disabled={!institutionId} onClick={() => setConfirming("unlock")}>Unlock account</Button>
        <Button variant="secondary" disabled={!institutionId} onClick={() => setConfirming("reset")}>Reset password</Button>
      </div>}>
      {banner && <Notice tone={banner.tone}>{banner.message}</Notice>}
      <PendingCredentials name={name} email={email} reloadKey={`${institutionId}|${password}`}
        load={async () => institutionId ? (await userManagementService.showTemporaryPassword(tenantId, userAccountId, institutionId)).data.temporaryPassword : null} />
      {buttons && <p className="app-note">Reset gives a new temporary password and stops the old one at once. Unlock lets someone who entered a wrong password too many times try again.</p>}
      <ConfirmDialog isOpen={confirming === "reset"} onClose={() => setConfirming(null)} onConfirm={() => void run()} busy={busy}
        title="Reset this password?" message="A new temporary password is made and shown once. The current password stops working now." confirmLabel="Reset password" confirmTone="primary" />
      <ConfirmDialog isOpen={confirming === "unlock"} onClose={() => setConfirming(null)} onConfirm={() => void run()} busy={busy}
        title="Unlock this account?" message="The person can try to sign in again." confirmLabel="Unlock" confirmTone="primary" />
    </Panel>
  );
}
