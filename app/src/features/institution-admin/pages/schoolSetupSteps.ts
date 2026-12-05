import type { SetupStatus } from "../api/institutionService";

export type SchoolSetupStep = {
  id: string;
  title: string;
  description: string;
  done: boolean;
  detail: string;
  to: string;
  doLabel: string;
};

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

/** The school setup steps, in the order a school works through them, with what is already done. */
export function buildSchoolSetupSteps(status: SetupStatus, institutionId: string): SchoolSetupStep[] {
  const structure = "/admin/setup/structure";
  return [
    {
      id: "year",
      title: "Academic year",
      description: "The school year that classes, timetable and fees belong to.",
      done: status.sessions > 0,
      detail: status.sessionLabel ? `Current year: ${status.sessionLabel}` : "No academic year yet",
      to: `/admin/institutions/${institutionId}`,
      doLabel: "Set up the year",
    },
    {
      id: "classes",
      title: "Classes and sections",
      description: "For example Class 1 to 10, each with sections A, B, C.",
      done: status.classes > 0 && status.sections > 0,
      detail: `${plural(status.classes, "class", "classes")}, ${plural(status.sections, "section")}`,
      to: `${structure}?tab=${status.classes > 0 ? "sections" : "classes"}`,
      doLabel: "Add classes",
    },
    {
      id: "subjects",
      title: "Subjects",
      description: "The list of subjects your school teaches, such as English and Maths.",
      done: status.subjects > 0,
      detail: plural(status.subjects, "subject"),
      to: `${structure}?tab=subjects`,
      doLabel: "Add subjects",
    },
    {
      id: "class-subjects",
      title: "Subjects in each class",
      description: "Choose which subjects each class studies.",
      done: status.classes > 0 && status.classesWithSubjects >= status.classes,
      detail: `${status.classesWithSubjects} of ${plural(status.classes, "class", "classes")} have subjects`,
      to: `${structure}?tab=subjects`,
      doLabel: "Choose subjects",
    },
    {
      id: "teachers",
      title: "Teacher for each subject",
      description: "Pick who teaches each subject in each section.",
      done: status.teacherSlotsNeeded > 0 && status.teacherSlotsFilled >= status.teacherSlotsNeeded,
      detail: `${status.teacherSlotsFilled} of ${status.teacherSlotsNeeded} filled`,
      to: "/admin/setup/academic-governance?tab=allocation",
      doLabel: "Pick teachers",
    },
    {
      id: "class-teachers",
      title: "Class teachers",
      description: "The teacher in charge of each section.",
      done: status.sections > 0 && status.classTeachersSet >= status.sections,
      detail: `${status.classTeachersSet} of ${plural(status.sections, "section")} have a class teacher`,
      to: "/admin/setup/class-teacher",
      doLabel: "Assign class teachers",
    },
    {
      id: "bell",
      title: "Bell schedule",
      description: "School start time, period length and breaks.",
      done: status.bellSchedules > 0,
      detail: status.bellSchedules > 0 ? plural(status.bellSchedules, "schedule") : "No schedule yet",
      to: `${structure}?tab=bell`,
      doLabel: "Set the bell schedule",
    },
    {
      id: "timetable",
      title: "Timetable",
      description: "Who teaches what, and when, for every section.",
      done: status.timetableSlots > 0,
      detail: status.timetableSlots > 0 ? plural(status.timetableSlots, "period") + " planned" : "Not planned yet",
      to: "/academic/timetable",
      doLabel: "Plan the timetable",
    },
  ];
}
