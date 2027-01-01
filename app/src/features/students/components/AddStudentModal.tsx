import { type FormEvent, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import {
  Form,
  Button,
  EmptyState,
  Modal,
  Notice,
  SelectField,
  TextField,
  PhoneField,
  validatePhoneNumber,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import {
  institutionService,
  type AcademicSessionItem,
  type InstitutionItem,
  type SchoolClassItem,
  type SectionItem,
} from "../../institution-admin/api/institutionService";
import { studentApi, type NewLogin } from "../api/studentApi";
import { NewLogins } from "./NewLogins";
import { getLocalDateString } from "../../../utils/dateUtils";

/** The server refuses a date of birth more than 100 years ago, in the future, or on/after the admission date. */
function dateOfBirthBounds(admissionDate: string): { min: string; max: string } {
  const today = new Date();
  const oldest = new Date(today.getFullYear() - 100, today.getMonth(), today.getDate());
  let max = getLocalDateString(today);
  if (admissionDate) {
    const [y, m, d] = admissionDate.split("-").map(Number);
    const dayBefore = getLocalDateString(new Date(y, m - 1, d - 1));
    if (dayBefore < max) max = dayBefore;
  }
  return { min: getLocalDateString(oldest), max };
}


/** The relationships the server stores, the same list as "Add guardian". */
const RELATIONS = [
  { value: "Father", label: "Father" },
  { value: "Mother", label: "Mother" },
  { value: "Guardian", label: "Legal guardian" },
  { value: "LOCAL_SPONSOR", label: "Local sponsor" },
  { value: "Other", label: "Other" },
];

const emptyForm = {
  fullName: "",
  sectionId: "",
  dateOfBirth: "",
  admissionDate: "",
  rollNumber: "",
  admissionNumber: "",
  guardianName: "",
  guardianRelation: "Father",
  guardianMobile: "",
  guardianEmail: "",
};

/**
 * Add one student by hand: the way to fix a row a bulk file missed, or to admit a single child.
 * The class/section choice also decides the academic year (a section belongs to one year), so the
 * person never has to pick a year separately. A guardian is optional and is linked right after the
 * student is created.
 */
export function AddStudentModal({
  tenantId,
  isOpen,
  onClose,
  onCreated,
}: {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onCreated: () => void;
}) {
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [loadingSetup, setLoadingSetup] = useState(false);
  const [form, setForm] = useState(emptyForm);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  // Sign-ins made by this save. Shown once, because the password is kept nowhere the admin can read it later.
  const [logins, setLogins] = useState<NewLogin[] | null>(null);

  // The X or Escape on the sign-in step asks first: a click must not lose passwords that are shown only once.
  const [askClose, setAskClose] = useState(false);

  // Every way of closing also forgets the one-time sign-in details, so the next "Add a student" starts empty.
  const closeAndForget = () => {
    setLogins(null);
    setAskClose(false);
    onClose();
  };

  useEffect(() => {
    if (!isOpen) return;
    let active = true;
    setForm(emptyForm);
    setError("");
    setLogins(null);
    setAskClose(false);
    institutionService
      .listInstitutions(tenantId)
      .then((res) => {
        if (active) setInstitutions(res.items ?? []);
      })
      .catch((err) => {
        if (active) setError(getApiErrorMessage(err));
      });
    return () => {
      active = false;
    };
  }, [isOpen, tenantId]);

  useEffect(() => {
    if (!isOpen || !institutionId) {
      setClasses([]);
      setSections([]);
      setSessions([]);
      return;
    }
    let active = true;
    setLoadingSetup(true);
    Promise.all([
      institutionService
        .listSchoolClasses(tenantId, institutionId)
        .catch(() => [] as SchoolClassItem[]),
      institutionService.listSections(tenantId, institutionId).catch(() => [] as SectionItem[]),
      institutionService
        .listAcademicSessions(tenantId, institutionId)
        .catch(() => [] as AcademicSessionItem[]),
    ])
      .then(([c, s, a]) => {
        if (active) {
          setClasses(c);
          setSections(s);
          setSessions(a);
        }
      })
      .finally(() => {
        if (active) setLoadingSetup(false);
      });
    return () => {
      active = false;
    };
  }, [isOpen, tenantId, institutionId]);

  const choices = useMemo(
    () =>
      sections
        .filter((section) => section.status === "ACTIVE" && section.classId)
        .map((section) => {
          const className =
            classes.find((item) => item.classId === section.classId)?.className ?? "Class";
          const year = sessions.find(
            (item) => item.academicSessionId === section.academicSessionId,
          )?.sessionLabel;
          return {
            section,
            label: `${className} – Section ${section.sectionName}${year ? ` (${year})` : ""}`,
          };
        })
        .sort((a, b) => a.label.localeCompare(b.label, undefined, { numeric: true })),
    [sections, classes, sessions],
  );

  const chosenSession = sessions.find(
    (item) =>
      item.academicSessionId ===
      choices.find((choice) => choice.section.sectionId === form.sectionId)?.section.academicSessionId,
  );

  const set = (key: keyof typeof emptyForm, value: string) =>
    setForm((current) => ({ ...current, [key]: value }));

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setError("");
    const chosen = choices.find((item) => item.section.sectionId === form.sectionId)?.section;
    if (!institutionId || !chosen || !form.fullName.trim()) {
      setError("Enter the student's name and choose a class and section.");
      return;
    }
    const wantsGuardian = form.guardianName.trim() || form.guardianMobile.trim();
    if (wantsGuardian && (!form.guardianName.trim() || !form.guardianMobile.trim())) {
      setError(
        "To add a guardian, enter both their name and mobile number, or leave the guardian section empty.",
      );
      return;
    }
    const guardianMobileProblem = validatePhoneNumber(form.guardianMobile, false);
    if (guardianMobileProblem) {
      setError(`Guardian's mobile number: ${guardianMobileProblem}`);
      return;
    }
    setSaving(true);
    try {
      const body = {
        institutionId,
        fullName: form.fullName.trim(),
        sectionId: chosen.sectionId,
        academicSessionId: chosen.academicSessionId,
        dateOfBirth: form.dateOfBirth || undefined,
        admissionDate: form.admissionDate || undefined,
        rollNumber: form.rollNumber.trim() || undefined,
        admissionNumber: form.admissionNumber.trim() || undefined,
      };
      // With a guardian, the student, the guardian's sign-in and the link are saved together: if any step
      // fails nothing is saved, so there is never a half-added family to clean up.
      let made: NewLogin[] = [];
      if (wantsGuardian) {
        const { data } = await studentApi.createWithGuardian(tenantId, body, {
          fullName: form.guardianName.trim(),
          relationship: form.guardianRelation,
          mobile: form.guardianMobile.trim(),
          email: form.guardianEmail.trim() || undefined,
        });
        made = data.newLogins ?? [];
      } else {
        const { data } = await studentApi.create(tenantId, body);
        if (data.temporaryPassword) {
          made = [
            { name: data.fullName, role: "Student", signInName: data.studentCode, temporaryPassword: data.temporaryPassword },
          ];
        }
      }
      onCreated();
      if (made.length > 0) setLogins(made);
      else onClose();
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={logins ? () => setAskClose(true) : closeAndForget}
      closeOnBackdrop={!logins}
      title={logins ? "Student added" : "Add a student"}
      description={logins ? "Hand over the sign-in details below." : "Add one student and, if you like, their guardian. Use this for a student a file missed."}
      size="lg"
    >
      {logins ? (
        <>
          {askClose && (
            <Notice tone="warning" inline title="Have you copied these passwords?">
              They cannot be shown again after you close.
              <span className="app-inline-actions">
                <Button type="button" variant="secondary" size="sm" onClick={() => setAskClose(false)}>
                  Keep this open
                </Button>
                <Button type="button" variant="danger" size="sm" onClick={closeAndForget}>
                  Close anyway
                </Button>
              </span>
            </Notice>
          )}
          <NewLogins logins={logins} onDone={closeAndForget} />
        </>
      ) : (
      <Form className="app-form" onSubmit={submit}>
        {error && <Notice tone="danger">{error}</Notice>}
        <div className="app-form-grid">
          <InstitutionPicker
            id="add-student-institution"
            institutions={institutions}
            value={institutionId}
            onChange={setInstitutionId}
          />
          {institutionId && !loadingSetup && choices.length === 0 ? (
            <div className="app-form-grid__full">
              <EmptyState
                title="No class or section yet"
                description="A student needs a class and section. Create them first, then come back."
                action={
                  <Link to="/admin/setup/structure?tab=classes">
                    <Button type="button">Create classes and sections</Button>
                  </Link>
                }
              />
            </div>
          ) : (
            <>
              <TextField
                id="add-student-name"
                label="Student's full name"
                required
                maxLength={150}
                value={form.fullName}
                onChange={(e) => set("fullName", e.target.value)}
                placeholder="For example, Asha Rao"
              />
              <SelectField
                id="add-student-section"
                label="Class and section"
                required
                value={form.sectionId}
                onChange={(e) => set("sectionId", e.target.value)}
                disabled={!institutionId || loadingSetup}
              >
                <option value="">{loadingSetup ? "Loading…" : "Choose a class and section"}</option>
                {choices.map((item) => (
                  <option key={item.section.sectionId} value={item.section.sectionId}>
                    {item.label}
                  </option>
                ))}
              </SelectField>
              {/* UX-44: say before saving that this class gives each new student their own sign-in. */}
              {classes.find((item) => item.classId === choices.find((choice) => choice.section.sectionId === form.sectionId)?.section.classId)?.studentLoginEnabled && (
                <p className="eds-field__hint">
                  Student sign-in is on for this class, so a sign-in is created for this student. Its one-time details are shown after you add them.
                </p>
              )}
            </>
          )}
        </div>
        {institutionId && choices.length > 0 && (
          <>
            <details className="app-more-fields">
              <summary>More student details (optional)</summary>
              <div className="app-form-grid">
                <TextField
                  id="add-student-dob"
                  label="Date of birth"
                  type="date"
                  min={dateOfBirthBounds(form.admissionDate).min}
                  max={dateOfBirthBounds(form.admissionDate).max}
                  value={form.dateOfBirth}
                  onChange={(e) => set("dateOfBirth", e.target.value)}
                />
                <TextField
                  id="add-student-admission-date"
                  label="Admission date"
                  type="date"
                  min={chosenSession?.startDate || undefined}
                  max={chosenSession?.endDate || undefined}
                  value={form.admissionDate}
                  onChange={(e) => set("admissionDate", e.target.value)}
                  hint="Leave empty to use today's date."
                />
                <TextField
                  id="add-student-roll"
                  label="Roll number (optional)"
                  maxLength={20}
                  value={form.rollNumber}
                  onChange={(e) => set("rollNumber", e.target.value)}
                />
                <TextField
                  id="add-student-admission-no"
                  label="Admission number (optional)"
                  maxLength={40}
                  value={form.admissionNumber}
                  onChange={(e) => set("admissionNumber", e.target.value)}
                  hint="Leave empty to create it automatically. It is also the student's sign-in name."
                />
              </div>
            </details>
            <h3 className="app-form-section__title">Guardian (optional)</h3>
            <div className="app-form-grid">
              <TextField
                id="add-student-guardian-name"
                label="Guardian's name"
                maxLength={150}
                required={Boolean(form.guardianMobile.trim())}
                value={form.guardianName}
                onChange={(e) => set("guardianName", e.target.value)}
              />
              <SelectField
                id="add-student-guardian-relation"
                label="Relationship"
                value={form.guardianRelation}
                onChange={(e) => set("guardianRelation", e.target.value)}
              >
                {RELATIONS.map((item) => (
                  <option key={item.value} value={item.value}>
                    {item.label}
                  </option>
                ))}
              </SelectField>
              {/* Same phone field as every other form: pick the country, then type the number. */}
              <PhoneField
                id="add-student-guardian-mobile"
                label="Guardian's mobile number"
                value={form.guardianMobile}
                onChange={(e) => set("guardianMobile", e.target.value)}
                required={Boolean(form.guardianName)}
              />
              <TextField
                id="add-student-guardian-email"
                label="Guardian's email"
                type="email"
                value={form.guardianEmail}
                onChange={(e) => set("guardianEmail", e.target.value)}
                hint="Needed the first time, so the guardian can sign in. Not needed if this mobile number is already a guardian here."
              />
            </div>
          </>
        )}
        <footer className="app-modal__footer">
          <Button type="button" variant="secondary" onClick={closeAndForget} disabled={saving}>
            Cancel
          </Button>
          <Button type="submit" busy={saving} disabled={!institutionId || choices.length === 0}>
            Add student
          </Button>
        </footer>
      </Form>
      )}
    </Modal>
  );
}

export default AddStudentModal;
