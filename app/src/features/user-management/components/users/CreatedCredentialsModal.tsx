import { useEffect, useRef, useState, type ReactNode } from "react";
import { Button, Modal, Notice, ShareMenu, TextField } from "../../../../design-system/components";
import "../../userManagement.css";

export interface ProvisionedUserCredentials {
  displayName: string;
  email?: string;
  identifier?: { label: string; value: string };
  temporaryPassword?: string;
  message?: string;
  twoStepLoginRequired?: boolean;
}

export interface CreatedCredentialsModalProps {
  user: ProvisionedUserCredentials;
  isOpen: boolean;
  onClose: () => void;
  title?: string;
  kicker?: string;
  description?: string;
  /** Replaces the default "User X has been provisioned" sentence above the password. */
  summary?: ReactNode;
}

export function CreatedCredentialsModal({
  user,
  isOpen,
  onClose,
  title = "User created successfully",
  kicker = "Sign-in details",
  description = "Share this temporary password securely with the user. It will only be shown once.",
  summary,
}: CreatedCredentialsModalProps) {
  const [copied, setCopied] = useState(false);
  const [copyFailed, setCopyFailed] = useState(false);
  const resetTimer = useRef<number | null>(null);

  useEffect(() => () => { if (resetTimer.current !== null) window.clearTimeout(resetTimer.current); }, []);

  const copyToClipboard = () => {
    if (!user.temporaryPassword) return;
    // Say "copied" only once the browser has really copied it.
    void Promise.resolve(navigator.clipboard.writeText(user.temporaryPassword)).then(() => {
      setCopyFailed(false);
      setCopied(true);
      if (resetTimer.current !== null) window.clearTimeout(resetTimer.current);
      resetTimer.current = window.setTimeout(() => setCopied(false), 2000);
    }).catch(() => {
      setCopied(false);
      setCopyFailed(true);
    });
  };

  const shareText = `Your EDU360 login credentials:\nAccount: ${user.displayName}${user.email ? ` (${user.email})` : ""}\nTemporary Password: ${user.temporaryPassword ?? ""}\n\nPlease sign in and choose a new password.`;

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      kicker={kicker}
      title={title}
      titleId="created-cred-title"
      description={description}
      size="sm"
      footer={<Button type="button" variant="primary" onClick={onClose}>I've copied it, close</Button>}
    >
      <div className="app-stack--sm">
        <p className="um-meta">
          {summary ?? (user.identifier ? (
            <>Student profile <strong>{user.displayName}</strong> has been created.</>
          ) : (
            <>User <strong>{user.displayName}</strong>{user.email ? ` (${user.email})` : ""} has been provisioned.</>
          ))}
        </p>
        {user.identifier && (
          <p className="um-meta">
            <strong>{user.identifier.label}:</strong> <code>{user.identifier.value}</code>
          </p>
        )}
        {user.message && <p className="um-meta">{user.message}</p>}
        {user.temporaryPassword && (
          <div className="um-credential">
            <div className="um-credential__row">
              <TextField
                id="created-temp-password"
                label="One-time temporary password"
                readOnly
                value={user.temporaryPassword}
                onFocus={(e) => e.target.select()}
              />
              <div className="um-credential__actions">
                <Button type="button" variant="secondary" onClick={copyToClipboard}>
                  {copied ? "Copied" : "Copy"}
                </Button>
                <ShareMenu
                  text={shareText}
                  title="EDU360 Credentials"
                  emailSubject="Your EDU360 Temporary Credentials"
                  emailTo={user.email}
                  label="Share temporary credentials"
                  asButton
                  buttonText="Share"
                  buttonVariant="secondary"
                />
              </div>
            </div>
            {copyFailed && <p className="um-credential__hint" role="status">We could not copy it for you. Select the password and copy it yourself.</p>}
            <p className="um-credential__hint">
              This password will not be shown again. Share it only with the user. They will choose a new password when they first sign in.
            </p>
          </div>
        )}

        {user.twoStepLoginRequired && (
          <Notice tone="info" inline>
            This user will also have to set up two-step login the first time they sign in.
          </Notice>
        )}
      </div>
    </Modal>
  );
}

export default CreatedCredentialsModal;
