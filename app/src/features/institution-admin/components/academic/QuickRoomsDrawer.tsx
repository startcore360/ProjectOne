import { useState } from "react";
import { Button, Drawer, Notice, SelectField, TextField } from "../../../../design-system/components";
import { Icon } from "../../../../components/ui/Icon";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type RoomItem } from "../../api/institutionService";
import "../structure/QuickSetup.css";
import { continueNumber, lineProblem, nextFloorNumber, planRooms, type PlannedRoom, type RoomKind, type RoomLine } from "./roomPlan";

type Props = {
  tenantId: string;
  institutionId: string;
  rooms: RoomItem[];
  onClose: () => void;
  onDone: () => Promise<void>;
};

const KINDS: { value: RoomKind; label: string; name: string }[] = [
  { value: "CLASSROOM", label: "Classroom", name: "Room" },
  { value: "LAB", label: "Lab", name: "Lab" },
  { value: "HALL", label: "Hall", name: "Hall" },
  { value: "GROUND", label: "Ground", name: "Ground" },
  { value: "OTHER", label: "Other", name: "" },
];
const kindLabel = (kind: RoomKind) => KINDS.find((k) => k.value === kind)?.label ?? kind;
const sentence = (kind: RoomKind) => kindLabel(kind);
const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;
// Ids must never repeat, even after the page reloads code while the drawer is open (a counter restarted then,
// giving two rows one id, so editing one row changed both).
const newId = () =>
  typeof crypto !== "undefined" && "randomUUID" in crypto ? crypto.randomUUID() : `id-${Date.now()}-${Math.random()}`;
/** A row of the form. Rows with the same floorId are shown in one floor box. */
type Row = RoomLine & { floorId: string };
const newLine = (over: Partial<Row> = {}): Row => ({
  id: newId(),
  floorId: newId(),
  kind: "CLASSROOM",
  name: "Room",
  first: "101",
  count: "8",
  capacity: "40",
  ...over,
});
/** "Ground floor" for G01…, "Floor 2" for 201…, otherwise "Group n". */
const floorLabel = (row: Row | undefined, index: number) => {
  const first = row?.first.trim() ?? "";
  if (/^G\d/i.test(first)) return "Ground floor";
  const match = /(\d+)$/.exec(first);
  const value = match ? Number(match[1]) : 0;
  return value >= 100 ? `Floor ${Math.floor(value / 100)}` : `Group ${index + 1}`;
};

/**
 * WHAT: add many rooms in one go: classrooms, labs, halls, each with its own name and numbers.
 * HOW: one box per floor, one row per group of rooms in it (type, name, first number, how many, seats). The last
 * digits of the first number count up ("101" → 101…108, "G01" → G01, G02…). "Add a lab or other room on this
 * floor" adds a row inside the box; "Copy for next floor" copies the whole floor one floor up. The preview shows
 * every name; click one to rename it. Names that already exist are skipped, so running it again is safe.
 * Each room is saved with the same checks as adding one by hand.
 * WHY: a school with 30 rooms would otherwise fill the room form 30 times.
 */
