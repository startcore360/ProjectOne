import { useState } from "react";
import { Button, Notice, ShareMenu } from "../../../design-system/components";
import type { NewLogin } from "../api/studentApi";

/**
 * The sign-ins a save just made: name, sign-in name and temporary password, with Copy and Share.
 * Shown once. A guardian's password is not kept anywhere the admin can read it later, so this is the only chance.
 */
export function NewLogins({ logins, onDone }: { logins: NewLogin[]; onDone: () => void }) {
  const [copied, setCopied] = useState("");
  const copy = (login: NewLogin) => {
    void Promise.resolve(navigator.clipboard?.writeText(login.temporaryPassword))
      .then(() => {
        setCopied(login.signInName);
        setTimeout(() => setCopied(""), 2000);
      })
      .catch(() => setCopied(""));
  };
  return (
    <div className="app-form" aria-live="polite">
      <Notice tone="warning" inline>
        Copy or share these now. They are shown <strong>only once</strong>. Give each person only their own
        details. If you lose them, reset the password from Users.
      </Notice>
      {logins.map((login) => (
        <div className="app-credential" key={`${login.role}-${login.signInName}`}>
          <p>
            <strong>{login.name}</strong> <span className="app-hint">({login.role})</span>
          </p>
          <p className="app-hint">Sign-in name: {login.signInName}</p>
          <div className="app-credential__row">
            <input
              className="app-credential__value"
              readOnly
              value={login.temporaryPassword}
              spellCheck={false}
              aria-label={`Temporary password for ${login.name}`}
              onFocus={(event) => event.target.select()}
            />
            <Button type="button" variant="secondary" onClick={() => copy(login)}>
              {copied === login.signInName ? "Copied" : "Copy"}
            </Button>
            <ShareMenu
              text={`Your EDU360 login credentials:\nAccount: ${login.name} (${login.signInName})\nTemporary Password: ${login.temporaryPassword}\n\nPlease sign in and choose a new password.`}
              title="EDU360 Credentials"
              emailSubject="Your EDU360 Temporary Credentials"
              emailTo={login.signInName.includes("@") ? login.signInName : undefined}
              label="Share temporary credentials"
              asButton
              buttonText="Share"
              buttonVariant="secondary"
            />
          </div>
        </div>
      ))}
      <footer className="app-modal__footer">
        <Button type="button" onClick={onDone}>
          Done
        </Button>
      </footer>
    </div>
  );
}

export default NewLogins;
