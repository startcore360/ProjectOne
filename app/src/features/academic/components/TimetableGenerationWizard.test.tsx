import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { TimetableGenerationPanel } from "./TimetableGenerationPanel";
import { startInside } from "./timetableDates";

vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

describe("TimetableGenerationWizard", () => {
  const props = {
    tenantId: "tenant-1",
    institutionId: "institution-1",
    academicSessionId: "session-1",
    allocations: [
      {
        subjectAllocationId: "allocation-1",
        sectionId: "section-1",
        subjectGroupId: null,
        status: "ACTIVE",
        label: "Mathematics · Class 8A · Asha Rao",
      },
    ] as never,
    sections: [{ sectionId: "section-1", sectionName: "Class 8A" }] as never,
    onRefresh: vi.fn(),
  };
  beforeEach(() => {
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) =>
      url.endsWith("/teachers")
        ? Promise.resolve({
            data: [
              {
                staff_profile_id: "staff-1",
                full_name: "Asha Rao",
                staff_assignment_id: "assignment-1",
                designation: "Teacher",
              },
            ],
          })
        : Promise.resolve({ data: [] }),
    );
  });
  afterEach(() => vi.clearAllMocks());

  it("has two steps: weekly periods, then make and publish, with the extras folded away", async () => {
    render(<TimetableGenerationPanel {...props} />);
    expect(await screen.findByText("1. Weekly periods")).toBeInTheDocument();
    expect(screen.getByText("Step 1 of 2")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    expect(await screen.findByText("Make the timetable")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Make timetable" })).toBeInTheDocument();
    expect(screen.queryByLabelText("Generation seed")).not.toBeInTheDocument();
    // Extras and substitutes stay folded until asked for.
    expect(screen.queryByText("Teacher days off and free periods")).not.toBeInTheDocument();
    expect(
      screen.queryByText("Plan a substitute for an absent teacher", { selector: "h2, h3" }),
    ).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Extra rules/ }));
    expect(screen.getByText("Teacher days off and free periods")).toBeInTheDocument();
    expect(screen.getByText("Fixed periods and blocked time")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Next: make/ })).not.toBeInTheDocument();
  });

  it("fills in every teacher's availability automatically and shows what is blocked", async () => {
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) => {
      if (url.endsWith("/teachers"))
        return Promise.resolve({
          data: [
            {
              staff_profile_id: "staff-1",
              full_name: "Asha Rao",
              staff_assignment_id: "a1",
              designation: "Teacher",
            },
          ],
        });
      if (url.endsWith("/teacher-availability/overview"))
        return Promise.resolve({
          data: [
            {
              staff_profile_id: "staff-1",
              full_name: "Asha Rao",
              designation: "Teacher",
              source: "AUTOMATIC",
              working_days: [1, 2, 3, 4, 5],
              unavailable_slots: [],
              max_periods_per_day: 6,
              max_periods_per_week: 30,
              leave: [{ from: "2026-12-10", to: "2026-12-12" }],
              periods_by_day: { "1": 3 },
            },
            {
              staff_profile_id: "staff-2",
              full_name: "Ravi Kumar",
              designation: "Teacher",
              source: "SAVED",
              working_days: [1, 2, 3, 4, 5, 6],
              unavailable_slots: [
                { dayOfWeek: 2, periodNo: 3 },
                { dayOfWeek: 2, periodNo: 4 },
              ],
              max_periods_per_day: 5,
              max_periods_per_week: 25,
              leave: [],
              periods_by_day: {},
            },
          ],
        });
      return Promise.resolve({ data: [] });
    });
    render(<TimetableGenerationPanel {...props} />);
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: /Extra rules/ }));
    expect(await screen.findByText("Asha Rao", { selector: "strong" })).toBeInTheDocument();
    expect(
      screen.getByRole("list", { name: "What the availability marks mean" }),
    ).toBeInTheDocument();
    expect(screen.getByText("Ravi Kumar", { selector: "strong" })).toBeInTheDocument();
    expect(screen.getByText(/On leave: 10 Dec – 12 Dec/)).toBeInTheDocument();
    expect(screen.getByText("2 blocked")).toBeInTheDocument();
    expect(screen.getByText("3 teaching")).toBeInTheDocument();
    expect(screen.getByText("Automatic")).toBeInTheDocument();
    expect(screen.getByText("Saved by you")).toBeInTheDocument();
    // Asha does not work Saturday (off); Ravi does.
    expect(screen.getAllByText("Off")).toHaveLength(1);
  });

  const overviewRow = {
    staff_profile_id: "staff-1",
    full_name: "Asha Rao",
    designation: "Teacher",
    source: "AUTOMATIC",
    working_days: [1, 2, 3, 4, 5],
    unavailable_slots: [{ dayOfWeek: 1, periodNo: 2 }],
    max_periods_per_day: 6,
    max_periods_per_week: 30,
    leave: [],
    periods_by_day: {},
  };
  async function openExtras() {
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) =>
      url.endsWith("/teacher-availability/overview")
        ? Promise.resolve({ data: [overviewRow] })
        : Promise.resolve({ data: [] }),
    );
    render(<TimetableGenerationPanel {...props} />);
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: /Extra rules/ }));
    await screen.findByText("Asha Rao", { selector: "strong" });
  }

  it("edits one teacher in a side drawer that can be closed, and saves what was changed", async () => {
    await openExtras();
    // No edit form on the page until Change is pressed.
    expect(screen.queryByLabelText("Most periods a day")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Change Asha Rao" }));
    const drawer = await screen.findByRole("dialog", { name: "Change Asha Rao's availability" });
    // Cancel closes it without saving.
    fireEvent.click(within(drawer).getByRole("button", { name: "Cancel" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(api.put).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Change Asha Rao" }));
    const again = await screen.findByRole("dialog", { name: "Change Asha Rao's availability" });
    // Saturday on, Monday period 2 removed, Tuesday period 3 added.
    fireEvent.click(within(again).getByRole("button", { name: "Sat" }));
    expect(within(again).getByRole("button", { name: "Sat" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    fireEvent.click(within(again).getByRole("button", { name: "Remove Monday, period 2" }));
    fireEvent.change(within(again).getByLabelText("Day"), { target: { value: "2" } });
    fireEvent.change(within(again).getByLabelText("Period"), { target: { value: "3" } });
    fireEvent.click(within(again).getByRole("button", { name: "Add" }));
    (api.put as ReturnType<typeof vi.fn>).mockResolvedValue({ data: {} });
    fireEvent.click(within(again).getByRole("button", { name: "Save" }));
    await waitFor(() => expect(api.put).toHaveBeenCalled());
    expect((api.put as ReturnType<typeof vi.fn>).mock.calls[0][1]).toMatchObject({
      staffProfileId: "staff-1",
      workingDays: [1, 2, 3, 4, 5, 6],
      unavailableSlots: [{ dayOfWeek: 2, periodNo: 3 }],
    });
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(screen.getByText("Asha Rao's availability saved.")).toBeInTheDocument();
  });

  it("keeps the drawer open and shows the reason when saving fails", async () => {
    await openExtras();
    fireEvent.click(screen.getByRole("button", { name: "Change Asha Rao" }));
    const drawer = await screen.findByRole("dialog");
    (api.put as ReturnType<typeof vi.fn>).mockRejectedValue({
      response: { status: 400, data: { message: "Too many periods." } },
    });
    fireEvent.click(within(drawer).getByRole("button", { name: "Save" }));
    expect(await within(drawer).findByText("Too many periods.")).toBeInTheDocument();
    expect(screen.getByRole("dialog")).toBeInTheDocument();
  });

  it("adds a fixed period from a drawer", async () => {
    await openExtras();
    expect(screen.getByText(/No fixed periods yet/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Add fixed period" }));
    const drawer = await screen.findByRole("dialog", { name: "Add fixed period" });
    expect(within(drawer).getByRole("button", { name: "Save" })).toBeDisabled();
    fireEvent.change(within(drawer).getByLabelText(/^Class/), { target: { value: "section-1" } });
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({ data: {} });
    fireEvent.click(within(drawer).getByRole("button", { name: "Save" }));
    await waitFor(() => expect(api.post).toHaveBeenCalled());
    expect((api.post as ReturnType<typeof vi.fn>).mock.calls[0][1]).toMatchObject({
      sectionId: "section-1",
      label: "Assembly",
      dayOfWeek: 1,
      periodNo: 1,
    });
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("only lets the timetable start inside the chosen school year", async () => {
    render(
      <TimetableGenerationPanel
        {...props}
        sessionStart="2099-01-01"
        sessionEnd="2099-12-31"
        sessionLabel="2099"
      />,
    );
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    const start = screen.getByLabelText(/Timetable starts/) as HTMLInputElement;
    // Today is before this year starts, so the start moves to the first day (shown day-month-year).
    expect(start.value).toBe("01-01-2099");
    expect(
      screen.getByText("Pick a day in school year 2099: 01-01-2099 to 31-12-2099."),
    ).toBeInTheDocument();
  });

  it("moves today into the school year", () => {
    expect(startInside("2026-12-08", "2027-01-01", "2027-12-31")).toBe("2027-01-01");
    expect(startInside("2028-02-01", "2027-01-01", "2027-12-31")).toBe("2027-12-31");
    expect(startInside("2027-03-01", "2027-01-01", "2027-12-31")).toBe("2027-03-01");
    expect(startInside("2027-03-01", "", "")).toBe("2027-03-01");
  });

  it("shows one count and a short fix list instead of repeating the same problem", async () => {
    const missing = (subject: string, cls: string) => ({
      message: "Set how many periods a week " + subject + " gets in " + cls,
      kind: "MISSING_WEEKLY_PERIODS",
      subjectName: subject,
      targetName: cls,
    });
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({
      data: {
        generation_run_id: "run-1",
        status: "DRAFT",
        seed: 1,
        placed_period_count: 160,
        unplaced_period_count: 20,
        report_json: {
          feasible: false,
          feasibilityIssues: [
            {
              message: "x",
              kind: "TEACHER_OVERLOADED",
              teacherName: "Rahul Verma",
              assigned: 40,
              capacity: 30,
            },
            {
              message: "y",
              kind: "TEACHER_OVERLOADED",
              teacherName: "Sanjay Patil",
              assigned: 40,
              capacity: 30,
            },
          ],
          configurationIssues: [
            missing("COMPUTER", "Class 1 A"),
            missing("COMPUTER", "Class 1 B"),
            missing("ENGLISH", "Class 1 A"),
          ],
          unplaced: Array.from({ length: 20 }, (_, i) => ({
            subjectName: "COMPUTER",
            periodOrdinal: i + 1,
            reason: "The teacher's limit has been reached.",
          })),
        },
        slots: [],
      },
    });
    render(<TimetableGenerationPanel {...props} />);
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: "Make timetable" }));
    expect(await screen.findByText("160 of 180 periods placed")).toBeInTheDocument();
    // One line per teacher, each with a button that fixes it right here.
    expect(
      screen.getByText("Rahul Verma has 40 periods a week, but only 30 fit"),
    ).toBeInTheDocument();
    expect(
      screen.getByText("Sanjay Patil has 40 periods a week, but only 30 fit"),
    ).toBeInTheDocument();
    expect(
      screen.getByText("Periods a week not set for 2 classes (3 subjects)"),
    ).toBeInTheDocument();
    expect(
      screen.getByText(/Class 1 A \(2\), Class 1 B \(1\)\. These classes are left out/),
    ).toBeInTheDocument();
    expect(screen.getByText("20 periods could not be placed")).toBeInTheDocument();
    expect(
      screen.getAllByRole("listitem").filter((li) => li.classList.contains("tg-fix")),
    ).toHaveLength(4);
    expect(screen.getByRole("button", { name: "Publish timetable" })).toBeDisabled();
    expect(screen.getByText("Publish opens once every period is placed.")).toBeInTheDocument();
    // The button opens the periods-a-week table right here, in a side panel (no page change).
    fireEvent.click(screen.getByRole("button", { name: "Set periods a week" }));
    expect(await screen.findByRole("dialog", { name: "Set periods a week" })).toBeInTheDocument();
    expect(screen.getByText("Step 2 of 2")).toBeInTheDocument();
  });

  it("gives a class to another teacher from the fix list and keeps the screen in place", async () => {
    const grid = [
      {
        subject_allocation_id: "alloc-hindi-a",
        class_name: "UKG",
        section_name: "A",
        subject_name: "HINDI",
        teacher_name: "Rahul Verma",
        periods_per_week: 40,
      },
    ];
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) => {
      if (url.endsWith("/requirements/grid")) return Promise.resolve({ data: grid });
      if (url.endsWith("/teachers"))
        return Promise.resolve({
          data: [
            {
              staff_profile_id: "s-rahul",
              full_name: "Rahul Verma",
              staff_assignment_id: "as-rahul",
              designation: "Teacher",
            },
            {
              staff_profile_id: "s-asha",
              full_name: "Asha Rao",
              staff_assignment_id: "as-asha",
              designation: "Teacher",
            },
          ],
        });
      return Promise.resolve({ data: [] });
    });
    (api.post as ReturnType<typeof vi.fn>).mockImplementation((url: string) =>
      url.endsWith("/allocations/give-to-teacher")
        ? Promise.resolve({ data: {} })
        : Promise.resolve({
            data: {
              generation_run_id: "run-1",
              status: "DRAFT",
              seed: 1,
              placed_period_count: 140,
              unplaced_period_count: 0,
              report_json: {
                feasible: false,
                feasibilityIssues: [
                  {
                    message: "x",
                    kind: "TEACHER_OVERLOADED",
                    teacherName: "Rahul Verma",
                    assigned: 40,
                    capacity: 30,
                  },
                ],
              },
              slots: [],
            },
          }),
    );
    render(<TimetableGenerationPanel {...props} />);
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: "Make timetable" }));
    fireEvent.click(await screen.findByRole("button", { name: "Give classes to another teacher" }));
    const drawer = await screen.findByRole("dialog", { name: "Give classes to another teacher" });
    expect(await within(drawer).findByText("UKG A · HINDI")).toBeInTheDocument();
    expect(
      within(drawer).getByText(
        /Rahul Verma has 40 periods a week and the limit is 30\. Give away at least 10 periods\./,
      ),
    ).toBeInTheDocument();
    const give = within(drawer).getByRole("button", { name: "Give class" });
    expect(give).toBeDisabled();
    fireEvent.change(within(drawer).getByLabelText("Give to"), { target: { value: "as-asha" } });
    fireEvent.click(give);
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        "/api/tenants/tenant-1/academic/timetable/generation/allocations/give-to-teacher",
        {
          institutionId: "institution-1",
          academicSessionId: "session-1",
          subjectAllocationId: "alloc-hindi-a",
          staffAssignmentId: "as-asha",
        },
      ),
    );
    expect(await within(drawer).findByText(/UKG A HINDI now goes to Asha Rao/)).toBeInTheDocument();
  });

  it("offers publish when every period is placed", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({
      data: {
        generation_run_id: "run-2",
        status: "DRAFT",
        seed: 1,
        placed_period_count: 30,
        unplaced_period_count: 0,
        report_json: {
          feasible: true,
          feasibilityIssues: [],
          configurationIssues: [],
          unplaced: [],
        },
        slots: [],
      },
    });
    render(<TimetableGenerationPanel {...props} />);
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: "Make timetable" }));
    expect(await screen.findByText("30 of 30 periods placed")).toBeInTheDocument();
    expect(screen.getByText("Ready to publish")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Publish timetable" })).toBeEnabled();
  });

  it("shows several teachers for one subject as a check that does not block publishing", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({
      data: {
        generation_run_id: "run-3",
        status: "DRAFT",
        seed: 1,
        placed_period_count: 45,
        unplaced_period_count: 0,
        report_json: {
          feasible: true,
          feasibilityIssues: [],
          configurationIssues: [],
          unplaced: [],
          warnings: [
            {
              message: "x",
              kind: "SAME_SUBJECT_SEVERAL_TEACHERS",
              targetName: "UKG A",
              subjectName: "MATHEMATICS",
              teachers: ["Aditya Rao", "Asha Rao", "Divya Shetty"],
              periods: 15,
            },
          ],
        },
        slots: [],
      },
    });
    const onNavigate = vi.fn();
    render(<TimetableGenerationPanel {...props} onNavigate={onNavigate} />);
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: "Make timetable" }));
    expect(await screen.findByText("Check: UKG A MATHEMATICS has 3 teachers")).toBeInTheDocument();
    expect(screen.getByText("Ready to publish")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Publish timetable" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Open Subject allocations" }));
    expect(onNavigate).toHaveBeenCalledWith("/admin/setup/academic-governance?tab=allocation");
  });

  it("explains a failure and offers the button that fixes it", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockRejectedValue({
      response: {
        status: 422,
        data: {
          code: "TIMETABLE_NO_ACTIVE_ALLOCATIONS",
          message: "No teachers are given subjects yet.",
        },
      },
    });
    const onNavigate = vi.fn();
    render(<TimetableGenerationPanel {...props} onNavigate={onNavigate} />);
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: "Make timetable" }));
    expect(await screen.findByText("No teachers are given subjects yet.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Open Subject allocations" }));
    expect(onNavigate).toHaveBeenCalled();
  });

  it("offers Try again when the server cannot be reached", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockRejectedValueOnce(new Error("Network Error"));
    render(<TimetableGenerationPanel {...props} />);
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: "Make timetable" }));
    const retry = await screen.findByRole("button", { name: "Try again" });
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({
      data: {
        generation_run_id: "run-4",
        status: "DRAFT",
        seed: 1,
        placed_period_count: 1,
        unplaced_period_count: 0,
        report_json: { feasible: true },
        slots: [],
      },
    });
    fireEvent.click(retry);
    expect(await screen.findByText("1 of 1 periods placed")).toBeInTheDocument();
  });

  it("edits the published timetable as a copy and publishes the changes from a chosen day", async () => {
    const copy = {
      generation_run_id: "edit-1",
      status: "DRAFT",
      seed: 0,
      placed_period_count: 45,
      unplaced_period_count: 0,
      report_json: { kind: "EDIT_COPY", feasible: true, unplaced: [] },
      slots: [],
    };
    (api.post as ReturnType<typeof vi.fn>)
      .mockResolvedValueOnce({ data: copy })
      .mockResolvedValueOnce({ data: { ...copy, status: "PUBLISHED" } });
    render(
      <TimetableGenerationPanel {...props} sessionStart="2099-01-01" sessionEnd="2099-12-31" />,
    );
    await screen.findByText("1. Weekly periods");
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: "Edit timetable" }));
    expect(
      await screen.findByText("Editing a copy of the published timetable"),
    ).toBeInTheDocument();
    expect(screen.getByText(/keep seeing the published timetable/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Publish changes" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText(/starts on 01-01-2099/)).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Confirm publication" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(2));
    const call = (api.post as ReturnType<typeof vi.fn>).mock.calls[1];
    expect(call[0]).toContain("/runs/edit-1/publish");
    expect(call[2]).toEqual({
      params: { institutionId: "institution-1", effectiveFrom: "2099-01-01" },
    });
    expect(
      await screen.findByText(/Changes published\. They start on 01-01-2099/),
    ).toBeInTheDocument();
  });
});