export function QuickRoomsDrawer({ tenantId, institutionId, rooms, onClose, onDone }: Props) {
  const [lines, setLines] = useState<Row[]>(() => {
    const floorId = newId();
    return [
      newLine({ floorId }),
      newLine({ floorId, kind: "LAB", name: "Lab", first: "109", count: "2", capacity: "30" }),
    ];
  });
  const [edits, setEdits] = useState<Record<string, string>>({});
  const [editing, setEditing] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<{ added: number; failed: string[] } | null>(null);

  const plan = planRooms(lines, rooms.map((r) => r.name ?? ""), edits);
  const toCreate = plan.filter((room) => !room.exists && !room.repeated);
  const skipped = plan.length - toCreate.length;
  const problems = lines.map(lineProblem);
  const clashes = [...new Set(plan.filter((room) => room.clash).map((room) => room.number))];
  const blocked = problems.some(Boolean) || lines.length === 0 || clashes.length > 0;
  const done = Boolean(result && result.failed.length === 0);
  const locked = busy || done;

  const update = (id: string, change: Partial<RoomLine>) => {
    setLines((all) => all.map((line) => (line.id === id ? { ...line, ...change } : line)));
    // Changing a line regenerates its names, so renames made for it no longer apply.
    setEdits((all) => Object.fromEntries(Object.entries(all).filter(([key]) => !key.startsWith(`${id}:`))));
  };
  const changeKind = (line: RoomLine, kind: RoomKind) => {
    const oldDefault = KINDS.find((k) => k.value === line.kind)?.name ?? "";
    const newDefault = KINDS.find((k) => k.value === kind)?.name ?? "";
    // Keep a name the admin typed; swap only the default one ("Room" → "Lab").
    update(line.id, { kind, name: line.name === oldDefault ? newDefault : line.name });
  };
  const floors = [...new Set(lines.map((line) => line.floorId))];
  const rowsOf = (floorId: string) => lines.filter((line) => line.floorId === floorId);
  // Adds rows right after the last row of a floor, so each floor's rows stay together.
  const insertAfterFloor = (all: Row[], floorId: string, added: Row[]) => {
    const last = all.map((line) => line.floorId).lastIndexOf(floorId);
    return [...all.slice(0, last + 1), ...added, ...all.slice(last + 1)];
  };
  // A lab (or any other room) on this floor: a new row inside the floor box, numbered after the floor's last row.
  const sameFloor = (floorId: string) =>
    setLines((all) => {
      const last = [...all].reverse().find((line) => line.floorId === floorId);
      const count = Number(last?.count);
      const first = last && Number.isInteger(count) && count > 0 ? continueNumber(last.first, count) : "";
      return insertAfterFloor(all, floorId, [newLine({ floorId, kind: "LAB", name: "Lab", first, count: "1", capacity: last?.capacity ?? "" })]);
    });
  // The whole floor again, one floor up: 101 → 201, G01 → 101.
  const nextFloor = (floorId: string) =>
    setLines((all) => {
      const newFloor = newId();
      const copies = all
        .filter((line) => line.floorId === floorId)
        .map(({ kind, name, count, capacity, first }) => newLine({ floorId: newFloor, kind, name, count, capacity, first: nextFloorNumber(first) }));
      return insertAfterFloor(all, floorId, copies);
    });
  const addFloor = () =>
    setLines((all) => {
      const lastFirst = all[all.length - 1]?.first ?? "";
      return [...all, newLine({ first: lastFirst ? nextFloorNumber(lastFirst) : "101" })];
    });
  const removeLine = (id: string) => setLines((all) => all.filter((line) => line.id !== id));
  const rename = (room: PlannedRoom, value: string) => {
    setEdits((all) => ({ ...all, [room.key]: value }));
    setEditing(null);
  };

  // One call for every room: the server saves them all in one go, or none, and says which rooms to fix.
  const create = async () => {
    setBusy(true);
    setResult(null);
    try {
      const created = await institutionService.createRoomsBulk(
        tenantId,
        institutionId,
        toCreate.map((room) => ({ name: room.name, kind: room.kind, capacity: room.capacity })),
      );
      setResult({ added: created.length, failed: [] });
      await onDone();
    } catch (cause: unknown) {
      setResult({ added: 0, failed: [getApiErrorMessage(cause)] });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Drawer
      isOpen
      onClose={() => !busy && onClose()}
      title="Add many rooms"
      description="One box per floor, one row per kind of room. Check the names in the preview, then create. Rooms that already exist are skipped."
      size="lg"
      footer={
        <div className="qs__footer">
          <Button type="button" variant="secondary" onClick={onClose} disabled={busy}>
            {done ? "Close" : "Cancel"}
          </Button>
          {!done && (
            <Button type="button" busy={busy} disabled={blocked || toCreate.length === 0} onClick={() => void create()}>
              {busy ? `Creating ${plural(toCreate.length, "room")}…` : `Create ${plural(toCreate.length, "room")}`}
            </Button>
          )}
        </div>
      }
    >
      <div className="qs">
        {result &&
          (result.failed.length === 0 ? (
            <Notice tone="success">Added {plural(result.added, "room")}. They can now be chosen in the timetable.</Notice>
          ) : (
            <Notice tone="danger">
              {result.failed[0]}
            </Notice>
          ))}

        <fieldset className="qs__group" disabled={locked}>
          <legend>Rooms to add</legend>
          {floors.map((floorId, floorIndex) => {
            const rows = rowsOf(floorId);
            const label = floorLabel(rows[0], floorIndex);
            return (
              <div key={floorId} className="qr__line" role="group" aria-label={label}>
                <h4 className="qr__floor-title">{label}</h4>
                {rows.map((line) => {
                  const problem = problems[lines.indexOf(line)];
                  return (
                    <div key={line.id} className="qr__row">
                      <div className="qr__fields">
                        <SelectField
                          id={`${line.id}-kind`}
                          label="Type"
                          value={line.kind}
                          onChange={(e) => changeKind(line, e.target.value as RoomKind)}
                          options={KINDS.map((k) => ({ value: k.value, label: k.label }))}
                        />
                        <TextField id={`${line.id}-name`} label="Name" value={line.name} onChange={(e) => update(line.id, { name: e.target.value })} />
                        <TextField id={`${line.id}-first`} label="First number" value={line.first} onChange={(e) => update(line.id, { first: e.target.value })} />
                        <TextField id={`${line.id}-count`} label="How many" type="number" min={1} max={100} value={line.count} onChange={(e) => update(line.id, { count: e.target.value })} />
                        <TextField id={`${line.id}-capacity`} label="Seats (optional)" type="number" min={1} max={10000} value={line.capacity} onChange={(e) => update(line.id, { capacity: e.target.value })} />
                      </div>
                      {lines.length > 1 && (
                        <button
                          type="button"
                          className="app-icon-button qr__remove"
                          aria-label={`Remove ${line.name || sentence(line.kind)} ${line.first} from ${label}`.replace(/\s+/g, " ")}
                          onClick={() => removeLine(line.id)}
                        >
                          <Icon name="x" size={16} />
                        </button>
                      )}
                      {problem && (
                        <p className="eds-field__error qr__problem" role="alert">
                          {problem}
                        </p>
                      )}
                    </div>
                  );
                })}
                <div className="qr__line-actions">
                  <Button type="button" size="sm" variant="secondary" onClick={() => sameFloor(floorId)}>
                    + Add a lab or other room on this floor
                  </Button>
                  <Button type="button" size="sm" variant="secondary" onClick={() => nextFloor(floorId)}>
                    Copy for next floor
                  </Button>
                </div>
              </div>
            );
          })}
          <div>
            <Button type="button" size="sm" variant="secondary" onClick={addFloor}>
              + Add another floor
            </Button>
          </div>
          <p className="qs__muted">
            Numbers count up from the first number: 101 gives 101, 102, 103… and G01 gives G01, G02… If a lab or hall
            is given a number in that range, the classrooms skip it and move on (101–105, Lab 106, 107…). Leave the first
            number empty for one room with no number, like “Library”.
          </p>
        </fieldset>

        {clashes.length > 0 && (
          <Notice tone="danger">
            The same room number is used twice:{" "}
            {clashes
              .map((number) => `${number} (${plan.filter((room) => room.clash && room.number === number).map((room) => room.name).join(", ")})`)
              .join("; ")}
            . Change a first number, or click a name below to rename it.
            {plan.some((room) => room.clash && !plan.some((other) => other !== room && other.clash && other.number === room.number)) &&
              " A room already saved has this number."}
          </Notice>
        )}

        {!problems.some(Boolean) && lines.length > 0 && plan.length > 0 && (
          <section className="qs__preview" aria-label="Preview">
            <h3>
              Preview{" "}
              <span>
                {plural(toCreate.length, "new room")}
                {skipped > 0 ? `, ${skipped} skipped` : ""} · click a name to change it
              </span>
            </h3>
            {lines.map((line) => {
              const group = plan.filter((room) => room.lineId === line.id);
              if (group.length === 0) return null;
              return (
                <div key={line.id} className="qr__group">
                  <p className="qs__muted">
                    {kindLabel(line.kind)}
                    {line.capacity.trim() ? ` · ${line.capacity} seats` : ""}
                  </p>
                  <div className="qr__names">
                    {group.map((room) =>
                      editing === room.key ? (
                        <input
                          key={room.key}
                          className="qr__name-input"
                          aria-label={`New name for ${room.name}`}
                          defaultValue={room.name}
                          maxLength={100}
                          autoFocus
                          onBlur={(e) => rename(room, e.target.value)}
                          onKeyDown={(e) => {
                            if (e.key === "Enter") rename(room, e.currentTarget.value);
                            if (e.key === "Escape") setEditing(null);
                          }}
                        />
                      ) : (
                        <button
                          key={room.key}
                          type="button"
                          className="qr__name"
                          data-skip={room.exists || room.repeated || undefined}
                          data-clash={room.clash || undefined}
                          disabled={locked}
                          title={
                            room.exists
                              ? "Already added: skipped"
                              : room.repeated
                                ? "Same name twice: skipped"
                                : room.clash
                                  ? "This number is used by another room: change it"
                                  : "Click to change the name"
                          }
                          onClick={() => setEditing(room.key)}
                        >
                          {room.name}
                          {room.exists && <em> · already added</em>}
                          {room.repeated && <em> · repeated</em>}
                          {room.clash && <em> · same number</em>}
                        </button>
                      ),
                    )}
                  </div>
                </div>
              );
            })}
            {toCreate.length === 0 && <p className="qs__muted">All these rooms already exist, so there is nothing to add.</p>}
          </section>
        )}
      </div>
    </Drawer>
  );
}
