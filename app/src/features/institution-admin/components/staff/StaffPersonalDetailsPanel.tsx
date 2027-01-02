import { useCallback, useEffect, useState } from "react";
import api from "../../../../services/axios";
import {
  Button,
  ErrorState,
  FormModal,
  Panel,
  PhoneField,
  SelectField,
  SkeletonText,
  TextAreaField,
  TextField,
  validatePhoneNumber,
} from "../../../../design-system/components";
import { useConfirm, useFeedback } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { useLoadStatus } from "../../../../lib/useLoadStatus";

/** Mirrors StaffPersonalDetails on the server. Emergency contact is edited in its own panel but saved back unchanged. */
export type StaffPersonalDetails = {
  dateOfBirth: string | null;
  gender: string | null;
  bloodGroup: string | null;
  fatherOrSpouseName: string | null;
  maritalStatus: string | null;
  nationality: string | null;
  personalEmail: string | null;
  personalMobile: string | null;
  addressLine1: string | null;
  addressLine2: string | null;
  city: string | null;
  stateRegion: string | null;
  postalCode: string | null;
  countryCode: string | null;
  nationalIdLast4: string | null;
  emergencyContactName: string | null;
  emergencyContactRelationship: string | null;
  emergencyContactMobile: string | null;
  allergies: string | null;
  medicalNote: string | null;
  version: number;
};

const GENDERS = [
  ["FEMALE", "Female"],
  ["MALE", "Male"],
  ["NON_BINARY", "Non-binary"],
  ["UNDISCLOSED", "Prefer not to say"],
] as const;
const BLOOD_GROUPS = ["A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-"];
const MARITAL = [
  ["SINGLE", "Single"],
  ["MARRIED", "Married"],
  ["WIDOWED", "Widowed"],
  ["DIVORCED", "Divorced"],
  ["UNDISCLOSED", "Prefer not to say"],
] as const;

const label = (list: readonly (readonly [string, string])[], value: string | null) =>
  list.find(([code]) => code === value)?.[1] ?? value ?? "";

/** Fields this form edits, with their on-screen names, for the "Save these changes?" list. */
const EDITABLE: [keyof StaffPersonalDetails, string][] = [
  ["dateOfBirth", "Date of birth"],
  ["gender", "Gender"],
  ["bloodGroup", "Blood group"],
  ["fatherOrSpouseName", "Father's or spouse's name"],
  ["maritalStatus", "Marital status"],
  ["nationality", "Nationality"],
  ["personalEmail", "Personal email"],
  ["personalMobile", "Personal mobile"],
  ["nationalIdLast4", "ID (last 4)"],
  ["addressLine1", "Address line 1"],
  ["addressLine2", "Address line 2"],
  ["city", "City"],
  ["stateRegion", "State"],
  ["postalCode", "PIN / postal code"],
  ["countryCode", "Country"],
  ["allergies", "Allergies"],
  ["medicalNote", "Medical note"],
];

/**
 * Personal details on the staff page: who they are, where they live, and health notes.
 * Only shown to roles that manage staff records (the server checks STAFF_RECORD_MANAGE and audits each view).
 * Edit asks "Save these changes?" with the list of changes before saving.
 */
