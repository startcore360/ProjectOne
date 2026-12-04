import { useEffect, useState, type FormEvent } from "react";
import { Button, CheckboxField, Modal, Notice, SelectField, TextField } from "../../../../design-system/components";
import { useFormErrors } from "../../../../hooks";
import { IdFormatField } from "../IdFormatField";
import { suggestInstitutionCode } from "../../lib/idFormat";
import {
  institutionService,
  type InstitutionItem,
  type InstitutionType,
} from "../../api/institutionService";

type TenantKind = "STANDALONE_SCHOOL" | "STANDALONE_COLLEGE" | "UNIVERSITY_GROUP" | null;

const ALL_KIND_OPTIONS: Array<{ value: InstitutionType; label: string }> = [
  { value: "COLLEGE", label: "College" },
  { value: "SCHOOL", label: "School" },
];

/** A tenant registered as a School or College may only create that one institution kind - only
 *  UNIVERSITY_GROUP (a university tenant has no institution row of its own) may create either.
 *  Before this, the kind dropdown always offered both regardless of the tenant's own type, which
 *  the backend (InstitutionService.createDraft) now rejects for a mismatched STANDALONE_* tenant. */
function kindOptionsFor(tenantType: TenantKind): Array<{ value: InstitutionType; label: string }> {
  if (tenantType === "STANDALONE_SCHOOL") return ALL_KIND_OPTIONS.filter((o) => o.value === "SCHOOL");
  if (tenantType === "STANDALONE_COLLEGE") return ALL_KIND_OPTIONS.filter((o) => o.value === "COLLEGE");
  return ALL_KIND_OPTIONS;
}

export interface CreateInstitutionModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onCreated: (newInst: InstitutionItem) => void;
}

