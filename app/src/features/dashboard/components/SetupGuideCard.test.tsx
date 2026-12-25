import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { SetupGuideCard } from "./SetupGuideCard";

const steps = [
  { key: "year", label: "Academic year", done: true, path: "/admin/setup/structure", hint: "Create the year." },
  { key: "program", label: "Programme", done: false, path: "/admin/setup/structure", hint: "Create a programme." },
  { key: "semester", label: "Semester", done: false, path: "/admin/setup/structure", hint: "Create a semester." },
  { key: "subjects", label: "Subjects", done: false, path: "/admin/setup/structure", hint: "Create courses." },
  { key: "staff", label: "Staff", done: false, path: "/admin/staff", hint: "Add faculty." },
  { key: "staff_category", label: "Staff category", done: false, path: "/admin/staff", hint: "Classify staff." },
  { key: "principal_approver", label: "Principal approver", done: false, path: "/admin/institutions", hint: "Assign the approver." },
  { key: "attendance_location", label: "Attendance location", done: false, path: "/admin/institutions/inst-1/staff-attendance/rules", hint: "Set attendance location." },
  { key: "leave_policy", label: "Leave policy", done: false, path: "/admin/institutions/inst-1/leave-policy", hint: "Set leave policy." },
  { key: "fees", label: "Fees", done: false, path: "/finance/structures", hint: "Set fee structure." },
  { key: "students", label: "Students and guardians", done: false, path: "/admin/students", hint: "Upload one file." },
  { key: "timetable", label: "Timetable", done: false, path: "/academic/timetable", hint: "Create timetable." },
  { key: "notice", label: "First notice", done: false, path: "/notices", hint: "Publish a notice." },
];

function CurrentPath() {
  const location = useLocation();
  return <output>{location.pathname}</output>;
}

