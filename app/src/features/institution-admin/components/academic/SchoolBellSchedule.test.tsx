import { describe, expect, it, vi, beforeEach } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { SchoolBellSchedule } from "./SchoolBellSchedule";
import {
  institutionService,
  type InstitutionItem,
  type SchoolClassItem,
} from "../../api/institutionService";

vi.mock("../../api/institutionService", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../api/institutionService")>();
  return {
    ...actual,
    institutionService: {
      ...actual.institutionService,
      createPeriodStructure: vi.fn(),
      updatePeriodStructure: vi.fn(),
      previewPeriodStructureCopy: vi.fn(),
      copyPreviousYearPeriodStructures: vi.fn(),
      listWeeklyOff: vi.fn().mockResolvedValue([]),
    },
  };
});

const institution = {
  institutionId: "i1",
  institutionName: "Manoj School",
  institutionType: "SCHOOL",
} as InstitutionItem;
const classes = [
  { classId: "c1", className: "grade 1", status: "ACTIVE" },
  { classId: "c2", className: "grade 2", status: "ACTIVE" },
] as SchoolClassItem[];

function setup(overrides: Partial<React.ComponentProps<typeof SchoolBellSchedule>> = {}) {
  const onChanged = vi.fn().mockResolvedValue(undefined);
  render(
    <MemoryRouter>
      <SchoolBellSchedule
        tenantId="t1"
        institution={institution}
        schoolClasses={classes}
        sessions={[{ academicSessionId: "s1", sessionLabel: "2026-27", status: "ACTIVE" } as never]}
        sessionId="s1"
        onSessionChange={vi.fn()}
        structures={[]}
        onChanged={onChanged}
        onAdvanced={vi.fn()}
        {...overrides}
      />
    </MemoryRouter>,
  );
  return { onChanged };
}

const list = () =>
  within(screen.getByRole("complementary", { name: "Your school day" })).getAllByRole("listitem");

