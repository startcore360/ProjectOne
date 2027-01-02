import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { institutionService, type RoomItem } from "../../api/institutionService";
import { RoomEditModal } from "./RoomEditModal";

vi.mock("../../api/institutionService", () => ({
  institutionService: { updateRoom: vi.fn() },
}));

const ROOM: RoomItem = { room_id: "r1", name: "Room 101", kind: "CLASSROOM", capacity: 40, status: "ACTIVE", row_version: 4 };
const OTHER: RoomItem = { room_id: "r2", name: "Science Lab", kind: "LAB", capacity: 30, status: "ACTIVE", row_version: 1 };

const renderModal = (onSaved = vi.fn().mockResolvedValue(undefined)) => {
  render(
    <RoomEditModal tenantId="t-1" institutionId="i-1" room={ROOM} rooms={[ROOM, OTHER]} onClose={vi.fn()} onSaved={onSaved} />,
  );
  return { dialog: screen.getByRole("dialog", { name: /Edit Room 101/ }), onSaved };
};

describe("RoomEditModal", () => {
  beforeEach(() => vi.clearAllMocks());

  it("starts with the room's details and saves the changes with its row version", async () => {
    const saved = { ...ROOM, name: "Room 102", kind: "HALL" as const, capacity: 120, row_version: 5 };
    vi.mocked(institutionService.updateRoom).mockResolvedValue(saved);
    const { dialog, onSaved } = renderModal();
    expect((within(dialog).getByLabelText(/Room name/) as HTMLInputElement).value).toBe("Room 101");

    fireEvent.change(within(dialog).getByLabelText(/Room name/), { target: { value: "  Room 102 " } });
    fireEvent.change(within(dialog).getByLabelText(/Kind/), { target: { value: "HALL" } });
    fireEvent.change(within(dialog).getByLabelText(/Capacity/), { target: { value: "120" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save changes" }));

    await waitFor(() =>
      expect(institutionService.updateRoom).toHaveBeenCalledWith("t-1", "i-1", "r1", 4, {
        name: "Room 102",
        kind: "HALL",
        capacity: 120,
      }),
    );
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith(saved));
  });

  it("refuses a name another room uses, ignoring case and spaces, without calling the API", async () => {
    const { dialog } = renderModal();
    fireEvent.change(within(dialog).getByLabelText(/Room name/), { target: { value: "science   LAB" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save changes" }));
    expect(await within(dialog).findByText(/A room with this name already exists/)).toBeInTheDocument();
    expect(institutionService.updateRoom).not.toHaveBeenCalled();
  });

  it("refuses 0 seats like Add room does", async () => {
    const { dialog } = renderModal();
    fireEvent.change(within(dialog).getByLabelText(/Capacity/), { target: { value: "0" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save changes" }));
    // The field's own min/max check stops it first, with the same 1 to 10,000 rule.
    await waitFor(() => expect(within(dialog).getAllByText(/from 1 to 10,?000/i).length).toBeGreaterThan(0));
    expect(institutionService.updateRoom).not.toHaveBeenCalled();
  });

  it("shows the server's duplicate-name refusal under the name field and stays open", async () => {
    vi.mocked(institutionService.updateRoom).mockRejectedValue({
      isAxiosError: true,
      response: {
        status: 409,
        data: {
          code: "DUPLICATE_ROOM_NAME",
          message: "A room with this name already exists in this institution. Choose another name.",
          fieldErrors: { name: "A room with this name already exists in this institution. Choose another name." },
        },
      },
    });
    const { dialog, onSaved } = renderModal();
    fireEvent.change(within(dialog).getByLabelText(/Room name/), { target: { value: "Room 103" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save changes" }));
    expect(await within(dialog).findByText(/already exists in this institution/)).toBeInTheDocument();
    expect(onSaved).not.toHaveBeenCalled();
  });
});
