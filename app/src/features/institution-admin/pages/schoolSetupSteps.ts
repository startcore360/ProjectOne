import type { SetupStatus } from "../api/institutionService";
import type { DashboardSetupStep } from "../../dashboard/api/dashboardService";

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
export function buildSchoolSetupSteps(status: SetupStatus): SchoolSetupStep[] {
  const structure = "/admin/setup/structure";
  return [
    {
      id: "year",
      title: "Academic year",
      description: "The school year that classes, timetable and fees belong to.",
      done: status.sessions > 0,
      detail: status.sessionLabel ? `Current year: ${status.sessionLabel}` : "No academic year yet",
      to: "/calendar?tab=years",
      doLabel: "Set up the year",
    },
    {
      id: "classes",
      title: "Classes and sections",
      description: "For example Class 1 to 10, each with sections A, B, C.",
      done: status.classes > 0 && status.sections > 0,
      detail: `${plural(status.classes, "class", "classes")}, ${plural(status.sections, "section")}`,
      to: `${structure}?tab=classes`,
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
      // Before the bell schedule: half days decide which days get a shorter schedule.
      id: "weekly-off",
      title: "Weekly off and half days",
      description: "The days the school is closed, and any half days.",
      done: status.weeklyOffRules > 0,
      detail: status.weeklyOffRules > 0 ? plural(status.weeklyOffRules, "rule") : "Not set yet",
      to: "/calendar?tab=weekly-off",
      doLabel: "Set weekly off",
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

/** Plain names for the non-academic steps the dashboard summary reports. */
const OTHER_STEPS: Record<string, { title: string; doLabel: string }> = {
  staff: { title: "Staff", doLabel: "Add staff" },
  staff_category: { title: "Staff categories", doLabel: "Set categories" },
  principal_approver: { title: "Who approves the Principal's leave", doLabel: "Choose approver" },
  attendance_location: { title: "Attendance location", doLabel: "Set location" },
  leave_policy: { title: "Leave policy", doLabel: "Set leave policy" },
  fees: { title: "Fee structure", doLabel: "Add fees" },
  students: { title: "Students", doLabel: "Add students" },
  notice: { title: "First notice", doLabel: "Publish a notice" },
};

/** The one order a school follows: academic steps and the rest of the school, merged into one list. */
const ORDER = [
  "year", "classes", "subjects", "class-subjects", "staff", "staff_category", "teachers", "class-teachers", "weekly-off",
  "bell", "timetable", "principal_approver", "attendance_location", "leave_policy", "fees", "students", "notice",
];

/**
 * The single school setup list used by both the setup guide page and the dashboard card, so both always
 * show the same steps, the same count and the same next step.
 */
export function buildAllSchoolSetupSteps(status: SetupStatus, other: DashboardSetupStep[] | null | undefined): SchoolSetupStep[] {
  const all: SchoolSetupStep[] = [...buildSchoolSetupSteps(status)];
  for (const step of other ?? []) {
    const known = OTHER_STEPS[step.key];
    if (!known) continue; // year, classes, subjects and timetable are already covered in more detail above
    all.push({
      id: step.key,
      title: known.title,
      description: step.hint,
      done: step.done,
      detail: step.done ? "Done" : "Not done yet",
      to: step.path.replace(/^\/(university|tenants)(?=\/|$)/, "/admin"),
      doLabel: known.doLabel,
    });
  }
  return all.sort((a, b) => ORDER.indexOf(a.id) - ORDER.indexOf(b.id));
}
