import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { TimetableProblems, type TimetableProblem } from "./TimetableProblems";

const period = (over: Partial<TimetableProblem["periods"][number]>) => ({
  slotId: "s1",
  label: "HINDI · UKG - A",
  sectionId: "a",
  dayOfWeek: 1,
  periodNo: 1,
  status: "DRAFT",
  fromMadeTimetable: true,
  canMove: true,
  canRemove: true,
  canReturnToDraft: false,
  ...over,
});

function setup(problems: TimetableProblem[], extra: Partial<Parameters<typeof TimetableProblems>[0]> = {}) {
  const props = {
    problems,
    loading: false,
    error: "",
    busy: false,
    canBuild: true,
    onShow: vi.fn(),
    onRemove: vi.fn(),
    onReturnToDraft: vi.fn(),
    onOpenMake: vi.fn(),
    onRetry: vi.fn(),
    ...extra,
  };
  render(<TimetableProblems {...props} />);
  return props;
}

describe("TimetableProblems", () => {
  it("says so when there is nothing to fix", () => {
    setup([]);
    expect(screen.getByText(/No problems found/)).toBeInTheDocument();
  });

  it("explains a class clash and offers show and remove (remove asks first)", () => {
    const props = setup([
      {
        kind: "CLASS_CLASH",
        message: "UKG - A has two lessons on Wednesday, period 1: SCIENCE and HINDI.",
        periods: [period({ slotId: "s1" }), period({ slotId: "s2", label: "SCIENCE · UKG - A" })],
      },
    ]);
    expect(screen.getByText("Problems to fix (1)")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Show SCIENCE · UKG - A" }));
    expect(props.onShow).toHaveBeenCalledWith("s2");
    fireEvent.click(screen.getByRole("button", { name: "Remove HINDI · UKG - A" }));
    expect(props.onRemove).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Remove period" }));
    expect(props.onRemove).toHaveBeenCalledWith("s1");
  });

  it("offers to put a period published on its own back into the draft", () => {
    const props = setup([
      {
        kind: "PUBLISHED_ALONE",
        message: "HINDI for UKG - A on Monday, period 1 was published on its own.",
        periods: [period({ status: "PUBLISHED", canMove: false, canRemove: false, canReturnToDraft: true })],
      },
    ]);
    fireEvent.click(screen.getByRole("button", { name: "Put back into the draft" }));
    expect(props.onReturnToDraft).toHaveBeenCalledWith("s1");
    expect(screen.queryByRole("button", { name: /Remove/ })).not.toBeInTheDocument();
  });

  it("sends unplaced periods to Make timetable", () => {
    const props = setup([{ kind: "UNPLACED", message: "could not find a place for 20 periods", periods: [] }]);
    fireEvent.click(screen.getByRole("button", { name: "Go to Make timetable" }));
    expect(props.onOpenMake).toHaveBeenCalled();
  });

  it("shows fix buttons only to people who build the timetable", () => {
    setup(
      [{ kind: "CLASS_CLASH", message: "clash", periods: [period({})] }],
      { canBuild: false },
    );
    expect(screen.queryByRole("button", { name: /Remove/ })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Show HINDI · UKG - A" })).toBeInTheDocument();
  });

  it("offers Try again when the check fails", () => {
    const props = setup([], { error: "Network error" });
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(props.onRetry).toHaveBeenCalled();
  });
});