describe("SchoolBellSchedule", () => {
  beforeEach(() => {
    vi.mocked(institutionService.createPeriodStructure).mockReset();
    vi.mocked(institutionService.listWeeklyOff).mockReset().mockResolvedValue([]);
  });

  it("shows the default day straight away: 8 periods, short break and lunch", () => {
    setup();
    expect(list()).toHaveLength(10);
    expect(screen.getByText("8 periods · 08:30 to 14:45")).toBeInTheDocument();
  });

  it("asks for the number of breaks and gives each one its own name, place and length", () => {
    setup();
    fireEvent.change(screen.getByLabelText(/Number of breaks/), { target: { value: "3" } });
    expect(screen.getByRole("group", { name: "Break 3" })).toBeInTheDocument();
    expect(list()).toHaveLength(11);
    fireEvent.change(screen.getByLabelText("Break 1 name"), { target: { value: "Snacks" } });
    expect(screen.getByText("Snacks")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Number of breaks/), { target: { value: "0" } });
    expect(list()).toHaveLength(8);
  });

  it("adds optional extra classes only when asked", () => {
    setup();
    expect(screen.queryByLabelText("How many extra classes")).not.toBeInTheDocument();
    fireEvent.click(screen.getByLabelText(/Add extra classes/));
    expect(list()).toHaveLength(11);
    expect(screen.getByText("9 periods · 08:30 to 15:25")).toBeInTheDocument();
  });

  it("lets any row be changed, moved, added after, and deleted, with times following", () => {
    setup();
    fireEvent.click(within(list()[0]).getByRole("button", { name: /08:30 – 09:10/ }));
    fireEvent.change(screen.getByLabelText("Length (minutes)"), { target: { value: "50" } });
    expect(screen.getByText("08:30 – 09:20")).toBeInTheDocument();
    expect(screen.getByText("You changed the list by hand.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "+ Break after" }));
    expect(list()).toHaveLength(11);
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));
    expect(list()).toHaveLength(10);
    fireEvent.click(screen.getByRole("button", { name: "Rebuild from the answers" }));
    expect(screen.queryByText("You changed the list by hand.")).not.toBeInTheDocument();
    expect(screen.getByText("08:30 – 09:10")).toBeInTheDocument();
  });

  it("explains a wrong answer under its field and does not rebuild from it", () => {
    setup();
    fireEvent.change(screen.getByLabelText(/Each period/), { target: { value: "5" } });
    expect(screen.getByText("A period can be 10 to 120 minutes long.")).toBeInTheDocument();
    expect(list()).toHaveLength(10);
  });

  it("saves the whole day for every class that has no schedule yet", async () => {
    vi.mocked(institutionService.createPeriodStructure).mockResolvedValue({} as never);
    const { onChanged } = setup();
    fireEvent.click(screen.getByRole("button", { name: "Save bell schedule" }));
    await waitFor(() => expect(institutionService.createPeriodStructure).toHaveBeenCalled());
    const payload = vi.mocked(institutionService.createPeriodStructure).mock.calls[0][2];
    expect(payload).toMatchObject({
      academicSessionId: "s1",
      name: "School day",
      classGroupName: "School day",
      classIds: ["c1", "c2"],
      workingDays: [1, 2, 3, 4, 5],
    });
    expect(payload.slots).toHaveLength(10);
    expect(payload.slots[0]).toMatchObject({
      slotOrder: 1,
      periodNo: 1,
      startTime: "08:30",
      endTime: "09:10",
    });
    await waitFor(() => expect(onChanged).toHaveBeenCalled());
  });

  const saved = () => {
    const slot = (slotOrder: number, startTime: string, endTime: string) => ({
      slotOrder, periodNo: slotOrder, startTime, endTime, isBreak: false, breakLabel: null,
    });
    return {
      periodStructureId: "p1", name: "School day", academicSessionId: "s1", classGroupId: "g1", classIds: ["c1", "c2"],
      workingDays: [1, 2, 3, 4, 5],
      slots: [slot(1, "08:30", "09:20"), slot(2, "09:20", "10:10"), slot(3, "10:10", "11:00")],
    } as never;
  };

  it("does not save a changed schedule while an answer is wrong, and can keep the list", async () => {
    vi.mocked(institutionService.updatePeriodStructure).mockReset().mockResolvedValue({} as never);
    setup({ structures: [saved()] });
    fireEvent.click(screen.getByRole("button", { name: /Change times/ }));
    expect(screen.getByLabelText(/Number of periods/)).toHaveValue(3);
    fireEvent.change(screen.getByLabelText(/Number of periods/), { target: { value: "0" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(screen.getByText(/Correct the answers marked in red/)).toBeInTheDocument();
    expect(institutionService.updatePeriodStructure).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Keep the list as it is" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(institutionService.updatePeriodStructure).toHaveBeenCalledTimes(1));
  });

  it("asks to rebuild before saving a correct new answer, then saves the new list", async () => {
    vi.mocked(institutionService.updatePeriodStructure).mockReset().mockResolvedValue({} as never);
    setup({ structures: [saved()] });
    fireEvent.click(screen.getByRole("button", { name: /Change times/ }));
    fireEvent.change(screen.getByLabelText(/Number of periods/), { target: { value: "2" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(institutionService.updatePeriodStructure).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Rebuild from the answers" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(institutionService.updatePeriodStructure).toHaveBeenCalledTimes(1));
    expect(vi.mocked(institutionService.updatePeriodStructure).mock.calls[0][3].slots).toHaveLength(2);
  });

  it("shows the server's reason in plain words when saving fails", async () => {
    vi.mocked(institutionService.createPeriodStructure).mockImplementation(async () => {
      throw new Error("This class group already has a period structure.");
    });
    setup();
    fireEvent.click(screen.getByRole("button", { name: "Save bell schedule" }));
    await waitFor(() => expect(institutionService.createPeriodStructure).toHaveBeenCalled());
    expect(await screen.findByRole("alert")).toHaveTextContent("already has a period structure");
  });

  it("asks for classes first when the school has none", () => {
    const onAddClasses = vi.fn();
    setup({ schoolClasses: [], onAddClasses });
    fireEvent.click(screen.getByRole("button", { name: "Add classes" }));
    expect(onAddClasses).toHaveBeenCalled();
  });
});
