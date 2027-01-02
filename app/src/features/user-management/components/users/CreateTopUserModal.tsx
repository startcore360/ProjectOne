import { useEffect, useState } from "react";
import { institutionService } from "../../../institution-admin/api/institutionService";
import {
  FormModal,
  PhoneField,
  SelectField,
  TextField,
  validateEmail,
  validatePhoneNumber,
  validateRequired,
} from "../../../../design-system/components";
import { useFormErrors } from "../../../../hooks";
import {
  userManagementService,
  type TopUserResponse,
  type TopUserRoleCode,
} from "../../api/userManagementService";

export interface CreateTopUserModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onCreated: (topUser: TopUserResponse) => void;
}

export function CreateTopUserModal({
  tenantId,
  isOpen,
  onClose,
  onCreated,
}: CreateTopUserModalProps) {
  // A school has a Principal (the School Principal role under Users & roles), not a Vice Chancellor.
  const [isSchoolTenant, setIsSchoolTenant] = useState(false);
  const [roleCode, setRoleCode] = useState<TopUserRoleCode>("VICE_CHANCELLOR");
  useEffect(() => {
    let active = true;
    Promise.resolve()
      .then(() => institutionService.getHierarchy(tenantId))
      .then((h) => {
        if (!active || h?.tenantType !== "STANDALONE_SCHOOL") return;
        setIsSchoolTenant(true);
        setRoleCode((current) => (current === "VICE_CHANCELLOR" ? "MANAGEMENT" : current));
      })
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [tenantId]);
  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [mobile, setMobile] = useState("");
  const { fieldErrors, formError, setFieldErrors, setFieldError, clearFieldError, clearAll, handleApiError } = useFormErrors();

  const reset = () => {
    // The form stays mounted, so a school must go back to a role it can have (BC-2).
    setRoleCode(isSchoolTenant ? "MANAGEMENT" : "VICE_CHANCELLOR");
    setDisplayName("");
    setEmail("");
    setMobile("");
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
    const mobileProblem = validatePhoneNumber(mobile, false);
    if (mobileProblem) problems.mobile = mobileProblem;
    if (Object.keys(problems).length > 0) {
      setFieldErrors(problems);
      return;
    }
    try {
      const { data } = await userManagementService.createTopUser(tenantId, {
        roleCode,
        displayName,
        email,
        mobile: mobile ? mobile : undefined,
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
      title="Create governance or top user"
      description="Create executive leadership and governance accounts for this organisation."
      submitLabel="Create governance account"
      onSubmit={handleSubmit}
      error={formError}
    >
      <SelectField
        id="top-role-select"
        label="Governance role"
        value={roleCode}
        onChange={(e) => {
          setRoleCode(e.target.value as TopUserRoleCode);
          clearAll();
        }}
        options={[
          ...(isSchoolTenant ? [] : [{ value: "VICE_CHANCELLOR", label: "Vice Chancellor (academic and executive head)" }]),
          { value: "GOVERNING_BODY_APPROVER", label: "Governing Body Approver" },
          { value: "MANAGEMENT", label: "Management or trustee" },
          { value: "DATA_PROTECTION_CONTACT", label: "Data Protection Officer" },
        ]}
      />

      <TextField
        id="top-user-name"
        label="Full name"
        required
        maxLength={150}
        value={displayName}
        onChange={(e) => setDisplayName(e.target.value)}
        placeholder="e.g. Prof. Suresh Chandra"
        fieldName="displayName"
        error={fieldErrors.displayName}
        setFieldError={setFieldError}
        clearFieldError={clearFieldError}
      />

      <TextField
        id="top-user-email"
        label="Email address"
        type="email"
        required
        maxLength={254}
        value={email}
        onChange={(e) => setEmail(e.target.value)}
        placeholder="e.g. vc@northbridge.edu.in"
        fieldName="email"
        error={fieldErrors.email}
        setFieldError={setFieldError}
        clearFieldError={clearFieldError}
      />

      <PhoneField
        id="top-user-mobile"
        label="Mobile number"
        value={mobile}
        onChange={(e) => {
          setMobile(e.target.value);
          clearFieldError("mobile");
        }}
        fieldName="mobile"
        error={fieldErrors.mobile}
        setFieldError={setFieldError}
        clearFieldError={clearFieldError}
      />

      <div className="app-note">
        <strong>Good to know</strong>
        <ul>
          <li>The person must set up two-step login the first time they sign in.</li>
          <li>You cannot create an account for yourself.</li>
          <li>Management and Governing Body Approver are governance roles. {isSchoolTenant ? "The Data Protection Officer is a staff role. The School Principal is given under Users & roles." : "Vice Chancellor and Data Protection Officer are staff roles."}</li>
        </ul>
      </div>
    </FormModal>
  );
}

export default CreateTopUserModal;
