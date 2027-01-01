import { useEffect, useMemo, useState } from "react";
import { FormModal, Notice, SelectField } from "../../../../design-system/components";
import { useInstitutions } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { InstitutionPicker } from "../InstitutionPicker";
import {
  institutionService,
  type CourseOfferingItem,
  type SectionItem,
  type AcademicSessionItem,
  type SubjectItem,
} from "../../api/institutionService";
import { staffService, type TeacherLookupItem } from "../../api/staffService";

export interface AllocateSubjectModalProps {
  tenantId: string;
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (data: {
    institutionId: string;
    courseOfferingId: string;
    sectionId?: string;
    staffAssignmentId: string;
  }) => Promise<void>;
  saving: boolean;
  /** Opens the form with this subject and section already chosen (the "Assign" button on a missing row). */
  preset?: { institutionId: string; courseOfferingId: string; sectionId: string } | null;
}

export function AllocateSubjectModal({
  tenantId,
  isOpen,
  onClose,
  onSubmit,
  saving,
  preset = null,
}: AllocateSubjectModalProps) {
  const {
    institutions,
    loading: institutionsLoading,
    error: institutionsError,
  } = useInstitutions(tenantId, { enabled: isOpen });
  const [pickedInstitutionId, setInstitutionId] = useState("");
  // The first institution is used until the person picks another one.
  const institutionId =
    preset?.institutionId || pickedInstitutionId || institutions[0]?.institutionId || "";
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [subjects, setSubjects] = useState<SubjectItem[]>([]);
  const [offerings, setOfferings] = useState<CourseOfferingItem[]>([]);
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [teachers, setTeachers] = useState<TeacherLookupItem[]>([]);
  const [classNames, setClassNames] = useState<Record<string, string>>({});
  const [courseOfferingId, setCourseOfferingId] = useState("");
  const [sectionId, setSectionId] = useState("");
  const [staffAssignmentId, setStaffAssignmentId] = useState("");
  // Each time the form opens (or its institution or preset changes) is one "load": the choices are reset
  // while rendering, and loading/error are worked out from the last finished lookup for that load.
  const [opened, setOpened] = useState<{
    isOpen: boolean;
    institutionId: string;
    preset: typeof preset;
    generation: number;
  }>({ isOpen: false, institutionId: "", preset: null, generation: 0 });
  if (isOpen && institutionId && (!opened.isOpen || opened.institutionId !== institutionId || opened.preset !== preset)) {
    const presetHere = preset && preset.institutionId === institutionId ? preset : null;
    setOpened({ isOpen: true, institutionId, preset, generation: opened.generation + 1 });
    setCourseOfferingId(presetHere?.courseOfferingId ?? "");
    setSectionId(presetHere?.sectionId ?? "");
    setStaffAssignmentId("");
  } else if (!isOpen && opened.isOpen) {
    setOpened({ ...opened, isOpen: false });
  }
  const lookupKey = isOpen && institutionId ? `${tenantId}|${institutionId}|${opened.generation}` : null;
  const [lookupSettled, setLookupSettled] = useState<{ key: string; error: string } | null>(null);
  const lookupsLoading = lookupKey !== null && lookupSettled?.key !== lookupKey;
  const lookupError = lookupKey !== null && lookupSettled?.key === lookupKey ? lookupSettled.error : "";
  const [modalError, setModalError] = useState("");
  const loading = institutionsLoading || lookupsLoading;
  const lookupMessage =
    lookupError || (institutionsError ? getApiErrorMessage(institutionsError) : "");

  useEffect(() => {
    if (!isOpen || !institutionId || !lookupKey) return undefined;
    let cancelled = false;
    // Class names only make the choices easier to tell apart; a college has none.
    institutionService
      .listSchoolClasses(tenantId, institutionId)
      .then((rows) => {
        if (cancelled || !Array.isArray(rows)) return;
        setClassNames(Object.fromEntries(rows.map((row) => [row.classId, row.className])));
      })
      .catch(() => {
        if (!cancelled) setClassNames({});
      });
    Promise.all([
      institutionService.listAcademicSessions(tenantId, institutionId),
      institutionService.listSubjects(tenantId, institutionId),
      institutionService.listCourseOfferings(tenantId, institutionId),
      institutionService.listSections(tenantId, institutionId),
      staffService.teacherLookup(tenantId, institutionId, "SUBJECT_ALLOCATE"),
    ])
      .then(([sessionRows, subjectRows, offeringRows, sectionRows, teacherRows]) => {
        if (cancelled) return;
        setSessions(sessionRows);
        setSubjects(subjectRows);
        setOfferings(offeringRows);
        setSections(sectionRows.filter((section) => section.status === "ACTIVE"));
        setTeachers(teacherRows);
        setLookupSettled({ key: lookupKey, error: "" });
      })
      .catch((error: unknown) => {
        if (cancelled) return;
        setSessions([]);
        setSubjects([]);
        setOfferings([]);
        setSections([]);
        setTeachers([]);
        setLookupSettled({ key: lookupKey, error: getApiErrorMessage(error) });
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, isOpen, institutionId, lookupKey]);

  const offeringOptions = useMemo(
    () =>
      offerings.map((offering) => {
        const subject = subjects.find((item) => item.subjectId === offering.subjectId);
        const session = sessions.find(
          (item) => item.academicSessionId === offering.academicSessionId,
        );
        const classOrSemester = offering.classId
          ? (classNames[offering.classId] ?? "School class")
          : offering.semesterId
            ? "Semester"
            : "All sections";
        return {
          value: offering.courseOfferingId,
          label: [
            subject ? `${subject.subjectCode} · ${subject.subjectName}` : "Course offering",
            session?.sessionLabel,
            classOrSemester,
          ]
            .filter(Boolean)
            .join(" — "),
        };
      }),
    [offerings, subjects, sessions, classNames],
  );

  const selectedOffering = offerings.find(
    (offering) => offering.courseOfferingId === courseOfferingId,
  );
  const eligibleSections = sections.filter(
    (section) =>
      selectedOffering &&
      section.academicSessionId === selectedOffering.academicSessionId &&
      (!selectedOffering.classId || section.classId === selectedOffering.classId) &&
      (!selectedOffering.semesterId || section.semesterId === selectedOffering.semesterId),
  );

  const missing = !institutionId
    ? "Choose an institution."
    : !courseOfferingId
      ? "Choose a course offering."
      : !staffAssignmentId
        ? "Choose a teacher."
        : "";

  const handleSubmit = async () => {
    setModalError("");
    if (missing) {
      setModalError(missing);
      return;
    }
    try {
      await onSubmit({
        institutionId,
        courseOfferingId,
        sectionId: sectionId || undefined,
        staffAssignmentId,
      });
      setCourseOfferingId("");
      setSectionId("");
      setStaffAssignmentId("");
      onClose();
    } catch (error: unknown) {
      setModalError(getApiErrorMessage(error));
    }
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={onClose}
      kicker="ACADEMIC SETUP"
      title="Allocate a subject to a teacher"
      description="Choose who teaches a subject, and for which class or section. You can then use it in the timetable."
      onSubmit={handleSubmit}
      submitLabel="Allocate subject"
      busy={saving}
      submitDisabled={loading || Boolean(missing)}
      error={modalError || lookupMessage || null}
      size="sm"
    >
      {!preset && (
        <InstitutionPicker
          id="alloc-institution"
          institutions={institutions}
          value={institutionId}
          onChange={setInstitutionId}
        />
      )}
      <SelectField
        id="alloc-course-offering"
        label="Course offering"
        required
        value={courseOfferingId}
        disabled={loading || !institutionId || offeringOptions.length === 0}
        onChange={(event) => {
          setCourseOfferingId(event.target.value);
          setSectionId("");
        }}
      >
        <option value="">
          {loading ? "Loading course offerings…" : "Choose a course offering"}
        </option>
        {offeringOptions.map((item) => (
          <option key={item.value} value={item.value}>
            {item.label}
          </option>
        ))}
      </SelectField>
      <SelectField
        id="alloc-section"
        label="Section (optional)"
        value={sectionId}
        disabled={!courseOfferingId || eligibleSections.length === 0}
        onChange={(event) => setSectionId(event.target.value)}
      >
        <option value="">No specific section</option>
        {eligibleSections.map((item) => (
          <option key={item.sectionId} value={item.sectionId}>
            {item.sectionName}
          </option>
        ))}
      </SelectField>
      <SelectField
        id="alloc-teacher"
        label="Teacher"
        required
        value={staffAssignmentId}
        disabled={loading || !institutionId || teachers.length === 0}
        onChange={(event) => setStaffAssignmentId(event.target.value)}
      >
        <option value="">{loading ? "Loading eligible teachers…" : "Choose a teacher"}</option>
        {teachers.map((teacher) => (
          <option key={teacher.staffAssignmentId} value={teacher.staffAssignmentId}>
            {teacher.fullName} · {teacher.designation}
            {teacher.departmentName ? ` · ${teacher.departmentName}` : ""}
          </option>
        ))}
      </SelectField>
      {!loading && !lookupMessage && institutionId && offeringOptions.length === 0 && (
        <Notice tone="warning" inline>
          No course offerings are available for this institution yet.
        </Notice>
      )}
      {!loading && !lookupMessage && institutionId && teachers.length === 0 && (
        <Notice tone="warning" inline>
          No eligible teaching staff are available for subject allocation.
        </Notice>
      )}
      {!loading && missing ? <p className="eds-field__hint">{missing}</p> : null}
    </FormModal>
  );
}
export default AllocateSubjectModal;
