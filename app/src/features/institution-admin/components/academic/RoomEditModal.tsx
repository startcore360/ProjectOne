import { useState } from "react";
import { FormModal, SelectField, TextField } from "../../../../design-system/components";
import { useFormErrors } from "../../../../hooks";
import { institutionService, type RoomItem } from "../../api/institutionService";

type Props = {
  tenantId: string;
  institutionId: string;
  room: RoomItem;
  /** Every room of the institution, so a name clash shows under the field before anything is sent. */
  rooms: RoomItem[];
  onClose: () => void;
  onSaved: (saved: RoomItem) => void | Promise<void>;
};

const KIND_OPTIONS: { value: RoomItem["kind"]; label: string }[] = [
  { value: "CLASSROOM", label: "Classroom" },
  { value: "LAB", label: "Lab" },
  { value: "GROUND", label: "Ground" },
  { value: "HALL", label: "Hall" },
  { value: "OTHER", label: "Other" },
];

/** Same comparison as "Add many rooms" and the server: case and extra spaces do not make a name different. */
const roomKey = (name: string) => name.trim().replace(/\s+/g, " ").toLowerCase();

/**
 * WHAT: edit one room's name, type and seats.
 * HOW: the same checks as "Add room" (name 1-100 letters, a type, seats 1-10,000 or empty, no second room with the
 * same name), sent with the room's row version. A clash the server finds (409 DUPLICATE_ROOM_NAME) lands under the
 * name; "changed by someone else" shows above the form.
 * WHY: renaming is safe: timetable slots keep the room itself and show its current name.
 */
export function RoomEditModal({ tenantId, institutionId, room, rooms, onClose, onSaved }: Props) {
  const [name, setName] = useState(room.name ?? "");
  const [kind, setKind] = useState<RoomItem["kind"]>(room.kind ?? "CLASSROOM");
  const [capacity, setCapacity] = useState(room.capacity == null ? "" : String(room.capacity));
  const { fieldErrors, formError, setFieldError, clearFieldError, handleApiError, setFormError, clearAll } = useFormErrors();

  const validate = (): boolean => {
    let ok = true;
    const trimmed = name.trim();
    if (!trimmed) {
      setFieldError("name", "Enter a room name before saving.");
      ok = false;
    } else if (trimmed.length > 100) {
      setFieldError("name", "Room name must be 100 characters or fewer.");
      ok = false;
    } else if (rooms.some((item) => item.room_id !== room.room_id && item.name && roomKey(item.name) === roomKey(trimmed))) {
      setFieldError("name", "A room with this name already exists. Choose another name.");
      ok = false;
    }
    if (capacity.trim()) {
      const seats = Number(capacity);
      if (!Number.isInteger(seats) || seats < 1 || seats > 10000) {
        setFieldError("capacity", "Capacity must be a whole number from 1 to 10,000, or left empty.");
        ok = false;
      }
    }
    return ok;
  };

  const save = async () => {
    clearAll();
    if (!validate()) return;
    if (!room.row_version) {
      setFormError("The current version of this room is unavailable. Reload the page and try again.");
      return;
    }
    try {
      const saved = await institutionService.updateRoom(tenantId, institutionId, room.room_id, room.row_version, {
        name: name.trim(),
        kind,
        capacity: capacity.trim() ? Number(capacity) : null,
      });
      await onSaved(saved);
    } catch (err) {
      handleApiError(err);
      throw err;
    }
  };

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title={`Edit ${room.name || "room"}`}
      description="Change the room's name, type or seats. Timetable slots that use this room show the new name."
      onSubmit={save}
      submitLabel="Save changes"
      error={formError}
      size="sm"
    >
      <TextField
        id="edit-room-name"
        label="Room name"
        required
        maxLength={100}
        value={name}
        error={fieldErrors.name}
        onChange={(event) => {
          setName(event.target.value);
          clearFieldError("name");
        }}
      />
      <SelectField
        id="edit-room-kind"
        label="Kind"
        required
        value={kind}
        options={KIND_OPTIONS}
        error={fieldErrors.kind}
        onChange={(event) => setKind(event.target.value as RoomItem["kind"])}
      />
      <TextField
        id="edit-room-capacity"
        label="Capacity (optional)"
        type="number"
        min="1"
        max="10000"
        value={capacity}
        error={fieldErrors.capacity}
        onChange={(event) => {
          setCapacity(event.target.value);
          clearFieldError("capacity");
        }}
      />
    </FormModal>
  );
}

export default RoomEditModal;
