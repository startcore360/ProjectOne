import { describe, expect, it } from "vitest";
import { lineProblem, nextFloorNumber, numberSeries, planRooms, type RoomLine } from "./roomPlan";

const line = (over: Partial<RoomLine> = {}): RoomLine => ({
  id: "l1",
  kind: "CLASSROOM",
  name: "Room",
  first: "101",
  count: "3",
  capacity: "40",
  ...over,
});

describe("room names", () => {
  it("counts up from the first number and keeps its width", () => {
    expect(numberSeries("101", 3)).toEqual(["101", "102", "103"]);
    expect(numberSeries("G01", 3)).toEqual(["G01", "G02", "G03"]);
    expect(numberSeries("A-9", 2)).toEqual(["A-9", "A-10"]);
    expect(numberSeries("", 1)).toEqual([""]);
    expect(numberSeries("", 2)).toEqual(["1", "2"]);
  });

  it("works out the next floor's first number", () => {
    expect(nextFloorNumber("G01")).toBe("101");
    expect(nextFloorNumber("101")).toBe("201");
    expect(nextFloorNumber("1")).toBe("101");
    expect(nextFloorNumber("A-101")).toBe("A-201");
  });

  it("builds names, skips ones that exist or repeat, and uses renamed names", () => {
    const plan = planRooms(
      [line(), line({ id: "l2", kind: "LAB", name: "Lab", first: "", count: "1", capacity: "" }), line({ id: "l3", first: "103", count: "1" })],
      ["room 101"],
      { "l1:1": "Smart Class" },
    );
    // The single "Room 103" keeps 103, so the first line steps over it.
    expect(plan.map((r) => r.name)).toEqual(["Room 101", "Smart Class", "Room 104", "Lab", "Room 103"]);
    expect(plan[0].exists).toBe(true);
    expect(plan[3].capacity).toBeNull();
    // A rename to a name already in the list is skipped as a repeat.
    expect(planRooms([line({ count: "2" })], [], { "l1:1": "Room 101" })[1].repeated).toBe(true);
  });

  it("an emptied rename goes back to the made name", () => {
    expect(planRooms([line({ count: "1" })], [], { "l1:0": "  " })[0].name).toBe("Room 101");
  });

  it("explains a bad line", () => {
    expect(lineProblem(line({ count: "0" }))).toMatch(/1 to 100/);
    expect(lineProblem(line({ capacity: "0" }))).toMatch(/Seats/);
    expect(lineProblem(line({ name: "", first: "" }))).toMatch(/name/);
    expect(lineProblem(line())).toBe("");
  });
});

describe("same floor", () => {
  it("continues after a line's last room", async () => {
    const { continueNumber } = await import("./roomPlan");
    expect(continueNumber("A101", 8)).toBe("A109");
    expect(continueNumber("G01", 5)).toBe("G06");
    expect(continueNumber("", 1)).toBe("");
  });
});

describe("room numbers move around each other", () => {
  it("a single lab keeps its number and the classrooms step over it", () => {
    const plan = planRooms(
      [line({ count: "8" }), line({ id: "l2", kind: "LAB", name: "Lab", first: "106", count: "1" })],
      [],
      {},
    );
    expect(plan.map((r) => r.name)).toEqual([
      "Room 101", "Room 102", "Room 103", "Room 104", "Room 105", "Room 107", "Room 108", "Room 109", "Lab 106",
    ]);
    expect(plan.some((r) => r.clash)).toBe(false);
  });

  it("steps over a number a saved room already uses", () => {
    const plan = planRooms([line({ first: "105", count: "2" })], ["Lab 105"], {});
    expect(plan.map((r) => r.name)).toEqual(["Room 106", "Room 107"]);
  });

  it("running again finds the same rooms already added", () => {
    const plan = planRooms([line({ count: "2" })], ["Room 101", "Room 102"], {});
    expect(plan.map((r) => [r.name, r.exists])).toEqual([["Room 101", true], ["Room 102", true]]);
  });

  it("still flags a renamed room that takes another room's number", () => {
    const plan = planRooms([line({ count: "2" })], [], { "l1:1": "Hall 101" });
    expect(plan.map((r) => r.clash)).toEqual([true, true]);
  });

  it("a room with no number never clashes", () => {
    const plan = planRooms([line({ name: "Library", first: "", count: "1" })], ["Library 2"], {});
    expect(plan[0].clash).toBe(false);
  });
});
