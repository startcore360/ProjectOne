import { useEffect, useMemo, useState } from "react";
import {
  institutionService,
  type CourseOfferingItem,
  type DepartmentItem,
  type SchoolClassItem,
  type SectionItem,
  type SubjectItem,
} from "../../institution-admin/api/institutionService";
import { staffService, type TeacherLookupItem } from "../../institution-admin/api/staffService";

export type LookupWant = "sections" | "offerings" | "teachers" | "examiners" | "departments";
export type LookupOption = { id: string; label: string; classId?: string | null };

/**
 * Name lists for the pickers that used to be typed IDs (section, subject offering, teacher, department).
 * Loads only what a page asks for, for the chosen institution, and ignores answers that arrive after the
 * institution changed. A list that fails to load comes back empty so the page can say so beside the picker.
 */
export function useAcademicLookups(
  tenantId: string | null | undefined,
  institutionId: string,
  want: readonly LookupWant[],
) {
  const key = want.join(",");
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [offerings, setOfferings] = useState<CourseOfferingItem[]>([]);
  const [subjects, setSubjects] = useState<SubjectItem[]>([]);
  const [teachers, setTeachers] = useState<TeacherLookupItem[]>([]);
  const [departments, setDepartments] = useState<DepartmentItem[]>([]);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    const wanted = key.split(",");
    if (!tenantId || !institutionId) {
      setSections([]);
      setClasses([]);
      setOfferings([]);
      setSubjects([]);
      setTeachers([]);
      setDepartments([]);
      setLoading(false);
      return undefined;
    }
    let active = true;
    setLoading(true);
    const pick = <T>(result: PromiseSettledResult<T>, empty: T) =>
      result.status === "fulfilled" ? result.value : empty;
    const needClasses = wanted.includes("sections") || wanted.includes("offerings");
    void Promise.allSettled([
      wanted.includes("sections")
        ? institutionService.listSections(tenantId, institutionId)
        : Promise.resolve([] as SectionItem[]),
      needClasses
        ? institutionService.listSchoolClasses(tenantId, institutionId)
        : Promise.resolve([] as SchoolClassItem[]),
      wanted.includes("offerings")
        ? institutionService.listCourseOfferings(tenantId, institutionId)
        : Promise.resolve([] as CourseOfferingItem[]),
      wanted.includes("offerings")
        ? institutionService.listSubjects(tenantId, institutionId)
        : Promise.resolve([] as SubjectItem[]),
      wanted.includes("teachers")
        ? staffService.teacherLookup(tenantId, institutionId, "SUBJECT_ALLOCATE")
        : Promise.resolve([] as TeacherLookupItem[]),
      wanted.includes("examiners")
        ? staffService.teacherLookup(tenantId, institutionId, "EXAMINER")
        : Promise.resolve([] as TeacherLookupItem[]),
      wanted.includes("departments")
        ? institutionService.listDepartments(tenantId, institutionId)
        : Promise.resolve([] as DepartmentItem[]),
    ]).then((results) => {
      if (!active) return;
      setSections(pick(results[0], []));
      setClasses(pick(results[1], []));
      setOfferings(pick(results[2], []));
      setSubjects(pick(results[3], []));
      setTeachers([...pick(results[4], []), ...pick(results[5], [])]);
      setDepartments(pick(results[6], []));
      setLoading(false);
    });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, key]);

  const sectionOptions = useMemo<LookupOption[]>(() => {
    const classNames = new Map(classes.map((item) => [item.classId, item.className]));
    return sections.map((item) => {
      const className = item.classId ? classNames.get(item.classId) : undefined;
      return {
        id: item.sectionId,
        label: className ? `${className} - ${item.sectionName}` : item.sectionName,
        classId: item.classId ?? null,
      };
    });
  }, [sections, classes]);

  const offeringOptions = useMemo<LookupOption[]>(() => {
    const classNames = new Map(classes.map((item) => [item.classId, item.className]));
    const subjectNames = new Map(subjects.map((item) => [item.subjectId, item.subjectName]));
    return offerings.map((item) => {
      const subject = subjectNames.get(item.subjectId) ?? "Subject";
      const className = item.classId ? classNames.get(item.classId) : undefined;
      return {
        id: item.courseOfferingId,
        label: className ? `${subject} - ${className}` : subject,
        classId: item.classId ?? null,
      };
    });
  }, [offerings, classes, subjects]);

  const sectionNameById = useMemo(
    () => new Map(sectionOptions.map((item) => [item.id, item.label])),
    [sectionOptions],
  );

  return { loading, sectionOptions, offeringOptions, sectionNameById, teachers, departments };
}
