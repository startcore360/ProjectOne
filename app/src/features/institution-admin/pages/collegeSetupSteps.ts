import type { SetupStatus } from "../api/institutionService";
import type { DashboardSetupStep } from "../../dashboard/api/dashboardService";
import type { SchoolSetupStep } from "./schoolSetupSteps";

export type CollegeSetupStep = SchoolSetupStep;

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

/** The college setup steps, in the order a college works through them, with what is already done. */
export function buildCollegeSetupSteps(status: SetupStatus): CollegeSetupStep[] {
  const structure = "/admin/setup/structure";
  const departments = status.departments ?? 0;
  const departmentsWithHod = status.departmentsWithHod ?? 0;
  const programs = status.programs ?? 0;
  const programYears = status.programYears ?? 0;
  const semesters = status.semesters ?? 0;
  const semesterSections = status.semesterSections ?? 0;
  const semestersWithCourses = status.semestersWithCourses ?? 0;
  const slotsNeeded = status.facultySlotsNeeded ?? 0;
  const slotsFilled = status.facultySlotsFilled ?? 0;
  const mentorsSet = status.mentorsSet ?? 0;
  return [
    {
      id: "year",
      title: "Academic year",
      description: "The year that semesters, timetable and fees belong to.",
      done: status.sessions > 0,
      detail: status.sessionLabel ? `Current year: ${status.sessionLabel}` : "No academic year yet",
      to: "/calendar?tab=years",
      doLabel: "Set up the year",
    },
    {
      id: "departments",
      title: "Departments",
      description: "For example Science, Commerce and Arts.",
      done: departments > 0,
      detail: plural(departments, "department"),
      to: `${structure}?tab=departments`,
      doLabel: "Add departments",
    },
    {
      id: "hod",
      title: "HOD for each department",
      description: "The head of each department.",
      done: departments > 0 && departmentsWithHod >= departments,
      detail: `${departmentsWithHod} of ${plural(departments, "department")} have a HOD`,
      to: `${structure}?tab=departments`,
      doLabel: "Choose HODs",
    },
    {
      id: "programs",
      title: "Programs",
      description: "The degrees you offer, such as BSc or BCom.",
      done: programs > 0,
      detail: plural(programs, "program"),
      to: `${structure}?tab=programmes`,
      doLabel: "Add programs",
    },
    {
      id: "semesters",
      title: "Years and semesters",
      description: "The years of each program and the semesters in them.",
      done: programYears > 0 && semesters > 0,
      detail: `${plural(programYears, "year")}, ${plural(semesters, "semester")}`,
      to: `${structure}?tab=semesters`,
      doLabel: "Add semesters",
    },
    {
      id: "sections",
      title: "Sections",
      description: "Split each semester into sections, such as A and B.",
      done: semesterSections > 0,
      detail: plural(semesterSections, "section"),
      to: `${structure}?tab=semesters`,
      doLabel: "Add sections",
    },
    {
      id: "courses",
      title: "Courses",
      description: "The list of courses your college teaches.",
      done: status.subjects > 0,
      detail: plural(status.subjects, "course"),
      to: `${structure}?tab=curriculum`,
      doLabel: "Add courses",
    },
    {
      id: "semester-courses",
      title: "Courses in each semester",
      description: "Choose which courses each semester studies.",
      done: semesters > 0 && semestersWithCourses >= semesters,
      detail: `${semestersWithCourses} of ${plural(semesters, "semester")} have courses`,
      to: `${structure}?tab=curriculum`,
      doLabel: "Choose courses",
    },
    {
      id: "faculty",
      title: "Faculty for each course",
      description: "Pick who teaches each course in each section.",
      done: slotsNeeded > 0 && slotsFilled >= slotsNeeded,
      detail: `${slotsFilled} of ${slotsNeeded} filled`,
      to: "/admin/setup/academic-governance?tab=allocation",
      doLabel: "Pick faculty",
    },
    {
      id: "mentors",
      title: "Mentors",
      description: "The faculty member who guides each group of students.",
      done: mentorsSet > 0,
      detail: mentorsSet > 0 ? plural(mentorsSet, "mentor") : "No mentors yet",
      to: "/admin/setup/mentor",
      doLabel: "Assign mentors",
    },
    {
      id: "weekly-off",
      title: "Weekly off and half days",
      description: "The days the college is closed, and any half days.",
      done: status.weeklyOffRules > 0,
      detail: status.weeklyOffRules > 0 ? plural(status.weeklyOffRules, "rule") : "Not set yet",
      to: "/calendar?tab=weekly-off",
      doLabel: "Set weekly off",
    },
    {
      id: "periods",
      title: "Period timings",
      description: "Start time, period length and breaks.",
      done: status.bellSchedules > 0,
      detail: status.bellSchedules > 0 ? plural(status.bellSchedules, "schedule") : "No timings yet",
      // No separate college timings tab exists yet; the semesters tab is the nearest real page.
      to: `${structure}?tab=semesters`,
      doLabel: "Set period timings",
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
  staff: { title: "Faculty and staff", doLabel: "Add staff" },
  staff_category: { title: "Staff categories", doLabel: "Set categories" },
  principal_approver: { title: "Who approves the Principal's leave", doLabel: "Choose approver" },
  attendance_location: { title: "Attendance location", doLabel: "Set location" },
  leave_policy: { title: "Leave policy", doLabel: "Set leave policy" },
  fees: { title: "Fee structure", doLabel: "Add fees" },
  students: { title: "Students", doLabel: "Add students" },
  notice: { title: "First notice", doLabel: "Publish a notice" },
};

const ORDER = [
  "year", "departments", "hod", "programs", "semesters", "sections", "courses", "semester-courses", "staff",
  "staff_category", "faculty", "mentors", "weekly-off", "periods", "timetable", "principal_approver",
  "attendance_location", "leave_policy", "fees", "students", "notice",
];

/** The single college setup list used by both the setup guide page and the dashboard card. */
export function buildAllCollegeSetupSteps(status: SetupStatus, other: DashboardSetupStep[] | null | undefined): CollegeSetupStep[] {
  const all: CollegeSetupStep[] = [...buildCollegeSetupSteps(status)];
  for (const step of other ?? []) {
    const known = OTHER_STEPS[step.key];
    if (!known) continue;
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
