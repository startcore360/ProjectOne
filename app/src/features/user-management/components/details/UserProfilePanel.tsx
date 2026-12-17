import { useState, type FormEvent } from "react";
import { Button, Notice, Panel, PhoneField, StatusBadge, TextField, validateEmail, validatePhoneNumber, validateRequired } from "../../../../design-system/components";
import { useFeedback, useFormErrors } from "../../../../hooks";
import { userManagementService, type ActingScope, type UserSummary } from "../../api/userManagementService";
import { humanizeCode } from "../../labels";

export interface UserProfilePanelProps {
  tenantId: string;
  userId: string;
  scope: ActingScope;
  user: UserSummary;
  onSaved: (user: UserSummary) => void;
}

export function UserProfilePanel({ tenantId, userId, scope, user, onSaved }: UserProfilePanelProps) {
  const notify = useFeedback();
  const [fields, setFields] = useState({ displayName: user.displayName, email: user.email, mobile: user.mobile });
  const [saving, setSaving] = useState(false);
  const { fieldErrors, formError, setFieldErrors, setFieldError, clearFieldError, clearAll, handleApiError } = useFormErrors();
  const deactivated = user.status === "DEACTIVATED";

  const saveEdit = async (event: FormEvent) => {
    event.preventDefault();
    clearAll();
    const problems: Record<string, string> = {};
    const name = validateRequired(fields.displayName, "Display name");
    if (name) problems.displayName = name;
    const email = validateEmail(fields.email, true);
    if (email) problems.email = email;
    const mobile = validatePhoneNumber(fields.mobile, false);
    if (mobile) problems.mobile = mobile;
    if (Object.keys(problems).length > 0) {
      setFieldErrors(problems);
      return;
    }
    setSaving(true);
    try {
      const { data } = await userManagementService.updateUser(tenantId, userId, scope, fields);
      onSaved(data);
      notify.success("Changes saved.");
    } catch (error) {
      handleApiError(error);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Panel
      title={user.displayName}
      description={`${humanizeCode(user.userType)} · ${user.email}`}
      action={<StatusBadge status={user.status} />}
    >
      <form className="app-form app-form-grid" onSubmit={saveEdit} noValidate>
        <TextField
          id="edit-display-name"
          label="Display name"
          required
          maxLength={150}
          value={fields.displayName}
          disabled={deactivated}
          error={fieldErrors.displayName}
          onChange={(e) => { setFields({ ...fields, displayName: e.target.value }); clearFieldError("displayName"); }}
        />
        <TextField
          id="edit-email"
          label="Email"
          type="email"
          required
          value={fields.email}
          disabled={deactivated}
          error={fieldErrors.email}
          onChange={(e) => { setFields({ ...fields, email: e.target.value }); clearFieldError("email"); }}
        />
        <PhoneField
          id="edit-mobile"
          label="Mobile number"
          value={fields.mobile}
          disabled={deactivated}
          onChange={(e) => {
            setFields({ ...fields, mobile: e.target.value });
            clearFieldError("mobile");
          }}
          fieldName="mobile"
          error={fieldErrors.mobile}
          setFieldError={setFieldError}
          clearFieldError={clearFieldError}
        />
        {deactivated ? (
          <div className="app-note app-form-grid__full">
            This account is deactivated for good, so it can no longer be edited.
          </div>
        ) : (
          <div className="app-form-grid__full">
            <Button type="submit" busy={saving}>
              Save changes
            </Button>
          </div>
        )}
        {formError && (
          <div className="app-form-grid__full">
            <Notice tone="danger" inline>{formError}</Notice>
          </div>
        )}
      </form>
    </Panel>
  );
}
