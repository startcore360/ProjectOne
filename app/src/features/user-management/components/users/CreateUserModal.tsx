import { useState } from "react";
import {
  FormModal,
  PhoneField,
  SelectField,
  TextField,
  validateEmail,
  validateNationalIdLast4,
  validateRequired,
  isPhoneBlank,
  validatePhoneNumber,
} from "../../../../design-system/components";
import { useFormErrors } from "../../../../hooks";
import {
  userManagementService,
  type ActingScope,
  type CreateUserResponse,
  type UserType,
} from "../../api/userManagementService";
import { ScopeFields } from "../common/ScopeFields";
import { RoleSelect } from "../../../institution-admin/components/RoleSelect";

export interface CreateUserModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onCreated: (user: CreateUserResponse) => void;
}

const BLANK_MOBILE = "+91";

export function CreateUserModal({
  tenantId,
  isOpen,
  onClose,
  onCreated,
}: CreateUserModalProps) {
  const [displayName, setDisplayName] = useState("");
  const [userType, setUserType] = useState<UserType>("STAFF");
  const mobileRequired = userType === "GUARDIAN";
  const [email, setEmail] = useState("");
  const [mobile, setMobile] = useState(BLANK_MOBILE);
  const [nationalIdLast4, setNationalIdLast4] = useState("");
  const [initialRoleCode, setInitialRoleCode] = useState("");
  const [scope, setScope] = useState<ActingScope>({ scopeType: "TENANT" });

  const {
    fieldErrors,
    formError,
    handleApiError,
    setFieldErrors,
    setFieldError,
    clearFieldError,
    clearAll,
  } = useFormErrors();

  // Cancel, close and a finished save all start the next opening from a clean form.
  const reset = () => {
    setDisplayName("");
    setUserType("STAFF");
    setEmail("");
    setMobile(BLANK_MOBILE);
    setNationalIdLast4("");
    setInitialRoleCode("");
    setScope({ scopeType: "TENANT" });
    clearAll();
  };

  const close = () => {
    reset();
    onClose();
  };

  const handleSubmit = async () => {
    clearAll();
    const problems: Record<string, string> = {};
    const nameProblem = validateRequired(displayName, "Full name");
    if (nameProblem) problems.displayName = nameProblem;
    const emailProblem = validateEmail(email, true);
    if (emailProblem) problems.email = emailProblem;
    // Same rule as the server: a mobile is optional, except a parent or guardian account needs one
    // (guardians are matched by their mobile). Just the country code counts as empty.
    const mobileProblem = isPhoneBlank(mobile)
      ? mobileRequired ? "Enter the guardian's mobile number." : null
      : validatePhoneNumber(mobile, false);
    if (mobileProblem) problems.mobile = mobileProblem;
    const idProblem = validateNationalIdLast4(nationalIdLast4, false);
    if (idProblem) problems.nationalIdLast4 = idProblem;
    if (Object.keys(problems).length > 0) {
      setFieldErrors(problems);
      return;
    }
    try {
      const { data } = await userManagementService.createUser(tenantId, {
        displayName: displayName.trim(),
        userType,
        email: email.trim(),
        mobile: isPhoneBlank(mobile) ? undefined : mobile.trim(),
        nationalIdLast4: nationalIdLast4.trim() || undefined,
        initialRoleCode: initialRoleCode.trim() || undefined,
        scopeType: scope.scopeType,
        institutionId: scope.scopeType !== "TENANT" ? scope.institutionId : undefined,
        departmentId: scope.scopeType === "DEPARTMENT" ? scope.departmentId : undefined,
      });
      reset();
      onCreated(data);
    } catch (err) {
      handleApiError(err);
    }
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={close}
      kicker="User account"
      title="Create user account"
      description="Create a sign-in account and choose the organisation access for this person."
      size="lg"
      submitLabel="Create user"
      onSubmit={handleSubmit}
      error={formError}
    >
      <section className="app-form-single-column" aria-label="Account details">
        <TextField
          id="create-display-name"
          label="Full name"
          required
          maxLength={150}
          value={displayName}
          onChange={(e) => setDisplayName(e.target.value)}
          placeholder="e.g. Dr. Anita Sharma"
          error={fieldErrors.displayName}
          fieldName="displayName"
          setFieldError={setFieldError}
          clearFieldError={clearFieldError}
        />
        <SelectField
          id="create-user-type"
          label="User type"
          value={userType}
          onChange={(e) => setUserType(e.target.value as UserType)}
          options={[
            { value: "STAFF", label: "Staff (faculty or admin)" },
            { value: "GUARDIAN", label: "Guardian or parent" },
            { value: "APPLICANT", label: "Applicant" },
            { value: "GOVERNANCE", label: "Governance or board" },
          ]}
          error={fieldErrors.userType}
          hint={userType === "GOVERNANCE" ? "For Management, trustees or a Governing Body approver, close this form and use More, then Add management or governance user." : undefined}
        />
        <TextField
          id="create-email"
          label="Email address"
          type="email"
          required
          maxLength={254}
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          placeholder="e.g. anita.sharma@northbridge.edu.in"
          error={fieldErrors.email}
          fieldName="email"
          setFieldError={setFieldError}
          clearFieldError={clearFieldError}
        />
        <PhoneField
          id="create-mobile"
          label={mobileRequired ? "Mobile number" : "Mobile number (optional)"}
          required={mobileRequired}
          value={mobile}
          onChange={(e) => { setMobile(e.target.value); clearFieldError("mobile"); }}
          error={fieldErrors.mobile}
          fieldName="mobile"
          setFieldError={setFieldError}
          clearFieldError={clearFieldError}
        />
        <TextField
          id="create-national-id"
          label="Aadhaar or national ID (last 4 digits only)"
          value={nationalIdLast4}
          maxLength={4}
          onChange={(e) => setNationalIdLast4(e.target.value.replace(/\D/g, ""))}
          placeholder="e.g. 5678"
          error={fieldErrors.nationalIdLast4}
          fieldName="nationalIdLast4"
          validator={(val) => validateNationalIdLast4(val, false)}
          setFieldError={setFieldError}
          clearFieldError={clearFieldError}
        />
        <RoleSelect
          id="create-initial-role"
          label="Role (optional)"
          tenantId={tenantId}
          value={initialRoleCode}
          onChange={(roleCode) => { setInitialRoleCode(roleCode); clearFieldError("initialRoleCode"); }}
          hint="What this person can do. You can change it later."
        />
      </section>
      <p className="app-note">
        This form creates a general user account. To admit a student, use Add a student instead, which also places the student in a class.
      </p>

      <section className="app-form-section" aria-labelledby="create-user-scope-title">
        <h3 id="create-user-scope-title">Access scope</h3>
        <ScopeFields tenantId={tenantId} scope={scope} onChange={setScope} idPrefix="create-user" label="Create the user in" />
      </section>

      <div className="app-note">
        Legal notice: under the Indian DPDP Act 2023 &amp; UIDAI Guidelines we cannot store a full
        Aadhaar number. Only the last 4 digits are accepted.
      </div>
    </FormModal>
  );
}

export default CreateUserModal;
