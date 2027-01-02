import { type FormEvent, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import axios from "axios";
import { Form, Button, Kicker, LinkButton, PasswordField } from "../../../design-system/components";
import Edu360Logo from "../../../assets/Edu360Logo";
import { useAppSelector } from "../../../store/hooks";
import { changePassword, idleLogout, logout } from "../../../services/authManager";
import { startInactivityTracker } from "../../../services/inactivityTracker";
// The server's rules (PasswordPolicyService.validate), listed so they can be met before saving. A tenant
// policy can ask for more than 12 characters; the server's own message says so then.
const PASSWORD_RULES: { label: string; met: (value: string) => boolean }[] = [
  { label: "12 characters or more", met: (v) => v.length >= 12 },
  { label: "A capital letter", met: (v) => /\p{Lu}/u.test(v) },
  { label: "A small letter", met: (v) => /\p{Ll}/u.test(v) },
  { label: "A number", met: (v) => /\p{Nd}/u.test(v) },
  { label: "A symbol, such as ! or @", met: (v) => /[^\p{L}\p{Nd}]/u.test(v) },
];

type Field = "current" | "new" | "confirm";

// Used both when a new account's admin-set password must be replaced before anything else is
// usable (MustChangePasswordFilter enforces this server-side too, not just this redirect), and
// later as an ordinary "change my password" screen - same form, same endpoint either way.
export default function ChangePasswordPage() {
  const navigate = useNavigate();
  const mustChangePassword = useAppSelector((state) => state.auth.user?.mustChangePassword);
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<Field, string>>>({});
  const [busy, setBusy] = useState(false);

  useEffect(() => startInactivityTracker(() => { void idleLogout(); }), []);

  const submit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    setError("");
    const problems: Partial<Record<Field, string>> = {};
    if (!currentPassword) problems.current = "Enter your current password.";
    if (!newPassword) problems.new = "Enter a new password.";
    else if (!PASSWORD_RULES.every((rule) => rule.met(newPassword))) problems.new = "Your new password does not meet all the rules below.";
    if (!confirmPassword) problems.confirm = "Type the new password again.";
    else if (newPassword !== confirmPassword) problems.confirm = "This does not match the new password.";
    setFieldErrors(problems);
    if (Object.keys(problems).length > 0) return;
    setBusy(true);
    try {
      await changePassword(currentPassword, newPassword);
      navigate("/dashboard");
    } catch (err) {
      const backendMessage = axios.isAxiosError<{ error?: string }>(err)
        ? err.response?.data?.error
        : undefined;
      // Server messages start with an internal rule number; the person does not need it.
      setError(backendMessage?.replace(/^Rule [A-Z0-9-]+:\s*/, "") ?? "Could not change your password. Please try again.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <main className="auth-screen">
      <div className="auth-brand">
        <Edu360Logo className="auth-brand__logo" />
      </div>
      <section className="auth-card" aria-labelledby="change-password-title">
        <Kicker>{mustChangePassword ? "ACTION REQUIRED" : "ACCOUNT"}</Kicker>
        <h1 id="change-password-title" className="auth-card__title">
          {mustChangePassword ? "Set a new password" : "Change your password"}
        </h1>
        <p className="auth-card__subtitle">
          {mustChangePassword
            ? "Your account was created with a temporary password. Choose a new one to continue."
            : "Enter your current password and choose a new one."}
        </p>
        {error && (
          <div className="auth-message auth-message--error" role="alert">
            {error}
          </div>
        )}
        <Form onSubmit={submit} noValidate>
          <PasswordField
            id="current-password"
            label="Current password"
            autoComplete="current-password"
            value={currentPassword}
            onChange={(e) => setCurrentPassword(e.target.value)}
            error={fieldErrors.current}
            required
          />
          <PasswordField
            id="new-password"
            label="New password"
            autoComplete="new-password"
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            error={fieldErrors.new}
            aria-describedby="new-password-rules"
            required
          />
          <ul id="new-password-rules" className="auth-help-list" aria-label="Password rules">
            {PASSWORD_RULES.map((rule) => {
              const met = rule.met(newPassword);
              return (
                <li key={rule.label}>
                  {rule.label}
                  {newPassword && <strong>{met ? " - done" : " - still needed"}</strong>}
                </li>
              );
            })}
            <li>Not a common password</li>
          </ul>
          <PasswordField
            id="confirm-password"
            label="Confirm new password"
            autoComplete="new-password"
            value={confirmPassword}
            onChange={(e) => setConfirmPassword(e.target.value)}
            error={fieldErrors.confirm}
            required
          />
          <Button type="submit" size="lg" block busy={busy} className="auth-submit">
            {busy ? "Saving…" : "Save new password"}
          </Button>
        </Form>
        {mustChangePassword ? (
          <LinkButton className="auth-cancel-link" onClick={() => void logout()}>
            Sign out
          </LinkButton>
        ) : (
          <>
            <LinkButton className="auth-cancel-link" onClick={() => navigate("/profile")}>
              Back to profile
            </LinkButton>
            <LinkButton className="auth-cancel-link" onClick={() => void logout()}>
              Cancel and sign out
            </LinkButton>
          </>
        )}
      </section>
      <footer className="auth-footer">
        EDU 360 <span>·</span> One Platform. Every Institution. One Connected Ecosystem.
      </footer>
    </main>
  );
}