function renderCard(list = steps, institutionType: "SCHOOL" | "COLLEGE" = "SCHOOL") {
  return render(
    <MemoryRouter>
      <Routes>
        <Route path="/" element={<><SetupGuideCard steps={list} institutionType={institutionType} /><CurrentPath /></>} />
        <Route path="/admin/students" element={<><p>Students screen</p><CurrentPath /></>} />
        <Route path="*" element={<CurrentPath />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("SetupGuideCard", () => {
  it("shows progress and points at the first open step", () => {
    renderCard();
    expect(screen.getByText(/1 of 13 steps done/i)).toBeInTheDocument();
    expect(screen.queryByText("Done")).not.toBeInTheDocument(); // finished steps fold away until all steps are shown
    expect(screen.getByText("Next")).toBeInTheDocument();
    expect(screen.getByRole("progressbar", { name: /setup progress/i })).toHaveAttribute("aria-valuenow", "8");
    expect(screen.getAllByRole("button", { name: "Do this next" })).toHaveLength(1);
    expect(screen.getByText("Create a programme.")).toBeInTheDocument();
  });

  it("opens the right screen from the next incomplete step", () => {
    renderCard(steps.map((step) => ({ ...step, done: step.key !== "students" })));
    fireEvent.click(screen.getByRole("button", { name: "Do this next" }));
    expect(screen.getByText("Students screen")).toBeInTheDocument();
  });

  it("shows only the next step until all steps are asked for", () => {
    renderCard();
    expect(screen.queryByText("Academic year")).not.toBeInTheDocument();
    expect(screen.queryByText("First fee structure")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Show all steps" }));
    expect(screen.getByText("Academic year")).toBeInTheDocument();
    expect(screen.getByText("First fee structure")).toBeInTheDocument();
  });

  it("is not shown at all once every setup step is done", () => {
    renderCard(steps.map((s) => ({ ...s, done: true })));
    expect(screen.queryByText("Your school is ready")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Open the setup guide" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Dismiss" })).not.toBeInTheDocument();
  });

  it("links attendance location to the C13 rules screen", () => {
    renderCard(steps.map((step) => ({ ...step, done: step.key !== "attendance_location" })));
    fireEvent.click(screen.getByRole("button", { name: "Do this next" }));
    expect(screen.getByText("/admin/institutions/inst-1/staff-attendance/rules")).toBeInTheDocument();
  });

  it("links Principal approver setup to the institution register", () => {
    renderCard(steps.map((step) => ({ ...step, done: step.key !== "principal_approver" })));
    fireEvent.click(screen.getByRole("button", { name: "Do this next" }));
    expect(screen.getByText("/admin/institutions")).toBeInTheDocument();
  });

  it("links leave policy setup to the existing institution leave policy screen", () => {
    renderCard(steps.map((step) => ({ ...step, done: step.key !== "leave_policy" })));
    fireEvent.click(screen.getByRole("button", { name: "Do this next" }));
    expect(screen.getByText("/admin/institutions/inst-1/leave-policy")).toBeInTheDocument();
  });

  it("uses college Program, Semester, Course and Faculty wording", () => {
    renderCard(steps, "COLLEGE");
    expect(screen.getByText("Get your college ready")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Show all steps" }));
    expect(screen.getByText("Program")).toBeInTheDocument();
    expect(screen.getByText("Semester")).toBeInTheDocument();
    expect(screen.getByText("Course")).toBeInTheDocument();
    expect(screen.getByText("Faculty added")).toBeInTheDocument();
    expect(screen.getByText("Staff category set")).toBeInTheDocument();
    expect(screen.getByText("Principal’s approver assigned")).toBeInTheDocument();
    expect(screen.getByText("Attendance location set")).toBeInTheDocument();
    expect(screen.getByText("Leave policy set")).toBeInTheDocument();
    expect(screen.getByText("First fee structure")).toBeInTheDocument();
  });

  it("uses school Class and Section, Subject and Staff wording", () => {
    const schoolSteps = steps.filter((step) => step.key !== "program" && step.key !== "semester");
    schoolSteps.splice(1, 0, { key: "classes", label: "Classes", done: false, path: "/admin/setup/structure", hint: "Add classes and sections." });
    renderCard(schoolSteps);
    fireEvent.click(screen.getByRole("button", { name: "Show all steps" }));
    expect(screen.getByText("Class and Section")).toBeInTheDocument();
    expect(screen.getByText("Subject")).toBeInTheDocument();
    expect(screen.getByText("Staff added")).toBeInTheDocument();
  });

  it("is not shown for a college either once every step is done", () => {
    renderCard(steps.map((s) => ({ ...s, done: true })), "COLLEGE");
    expect(screen.queryByText("Your college is ready")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Open the setup guide" })).not.toBeInTheDocument();
  });
});

describe("SetupGuideCard for a college", () => {
  const status = {
    academicSessionId: "s1", sessionLabel: "2026-27", sessions: 1, classes: 0, sections: 0, subjects: 0, classSubjects: 0,
    classesWithSubjects: 0, teacherSlotsNeeded: 0, teacherSlotsFilled: 0, classTeachersSet: 0, weeklyOffRules: 0, bellSchedules: 0, timetableSlots: 0,
  };

  it("shows the college summary with the college list", async () => {
    const { institutionService } = await import("../../institution-admin/api/institutionService");
    const spy = vi.spyOn(institutionService, "getSetupStatus").mockResolvedValue(status);
    render(
      <MemoryRouter>
        <SetupGuideCard steps={steps} institutionType="COLLEGE" tenantId="t-1" institutionId="inst-1" />
      </MemoryRouter>,
    );
    expect(await screen.findByText("Set up your college")).toBeInTheDocument();
    expect(screen.getByText("Departments")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Open the setup guide" })).toBeInTheDocument();
    spy.mockRestore();
  });

  it("falls back to the full card when the status cannot be read", async () => {
    const { institutionService } = await import("../../institution-admin/api/institutionService");
    const spy = vi.spyOn(institutionService, "getSetupStatus").mockRejectedValue(new Error("no"));
    render(
      <MemoryRouter>
        <SetupGuideCard steps={steps} institutionType="COLLEGE" tenantId="t-1" institutionId="inst-1" />
      </MemoryRouter>,
    );
    expect(await screen.findByText("Get your college ready")).toBeInTheDocument();
    spy.mockRestore();
  });
});

describe("SetupGuideCard for a school", () => {
  it("lists every setup step on the dashboard, the same list as the setup guide", async () => {
    const { institutionService } = await import("../../institution-admin/api/institutionService");
    const spy = vi.spyOn(institutionService, "getSetupStatus").mockResolvedValue({
      academicSessionId: "s1", sessionLabel: "2026-27", sessions: 1, classes: 0, sections: 0, subjects: 0, classSubjects: 0,
      classesWithSubjects: 0, teacherSlotsNeeded: 0, teacherSlotsFilled: 0, classTeachersSet: 0, weeklyOffRules: 0, bellSchedules: 0, timetableSlots: 0,
    });
    render(
      <MemoryRouter>
        <SetupGuideCard steps={steps} institutionType="SCHOOL" tenantId="t-1" institutionId="inst-1" />
      </MemoryRouter>,
    );
    // 8 academic steps + 8 school steps (staff, categories, approver, location, leave, fees, students, notice).
    expect(await screen.findByText(/^1 of 17 steps done\./)).toBeInTheDocument();
    // Every step is listed on the dashboard (not only the next one), each with a button to its screen.
    expect(screen.getAllByRole("listitem")).toHaveLength(17);
    expect(screen.getByText("Classes and sections")).toBeInTheDocument();
    expect(screen.getByText("Next")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Open the setup guide" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Show only the next step" }));
    expect(screen.getAllByRole("listitem")).toHaveLength(1);
    expect(screen.queryByText("Get your school ready")).not.toBeInTheDocument();
    spy.mockRestore();
  });
});
