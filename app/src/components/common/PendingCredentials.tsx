import { useEffect, useState } from "react";
import { Button, Notice, ShareMenu } from "../../design-system/components";

/**
 * Shows the temporary password of someone who has not signed in yet, with Copy and Share,
 * and keeps showing it until they set their own. Same block on school, user and platform pages.
 * `load` returns the password, or null when there is none to show.
 */
export function PendingCredentials({ load, name, email, reloadKey }: { load: () => Promise<string | null>; name: string; email?: string; reloadKey?: unknown }) {
  const [password, setPassword] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    let active = true;
    load().then((value) => { if (active) setPassword(value); }).catch(() => { if (active) setPassword(null); });
    return () => { active = false; };
    // `load` is recreated each render; the key says when to ask again.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [reloadKey]);

  if (!password) return null;
  const copy = () => { void Promise.resolve(navigator.clipboard?.writeText(password)).then(() => { setCopied(true); setTimeout(() => setCopied(false), 2000); }).catch(() => setCopied(false)); };
  return (
    <div className="app-form">
      <Notice tone="info"><strong>Not activated yet.</strong> {name} has not set their own password. This stays here until they sign in and choose one.</Notice>
      <label className="app-note" htmlFor="pending-temp-password">TEMPORARY PASSWORD</label>
      <div className="app-inline-actions">
        <input id="pending-temp-password" readOnly value={password} onFocus={(event) => event.target.select()} className="app-credential-field" />
        <Button variant="secondary" onClick={copy}>{copied ? "Copied" : "Copy"}</Button>
        <ShareMenu
          text={`Your EDU360 login credentials:\nAccount: ${name}${email ? ` (${email})` : ""}\nTemporary Password: ${password}\n\nPlease sign in and choose a new password.`}
          title="EDU360 Credentials" emailSubject="Your EDU360 Temporary Credentials" emailTo={email}
          label="Share temporary credentials" asButton buttonText="Share" buttonVariant="secondary" />
      </div>
    </div>
  );
}
