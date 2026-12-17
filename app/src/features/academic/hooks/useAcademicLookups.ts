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
  // The lists of the last finished load, keyed by tenant + institution + what was asked for. Everything
  // shown is worked out from it, so a change of institution needs no manual clearing and never shows the
  // previous institution's names.
  const requestKey = tenantId && institutionId ? `${tenantId}|${institutionId}|${key}` : null;
  const [data, setData] = useState<{
    key: string;
    sections: SectionItem[];
    classes: SchoolClassItem[];
    offerings: CourseOfferingItem[];
    subjects: SubjectItem[];
    teachers: TeacherLookupItem[];
    departments: DepartmentItem[];
  } | null>(null);
  const current = requestKey !== null && data?.key === requestKey ? data : null;
  const loading = requestKey !== null && current === null;
  const sections = useMemo(() => current?.sections ?? [], [current]);
  const classes = useMemo(() => current?.classes ?? [], [current]);
  const offerings = useMemo(() => current?.offerings ?? [], [current]);
  const subjects = useMemo(() => current?.subjects ?? [], [current]);
  const teachers = useMemo(() => current?.teachers ?? [], [current]);
  const departments = useMemo(() => current?.departments ?? [], [current]);

  useEffect(() => {
    if (!tenantId || !institutionId || !requestKey) return undefined;
    const wanted = key.split(",");
    let active = true;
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
      setData({
        key: requestKey,
        sections: pick(results[0], []),
        classes: pick(results[1], []),
        offerings: pick(results[2], []),
        subjects: pick(results[3], []),
        teachers: [...pick(results[4], []), ...pick(results[5], [])],
        departments: pick(results[6], []),
      });
    });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, key, requestKey]);

  const sectionOptions = useMemo<LookupOption[]>(() => {
    const classNames = new Map(classes.map((item) => [item.classId, item.className]));
    // CI-005 / CI-011: never offer an archived section as a choice (attendance, marks, assignments,
    // timetable). Archived sections still show on the structure-management screen with their badge.
    return sections
      .filter((item) => item.status === "ACTIVE")
      .map((item) => {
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
