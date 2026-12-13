import { useState } from "react";
import { FormModal, SelectField, TextField } from "../../../../design-system/components";
import { useFormErrors } from "../../../../hooks";
import { institutionService, type SubjectItem } from "../../api/institutionService";

type Props = {
  tenantId: string;
  institutionId: string;
  subject: SubjectItem;
  /** Every subject of the school, so a clash shows under the field before anything is sent. */
  subjects: SubjectItem[];
  onClose: () => void;
  onSaved: () => void | Promise<void>;
};

const CODE_PATTERN = /^[A-Z0-9_.-]{2,20}$/;
const CATEGORY_OPTIONS: { value: SubjectItem["category"]; label: string }[] = [
  { value: "COMPULSORY", label: "Compulsory" },
  { value: "OPTIONAL", label: "Optional" },
  { value: "LANGUAGE", label: "Language" },
];

/**
 * WHAT: edit one subject's name, short code, category and credits.
 * HOW: the same checks as "Create subject" (name 2-200 letters, code 2-20 capitals/digits, no second active subject
 * with the same name, no code used twice), sent with the subject's row version. The server repeats every check; a
 * clash it finds (409) lands under the field it names, and "changed by someone else" shows above the form.
 * WHY: a typo in a subject must be fixable without archiving it and creating a new one.
 */
export function SubjectEditModal({ tenantId, institutionId, subject, subjects, onClose, onSaved }: Props) {
  const [name, setName] = useState(subject.subjectName);
  const [code, setCode] = useState(subject.subjectCode);
  const [category, setCategory] = useState<SubjectItem["category"]>(subject.category ?? "COMPULSORY");
  const [credits, setCredits] = useState(subject.credits == null ? "" : String(subject.credits));
  const { fieldErrors, formError, setFieldError, clearFieldError, handleApiError, setFormError, clearAll } = useFormErrors();

  const others = subjects.filter((item) => item.subjectId !== subject.subjectId);

  const validate = (): boolean => {
    let ok = true;
    const trimmedName = name.trim();
    const upperCode = code.trim().toUpperCase();
    if (trimmedName.length < 2 || trimmedName.length > 200) {
      setFieldError("subjectName", "Enter a subject name of 2 to 200 letters.");
      ok = false;
    } else if (
      others.some((item) => item.status === "ACTIVE" && item.subjectName.trim().toLowerCase() === trimmedName.toLowerCase())
    ) {
      setFieldError("subjectName", `A subject named "${trimmedName}" already exists. Use a different name.`);
      ok = false;
    }
    if (!CODE_PATTERN.test(upperCode)) {
      setFieldError("subjectCode", "Subject code must be 2 to 20 letters or numbers, for example MATH.");
      ok = false;
    } else if (others.some((item) => item.subjectCode === upperCode)) {
      setFieldError("subjectCode", `The code ${upperCode} is already used by another subject.`);
      ok = false;
    }
    if (credits.trim()) {
      // app.subject.credits is numeric(4,1) and never negative.
      if (!/^\d{1,3}(\.\d)?$/.test(credits.trim())) {
        setFieldError("credits", "Credits must be a number from 0 to 999.9, with at most one decimal place.");
        ok = false;
      }
    }
    return ok;
  };

  const save = async () => {
    clearAll();
    if (!validate()) return;
    if (!subject.rowVersion) {
      setFormError("The current version of this subject is unavailable. Reload the page and try again.");
      return;
    }
    try {
      await institutionService.updateSubject(tenantId, institutionId, subject.subjectId, subject.rowVersion, {
        subjectName: name.trim(),
        subjectCode: code.trim().toUpperCase(),
        category,
        isElective: category === "OPTIONAL",
        credits: credits.trim() ? Number(credits) : undefined,
      });
      await onSaved();
    } catch (err) {
      handleApiError(err);
      throw err;
    }
  };

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title={`Edit ${subject.subjectName}`}
      description="Change the subject's name, code, category or credits. Classes, exams and the timetable keep using it."
      onSubmit={save}
      submitLabel="Save changes"
      error={formError}
      size="sm"
    >
      <TextField
        id="edit-subject-name"
        label="Subject name"
        required
        minLength={2}
        maxLength={200}
        value={name}
        error={fieldErrors.subjectName}
        onChange={(event) => {
          setName(event.target.value);
          clearFieldError("subjectName");
        }}
      />
      <TextField
        id="edit-subject-code"
        label="Short code"
        required
        maxLength={20}
        pattern="[A-Z0-9_.\-]{2,20}"
        patternMessage="Use 2 to 20 capital letters, digits, dots, dashes or underscores."
        value={code}
        error={fieldErrors.subjectCode}
        onChange={(event) => {
          setCode(event.target.value.toUpperCase());
          clearFieldError("subjectCode");
        }}
      />
      <SelectField
        id="edit-subject-category"
        label="Category"
        required
        value={category}
        options={CATEGORY_OPTIONS}
        error={fieldErrors.category}
        onChange={(event) => setCategory(event.target.value as SubjectItem["category"])}
      />
      <TextField
        id="edit-subject-credits"
        label="Credits"
        type="number"
        min={0}
        max={999.9}
        step={0.1}
        inputMode="decimal"
        value={credits}
        error={fieldErrors.credits}
        hint="Leave empty if your school does not use credits."
        onChange={(event) => {
          setCredits(event.target.value);
          clearFieldError("credits");
        }}
      />
    </FormModal>
  );
}

export default SubjectEditModal;
