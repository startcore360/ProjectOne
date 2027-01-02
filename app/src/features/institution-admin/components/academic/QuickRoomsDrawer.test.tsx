import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { institutionService } from "../../api/institutionService";
import { QuickRoomsDrawer } from "./QuickRoomsDrawer";

vi.mock("../../api/institutionService", () => ({
  institutionService: { createRoomsBulk: vi.fn() },
}));

const renderDrawer = (onDone = vi.fn().mockResolvedValue(undefined)) =>
  render(
    <QuickRoomsDrawer
      tenantId="t-1"
      institutionId="i-1"
      rooms={[{ room_id: "r1", name: "Room 101", kind: "CLASSROOM", capacity: 40, status: "ACTIVE" }]}
      onClose={vi.fn()}
      onDone={onDone}
    />,
  );

describe("QuickRoomsDrawer", () => {
  beforeEach(() => vi.clearAllMocks());

  it("previews classrooms and labs and skips a room that exists", () => {
    renderDrawer();
    expect(screen.getByRole("button", { name: /Room 101.*already added/ })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Room 108" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Lab 110" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Create 9 rooms" })).toBeEnabled();
  });

  it("copies a line for the next floor", () => {
    renderDrawer();
    fireEvent.click(screen.getAllByRole("button", { name: "Copy for next floor" })[0]);
    expect(screen.getByRole("button", { name: "Room 201" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Lab 209" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Create 19 rooms" })).toBeInTheDocument();
  });

  it("lets the admin rename a room in the preview", () => {
    renderDrawer();
    fireEvent.click(screen.getByRole("button", { name: "Lab 109" }));
    const input = screen.getByRole("textbox", { name: "New name for Lab 109" });
    fireEvent.change(input, { target: { value: "Chemistry Lab" } });
    fireEvent.keyDown(input, { key: "Enter" });
    expect(screen.getByRole("button", { name: "Chemistry Lab" })).toBeInTheDocument();
  });

  it("blocks a line with a bad seat number", () => {
    renderDrawer();
    fireEvent.change(screen.getAllByLabelText("Seats (optional)")[0], { target: { value: "0" } });
    expect(screen.getByRole("alert")).toHaveTextContent(/Seats/);
    expect(screen.getByRole("button", { name: /Create/ })).toBeDisabled();
  });

  it("creates all new rooms in one call", async () => {
    vi.mocked(institutionService.createRoomsBulk).mockResolvedValue(
      Array.from({ length: 9 }, (_, i) => ({ room_id: `r${i}`, name: "", kind: "CLASSROOM" as const, capacity: 40, status: "ACTIVE" as const })),
    );
    const onDone = vi.fn().mockResolvedValue(undefined);
    renderDrawer(onDone);
    fireEvent.click(screen.getByRole("button", { name: "Create 9 rooms" }));
    expect(await screen.findByText(/Added 9 rooms/)).toBeInTheDocument();
    expect(institutionService.createRoomsBulk).toHaveBeenCalledTimes(1);
    const sent = vi.mocked(institutionService.createRoomsBulk).mock.calls[0][2];
    expect(sent).toHaveLength(9);
    expect(sent).toContainEqual({ name: "Lab 109", kind: "LAB", capacity: 30 });
    await waitFor(() => expect(onDone).toHaveBeenCalled());
  });

  it("shows the server's list when nothing was saved, and lets the admin try again", async () => {
    vi.mocked(institutionService.createRoomsBulk).mockRejectedValue(new Error("No rooms were saved. Fix these first: Lab 109: a room with this name already exists."));
    renderDrawer();
    fireEvent.click(screen.getByRole("button", { name: "Create 9 rooms" }));
    expect(await screen.findByText(/No rooms were saved/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Create 9 rooms" })).toBeEnabled();
  });
});

describe("QuickRoomsDrawer: same floor", () => {
  it("adds a lab on the same floor, numbered after the rooms", () => {
    renderDrawer();
    fireEvent.click(screen.getAllByRole("button", { name: "+ Add a lab or other room on this floor" })[0]);
    expect(screen.getByRole("button", { name: "Lab 111" })).toBeInTheDocument();
    expect(screen.getAllByLabelText("Type")).toHaveLength(3);
  });

  it("changing the type of one row leaves the other rows alone", () => {
    renderDrawer();
    fireEvent.change(screen.getAllByLabelText("Type")[1], { target: { value: "HALL" } });
    expect(screen.getAllByLabelText("Type")[0]).toHaveValue("CLASSROOM");
    expect(screen.getAllByLabelText("Type")[1]).toHaveValue("HALL");
  });
});

describe("QuickRoomsDrawer: numbers move", () => {
  it("giving the lab 106 moves the classrooms past it", () => {
    renderDrawer();
    fireEvent.change(screen.getAllByLabelText("First number")[1], { target: { value: "106" } });
    expect(screen.getByRole("button", { name: "Lab 106" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Room 106" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Room 110" })).toBeInTheDocument();
    expect(screen.queryByText(/The same room number is used twice/)).not.toBeInTheDocument();
  });
});
