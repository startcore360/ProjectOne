import { useState, type FormEvent } from "react";
import {
  CreatedCredentialsModal,
  type ProvisionedUserCredentials,
} from "../../user-management/components/users/CreatedCredentialsModal";
import { getApiErrorMessage } from "../../../services/apiHelper";
import {
  Form,
  Button,
  CheckboxField,
  Modal,
  Notice,
  PhoneField,
  SelectField,
  TextField,
} from "../../../design-system/components";
import { useFormErrors } from "../../../hooks";
import { studentApi, type GuardianLink } from "../api/studentApi";

export function GuardianManagerModal({
  tenantId,
  studentId,
  guardians,
  onClose,
  onSaved,
}: {
  tenantId: string;
  studentId: string;
  guardians: GuardianLink[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const activeGuardianCount = guardians.filter((g) => g.status !== "BLOCKED").length;
  const [fullName, setFullName] = useState("");
  const [mobile, setMobile] = useState("");
  const [email, setEmail] = useState("");
  const [relationship, setRelationship] = useState("FATHER");
  const [primary, setPrimary] = useState(activeGuardianCount === 0);
  const [contactAuthorized, setContactAuthorized] = useState(true);
  const [emergencyContact, setEmergencyContact] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  // The new main guardian's one-time password, shown before this window closes.
  const [created, setCreated] = useState<ProvisionedUserCredentials | null>(null);
  const { fieldErrors, handleApiError, setFieldError, clearFieldError, clearAll } = useFormErrors();

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError("");
    clearAll();
    try {
      const { data } = await studentApi.linkGuardian(tenantId, studentId, {
        fullName,
        mobile,
        email: email.trim() || undefined,
        relationship,
        isPrimary: primary,
      });
      await studentApi.guardianPreferences(tenantId, studentId, data.studentGuardianLinkId, {
        contactAuthorized,
        emergencyContact,
        primary,
      });
      if (data.temporaryPassword) {
        setCreated({
          displayName: fullName.trim(),
          email: email.trim(),
          temporaryPassword: data.temporaryPassword,
        });
        return;
      }
      onSaved();
      onClose();
    } catch (x) {
      handleApiError(x);
      setError(x instanceof Error && !("response" in x) ? x.message : getApiErrorMessage(x));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <Modal
        isOpen={true}
        onClose={onClose}
        title="Add guardian"
        description="Up to three non-blocked guardians. The primary guardian gets a sign-in to see their child; the others are listed as contacts and do not sign in."
        size="md"
      >
        {error && <Notice tone="danger">{error}</Notice>}
        <Form className="app-form" onSubmit={handleSubmit}>
          <div className="app-form-grid">
            <TextField
              id="guardian-name"
              label="Full name"
              required
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              fieldName="fullName"
              error={fieldErrors.fullName}
              setFieldError={setFieldError}
              clearFieldError={clearFieldError}
            />
            <PhoneField
              id="guardian-mobile"
              label="Mobile number"
              required
              value={mobile}
              onChange={(e) => setMobile(e.target.value)}
              fieldName="mobile"
              error={fieldErrors.mobile}
              setFieldError={setFieldError}
              clearFieldError={clearFieldError}
            />
            <TextField
              id="guardian-email"
              label="Email"
              hint="The primary guardian signs in with this email."
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              fieldName="email"
              error={fieldErrors.email}
              setFieldError={setFieldError}
              clearFieldError={clearFieldError}
            />
            <SelectField
              id="guardian-relationship"
              label="Relationship"
              value={relationship}
              onChange={(e) => setRelationship(e.target.value)}
            >
              {["FATHER", "MOTHER", "LEGAL_GUARDIAN", "LOCAL_SPONSOR", "OTHER"].map((x) => (
                <option key={x} value={x}>
                  {x
                    .replaceAll("_", " ")
                    .toLowerCase()
                    .replace(/^./, (c) => c.toUpperCase())}
                </option>
              ))}
            </SelectField>
          </div>
          <CheckboxField
            id="guardian-primary"
            label="Primary guardian"
            checked={primary}
            onChange={(e) => setPrimary(e.target.checked)}
          />
          <CheckboxField
            id="guardian-contact-auth"
            label="Authorized for contact"
            checked={contactAuthorized}
            onChange={(e) => setContactAuthorized(e.target.checked)}
          />
          <CheckboxField
            id="guardian-emergency"
            label="Emergency contact"
            checked={emergencyContact}
            onChange={(e) => setEmergencyContact(e.target.checked)}
          />
          <footer className="app-modal__footer">
            <Button type="button" variant="secondary" onClick={onClose}>
              Cancel
            </Button>
            <Button
              type="submit"
              busy={busy}
              disabled={!fullName.trim() || !mobile.trim() || activeGuardianCount >= 3}
            >
              Save guardian
            </Button>
          </footer>
        </Form>
      </Modal>
      {created && (
        <CreatedCredentialsModal
          isOpen
          user={created}
          kicker="GUARDIAN SIGN-IN CREATED"
          title="Main guardian can now sign in"
          description="Give this temporary password to the parent. It is shown once here, and you can see it again on the student's Sign-in & roles tab until they set their own."
          onClose={() => {
            setCreated(null);
            onSaved();
            onClose();
          }}
        />
      )}
    </>
  );
}