export function CreateInstitutionModal({
  tenantId,
  isOpen,
  onClose,
  onCreated,
}: CreateInstitutionModalProps) {
  const [instType, setInstType] = useState<InstitutionType>("COLLEGE");
  const [tenantType, setTenantType] = useState<TenantKind>(null);
  const [instCode, setInstCode] = useState("");
  const [codeEdited, setCodeEdited] = useState(false);
  const [instName, setInstName] = useState("");
  const [externalUni, setExternalUni] = useState(false);
  const [addressLine, setAddressLine] = useState("");
  const [city, setCity] = useState("");
  const [stateName, setStateName] = useState("");
  const [postalCode, setPostalCode] = useState("");
  const [principalEmail, setPrincipalEmail] = useState("");
  const [studentIdFormat, setStudentIdFormat] = useState("{INST}-{YYYY}-{SEQ:4}");
  const [staffIdFormat, setStaffIdFormat] = useState("");
  const [submitting, setSubmitting] = useState(false);

  const {
    fieldErrors,
    formError,
    handleApiError,
    clearFieldError,
    clearAll,
    setFormError,
    setFieldError,
  } = useFormErrors();

  const kindOptions = kindOptionsFor(tenantType);

  useEffect(() => {
    if (!isOpen) return;
    let active = true;
    institutionService.getHierarchy(tenantId)
      .then((hierarchy) => {
        if (!active) return;
        const kind = hierarchy.tenantType as TenantKind;
        setTenantType(kind);
        const options = kindOptionsFor(kind);
        if (options.length === 1) setInstType(options[0].value);
      })
      .catch(() => {
        // Leave tenantType null: the dropdown falls back to showing both kinds, and the backend
        // still enforces the real rule either way - this lookup is only a UI convenience.
      });
    return () => { active = false; };
  }, [isOpen, tenantId]);

  const resetForm = () => {
    setInstType(kindOptionsFor(tenantType)[0]?.value ?? "COLLEGE");
    setInstCode("");
    setCodeEdited(false);
    setInstName("");
    setExternalUni(false);
    setAddressLine("");
    setCity("");
    setStateName("");
    setPostalCode("");
    setPrincipalEmail("");
    setStudentIdFormat("{INST}-{YYYY}-{SEQ:4}");
    setStaffIdFormat("");
    clearAll();
  };

  const handleCreate = async (e: FormEvent) => {
    e.preventDefault();
    // Client-side required check
    if (!instCode.trim() || !instName.trim() || !studentIdFormat.trim()) {
      setFormError("Please fill in the short code, the name and how student IDs should look.");
      return;
    }
    setSubmitting(true);
    clearAll();
    try {
      const res = await institutionService.createDraftInstitution(tenantId, {
        institutionCode: instCode.trim(),
        institutionName: instName.trim(),
        institutionType: instType,
        externalUniversityMode: externalUni,
        addressLine: addressLine.trim() || undefined,
        city: city.trim() || undefined,
        stateName: stateName.trim() || undefined,
        postalCode: postalCode.trim() || undefined,
        principalInviteEmail: principalEmail.trim() || undefined,
        studentIdFormat: studentIdFormat.trim(),
        staffIdFormat: staffIdFormat.trim() || undefined,
      });
      resetForm();
      onCreated(res);
      onClose();
    } catch (err: unknown) {
      handleApiError(err);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={() => {
        resetForm();
        onClose();
      }}
      title="Register institution (Draft)"
      titleId="modal-title"
      description="A new institution starts as a draft and goes live once the Vice Chancellor approves it."
      size="md"
    >
      {formError && (
        <div style={{ marginBottom: "var(--space-4)" }}>
          <Notice tone="danger">{formError}</Notice>
        </div>
      )}

      <form onSubmit={handleCreate}>
        <div className="app-form-grid" style={{ marginBottom: "var(--space-3)" }}>
          <SelectField
            id="inst-type"
            label="Institution kind"
            required
            disabled={kindOptions.length === 1}
            value={instType}
            onChange={(e) => setInstType(e.target.value as InstitutionType)}
            options={kindOptions}
            error={fieldErrors.institutionType}
            hint={
              tenantType === "STANDALONE_SCHOOL"
                ? "This tenant is registered as a School, so only School institutions can be created."
                : tenantType === "STANDALONE_COLLEGE"
                  ? "This tenant is registered as a College, so only College institutions can be created."
                  : undefined
            }
          />

          <TextField
            id="inst-code"
            label="Short code"
            required
            value={instCode}
            onChange={(e) => { setInstCode(e.target.value.toUpperCase()); setCodeEdited(true); clearFieldError("institutionCode"); }}
            placeholder="e.g. NBC-01"
            hint="Used inside student and staff IDs. We suggest one from the name; change it if you like."
            fieldName="institutionCode"
            error={fieldErrors.institutionCode}
            setFieldError={setFieldError}
            clearFieldError={clearFieldError}
          />
        </div>

        <div style={{ marginBottom: "var(--space-3)" }}>
          <TextField
            id="inst-name"
            label="Institution name"
            required
            value={instName}
            onChange={(e) => {
              setInstName(e.target.value);
              if (!codeEdited) setInstCode(suggestInstitutionCode(e.target.value));
              clearFieldError("institutionName");
            }}
            placeholder="e.g. Northbridge College of Engineering"
            fieldName="institutionName"
            error={fieldErrors.institutionName}
            setFieldError={setFieldError}
            clearFieldError={clearFieldError}
          />
        </div>


        <div style={{ marginBottom: "var(--space-3)" }}>
          <IdFormatField
            id="inst-student-id-format"
            kind="student"
            label="Student ID style"
            required
            value={studentIdFormat}
            onChange={(pattern) => { setStudentIdFormat(pattern); clearFieldError("studentIdFormat"); }}
            institutionCode={instCode.trim()}
            error={fieldErrors.studentIdFormat}
          />
        </div>
        <div style={{ marginBottom: "var(--space-3)" }}>
          <IdFormatField
            id="inst-staff-id-format"
            kind="staff"
            label="Staff ID style (optional)"
            value={staffIdFormat}
            onChange={(pattern) => { setStaffIdFormat(pattern); clearFieldError("staffIdFormat"); }}
            institutionCode={instCode.trim()}
            error={fieldErrors.staffIdFormat}
          />
        </div>
        <div style={{ marginBottom: "var(--space-3)" }}>
          <TextField
            id="inst-address"
            label="Primary Address"
            value={addressLine}
            onChange={(e) => { setAddressLine(e.target.value); clearFieldError("addressLine"); }}
            placeholder="Campus address"
            error={fieldErrors.addressLine}
          />
        </div>

        <div
          className="app-form-grid"
          style={{
            gridTemplateColumns: "repeat(auto-fit, minmax(140px, 1fr))",
            marginBottom: "var(--space-3)",
          }}
        >
          <TextField
            id="inst-city"
            label="City"
            value={city}
            onChange={(e) => { setCity(e.target.value); clearFieldError("city"); }}
            placeholder="Bengaluru"
            error={fieldErrors.city}
          />
          <TextField
            id="inst-state"
            label="State"
            value={stateName}
            onChange={(e) => { setStateName(e.target.value); clearFieldError("stateName"); }}
            placeholder="Karnataka"
            error={fieldErrors.stateName}
          />
          <TextField
            id="inst-postal"
            label="Postal Code"
            value={postalCode}
            onChange={(e) => { setPostalCode(e.target.value); clearFieldError("postalCode"); }}
            placeholder="560001"
            error={fieldErrors.postalCode}
          />
        </div>

        <div style={{ marginBottom: "var(--space-4)" }}>
          <TextField
            id="inst-principal"
            label="Principal / Head Email"
            type="email"
            value={principalEmail}
            onChange={(e) => { setPrincipalEmail(e.target.value); clearFieldError("principalInviteEmail"); }}
            placeholder="principal@northbridge.edu.in"
            fieldName="principalInviteEmail"
            error={fieldErrors.principalInviteEmail}
            setFieldError={setFieldError}
            clearFieldError={clearFieldError}
          />
        </div>

        <div style={{ marginBottom: "var(--space-4)" }}>
          <CheckboxField
            id="inst-external-uni"
            checked={externalUni}
            onChange={(e) => setExternalUni(e.target.checked)}
            label="External University Affiliation Mode (Operates under outside syllabus body)"
          />
        </div>

        <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)" }}>
          <Button
            variant="secondary"
            onClick={() => {
              resetForm();
              onClose();
            }}
            disabled={submitting}
          >
            Cancel
          </Button>
          <Button type="submit" busy={submitting}>
            Submit &amp; create draft
          </Button>
        </div>
      </form>
    </Modal>
  );
}

export default CreateInstitutionModal;