export function StaffPersonalDetailsPanel({
  tenantId,
  staffId,
  refreshKey,
}: {
  tenantId: string;
  staffId: string;
  /** Change this (for example the profile version) to reload after the profile was saved elsewhere. */
  refreshKey?: string | number;
}) {
  const url = `/tenants/${tenantId}/staff/${staffId}/personal-details`;
  const notify = useFeedback();
  const { confirm, dialog } = useConfirm();
  const [details, setDetails] = useState<StaffPersonalDetails | null>(null);
  const [draft, setDraft] = useState<StaffPersonalDetails | null>(null);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [attempt, setAttempt] = useState(0);

  const load = useCallback(() => api.get<StaffPersonalDetails>(url).then((response) => response.data), [url]);
  // A retry or an outside refresh is a new load: it shows loading again until it finishes.
  const loadKey = `${url}#${attempt}#${String(refreshKey ?? "")}`;
  const { loading, error: loadError, finish } = useLoadStatus(loadKey);

  useEffect(() => {
    let active = true;
    load()
      .then((data) => {
        if (!active) return;
        setDetails(data);
        finish(loadKey);
      })
      .catch((cause) => {
        if (active) finish(loadKey, getApiErrorMessage(cause));
      });
    return () => {
      active = false;
    };
  }, [load, loadKey, finish]);

  const openEdit = async () => {
    setSaveError(null);
    setFieldErrors({});
    try {
      // Fresh copy, so an emergency contact saved a moment ago in the other panel is not overwritten.
      const fresh = await load();
      setDetails(fresh);
      setDraft(fresh);
    } catch (cause) {
      notify.error(getApiErrorMessage(cause));
    }
  };

  const set = (key: keyof StaffPersonalDetails, value: string) =>
    setDraft((current) => (current ? { ...current, [key]: value } : current));

  const save = async () => {
    if (!draft || !details) return;
    const problems: Record<string, string> = {};
    const mobileProblem = validatePhoneNumber(draft.personalMobile ?? "", false);
    if (mobileProblem) problems.personalMobile = mobileProblem;
    if (draft.nationalIdLast4 && !/^[0-9A-Za-z]{4}$/.test(draft.nationalIdLast4))
      problems.nationalIdLast4 = "Enter only the last 4 letters or digits of the ID.";
    if (draft.postalCode && !/^[0-9A-Za-z -]{3,12}$/.test(draft.postalCode))
      problems.postalCode = "Enter a PIN or postal code of 3 to 12 letters or digits.";
    if (draft.countryCode && !/^[A-Za-z]{2}$/.test(draft.countryCode))
      problems.countryCode = "Use the two-letter country code, for example IN.";
    setFieldErrors(problems);
    if (Object.keys(problems).length) return;

    const changes = EDITABLE.filter(([key]) => (draft[key] ?? "") !== (details[key] ?? "")).map(([, name]) => name);
    if (changes.length === 0) {
      setDraft(null);
      return;
    }
    const ok = await confirm({
      title: "Save these changes?",
      message: `You changed: ${changes.join(", ")}.`,
      confirmLabel: "Save changes",
      confirmTone: "primary",
    });
    if (!ok) return;
    try {
      const body = { ...draft, countryCode: draft.countryCode ? draft.countryCode.toUpperCase() : "" };
      const response = await api.put<StaffPersonalDetails>(url, body, {
        headers: { "If-Match": `"${details.version}"` },
      });
      setDetails(response.data);
      setDraft(null);
      notify.success("Personal details saved.");
    } catch (cause) {
      setSaveError(getApiErrorMessage(cause));
    }
  };

  const show = (value: string | null | undefined) => value || "Not given";
  const address = details
    ? [details.addressLine1, details.addressLine2, details.city, details.stateRegion, details.postalCode, details.countryCode]
        .filter(Boolean)
        .join(", ")
    : "";

  return (
    <Panel
      title="Personal details"
      description="Only people who manage staff records can see this."
      action={
        !loading && !loadError ? (
          <Button variant="secondary" onClick={() => void openEdit()}>
            Edit personal details
          </Button>
        ) : undefined
      }
    >
      {loading ? (
        <div role="status" aria-busy="true" aria-label="Loading personal details">
          <SkeletonText lines={4} />
        </div>
      ) : loadError || !details ? (
        <ErrorState
          title="Could not load personal details"
          message={loadError}
          action={
            <Button variant="secondary" size="sm" onClick={() => setAttempt((n) => n + 1)}>
              Try again
            </Button>
          }
        />
      ) : (
        <dl className="app-definition-grid app-form">
          <div><dt>Date of birth</dt><dd>{show(details.dateOfBirth)}</dd></div>
          <div><dt>Gender</dt><dd>{show(label(GENDERS, details.gender))}</dd></div>
          <div><dt>Blood group</dt><dd>{show(details.bloodGroup)}</dd></div>
          <div><dt>Father's or spouse's name</dt><dd>{show(details.fatherOrSpouseName)}</dd></div>
          <div><dt>Marital status</dt><dd>{show(label(MARITAL, details.maritalStatus))}</dd></div>
          <div><dt>Nationality</dt><dd>{show(details.nationality)}</dd></div>
          <div><dt>Personal email</dt><dd>{show(details.personalEmail)}</dd></div>
          <div><dt>Personal mobile</dt><dd>{show(details.personalMobile)}</dd></div>
          <div><dt>ID (last 4)</dt><dd>{details.nationalIdLast4 ? `•••• ${details.nationalIdLast4}` : "Not given"}</dd></div>
          <div><dt>Address</dt><dd>{show(address)}</dd></div>
          <div><dt>Allergies</dt><dd>{show(details.allergies)}</dd></div>
          <div><dt>Medical note</dt><dd>{show(details.medicalNote)}</dd></div>
        </dl>
      )}
      {dialog}
      <FormModal
        isOpen={draft !== null}
        onClose={() => setDraft(null)}
        title="Edit personal details"
        description="Leave a field empty if you do not know it. Salary and bank are on the Salary tab."
        submitLabel="Save"
        onSubmit={save}
        error={saveError}
      >
        {draft && (
          <>
            <h3 className="app-section-title">About</h3>
            <div className="app-form-grid">
              <TextField id="pd-dob" label="Date of birth" type="date" value={draft.dateOfBirth ?? ""} onChange={(e) => set("dateOfBirth", e.target.value)} />
              <SelectField id="pd-gender" label="Gender" value={draft.gender ?? ""} onChange={(e) => set("gender", e.target.value)}>
                <option value="">Not given</option>
                {GENDERS.map(([code, name]) => <option key={code} value={code}>{name}</option>)}
              </SelectField>
              <SelectField id="pd-blood" label="Blood group" value={draft.bloodGroup ?? ""} onChange={(e) => set("bloodGroup", e.target.value)}>
                <option value="">Not given</option>
                {BLOOD_GROUPS.map((group) => <option key={group} value={group}>{group}</option>)}
              </SelectField>
              <TextField id="pd-family" label="Father's or spouse's name" maxLength={150} value={draft.fatherOrSpouseName ?? ""} onChange={(e) => set("fatherOrSpouseName", e.target.value)} />
              <SelectField id="pd-marital" label="Marital status" value={draft.maritalStatus ?? ""} onChange={(e) => set("maritalStatus", e.target.value)}>
                <option value="">Not given</option>
                {MARITAL.map(([code, name]) => <option key={code} value={code}>{name}</option>)}
              </SelectField>
              <TextField id="pd-nationality" label="Nationality" maxLength={80} value={draft.nationality ?? ""} onChange={(e) => set("nationality", e.target.value)} placeholder="For example, Indian" />
              <TextField id="pd-id" label="ID (last 4 only)" maxLength={4} value={draft.nationalIdLast4 ?? ""} error={fieldErrors.nationalIdLast4} onChange={(e) => set("nationalIdLast4", e.target.value)} hint="Never the full Aadhaar or ID number." />
            </div>
            <h3 className="app-section-title">Contact</h3>
            <div className="app-form-grid">
              <TextField id="pd-email" label="Personal email" type="email" maxLength={254} value={draft.personalEmail ?? ""} onChange={(e) => set("personalEmail", e.target.value)} />
              <PhoneField id="pd-mobile" label="Personal mobile" value={draft.personalMobile ?? ""} error={fieldErrors.personalMobile} onChange={(e) => set("personalMobile", e.target.value)} />
            </div>
            <h3 className="app-section-title">Address</h3>
            <div className="app-form-grid">
              <TextField id="pd-line1" label="Address line 1" maxLength={200} value={draft.addressLine1 ?? ""} onChange={(e) => set("addressLine1", e.target.value)} placeholder="House, street" />
              <TextField id="pd-line2" label="Address line 2" maxLength={200} value={draft.addressLine2 ?? ""} onChange={(e) => set("addressLine2", e.target.value)} placeholder="Area, landmark" />
              <TextField id="pd-city" label="City" maxLength={100} value={draft.city ?? ""} onChange={(e) => set("city", e.target.value)} />
              <TextField id="pd-state" label="State" maxLength={100} value={draft.stateRegion ?? ""} onChange={(e) => set("stateRegion", e.target.value)} />
              <TextField id="pd-postal" label="PIN / postal code" maxLength={12} value={draft.postalCode ?? ""} error={fieldErrors.postalCode} onChange={(e) => set("postalCode", e.target.value)} />
              <TextField id="pd-country" label="Country (2 letters)" maxLength={2} value={draft.countryCode ?? ""} error={fieldErrors.countryCode} onChange={(e) => set("countryCode", e.target.value)} placeholder="IN" />
            </div>
            <h3 className="app-section-title">Health</h3>
            <div className="app-form-grid">
              <TextAreaField id="pd-allergies" label="Allergies" rows={2} maxLength={500} value={draft.allergies ?? ""} onChange={(e) => set("allergies", e.target.value)} />
              <TextAreaField id="pd-medical" label="Medical note" rows={2} maxLength={1000} value={draft.medicalNote ?? ""} onChange={(e) => set("medicalNote", e.target.value)} />
            </div>
          </>
        )}
      </FormModal>
    </Panel>
  );
}
