import type { RoomItem } from "../../api/institutionService";

/** Most rooms one line may create, and the capacity limits the database allows (ck_room_capacity). */
export const MAX_ROOMS_PER_LINE = 100;
export const MIN_ROOM_CAPACITY = 1;
export const MAX_ROOM_CAPACITY = 10000;

export type RoomKind = RoomItem["kind"];

/** One line of the "Add many rooms" form: e.g. Classroom, "Room", first number 101, 8 rooms, 40 seats. */
export type RoomLine = {
  id: string;
  kind: RoomKind;
  name: string;
  first: string;
  count: string;
  capacity: string;
};

export type PlannedRoom = {
  key: string;
  lineId: string;
  name: string;
  kind: RoomKind;
  capacity: number | null;
  /** A room with this name is already saved: it is skipped. */
  exists: boolean;
  /** The same name appears earlier in this plan: it is skipped. */
  repeated: boolean;
  /** The room's number (last part of the name with a digit, like "106" or "A101"), or "" when it has none. */
  number: string;
  /** Another room (new or saved) has the same number, like "Room 106" and "Hall 106". Must be fixed first. */
  clash: boolean;
};

/** The door number of a room name: its last word that has a digit in it. "Hall 106" → "106", "Library" → "". */
export function roomNumberOf(name: string): string {
  const words = name.trim().split(/\s+/);
  const last = words[words.length - 1] ?? "";
  return /\d/.test(last) ? last.toUpperCase() : "";
}

const toWhole = (value: string) => (value.trim() === "" ? Number.NaN : Number(value));

/**
 * The numbers for one line. The last digits of the first number count up and keep their width:
 * "101" → 101, 102…; "G01" → G01, G02…; "A-1" → A-1, A-2…
 * A first number with no digits gets 1, 2, 3… added. With no first number and one room, there is no number at all.
 */
export function numberSeries(first: string, count: number): string[] {
  const start = first.trim();
  if (!Number.isInteger(count) || count < 1) return [];
  const match = /^(.*?)(\d+)$/.exec(start);
  if (match) {
    const [, head, digits] = match;
    const from = Number(digits);
    return Array.from({ length: count }, (_, i) => head + String(from + i).padStart(digits.length, "0"));
  }
  if (count === 1) return [start];
  return Array.from({ length: count }, (_, i) => `${start}${i + 1}`);
}

/** The first number for the floor above: "G01" → "101", "101" → "201", "1" → "101". */
export function nextFloorNumber(first: string): string {
  const start = first.trim();
  const ground = /^G(\d+)$/i.exec(start);
  if (ground) return `1${ground[1].padStart(2, "0")}`;
  const match = /^(.*?)(\d+)$/.exec(start);
  if (!match) return start;
  const [, head, digits] = match;
  const value = Number(digits);
  const next = value >= 100 ? value + 100 : 100 + value;
  return head + String(next).padStart(digits.length, "0");
}

/** The number after a line's last room: "A101" with 8 rooms → "A109". Used to add a lab on the same floor. */
export function continueNumber(first: string, count: number): string {
  if (!/\d$/.test(first.trim())) return "";
  return numberSeries(first, count + 1)[count] ?? "";
}

/** What is wrong with one line, or "" when it is fine. */
export function lineProblem(line: RoomLine): string {
  const count = toWhole(line.count);
  if (!Number.isInteger(count) || count < 1 || count > MAX_ROOMS_PER_LINE)
    return `How many: use a whole number from 1 to ${MAX_ROOMS_PER_LINE}.`;
  if (!line.name.trim() && !line.first.trim()) return "Enter a name, a first number, or both.";
  if (line.capacity.trim() !== "") {
    const capacity = toWhole(line.capacity);
    if (!Number.isInteger(capacity) || capacity < MIN_ROOM_CAPACITY || capacity > MAX_ROOM_CAPACITY)
      return `Seats: use a whole number from ${MIN_ROOM_CAPACITY} to ${MAX_ROOM_CAPACITY.toLocaleString("en-IN")}, or leave it empty.`;
  }
  return "";
}

export const roomName = (name: string, number: string) => [name.trim(), number.trim()].filter(Boolean).join(" ");

/**
 * Every room the form will create, in order. `edits` holds names the admin changed in the preview (by key).
 * Names are compared without case and extra spaces, like the database's unique name rule.
 */
/**
 * The numbers each line gets. Smaller groups choose first (a single "Lab 106" keeps 106), then bigger groups count
 * up from their first number and step over any number already taken, by another line or by a saved room:
 * Room 101 ×8 with Lab 106 gives Room 101–105, 107–109. A saved room with the exact same name keeps its number and
 * shows as "already added", so running the form again creates nothing twice.
 * Lines whose first number does not end in digits ("Library") are not counted this way.
 */
function assignNumbers(lines: RoomLine[], existingNames: string[], norm: (name: string) => string): Map<string, string[]> {
  const savedNames = new Set(existingNames.map(norm));
  const savedNumbers = new Set(existingNames.map(roomNumberOf).filter(Boolean));
  const claimed = new Set<string>();
  const result = new Map<string, string[]>();
  const order = lines
    .map((line, index) => ({ line, index }))
    .filter(({ line }) => !lineProblem(line))
    .sort((a, b) => Number(a.line.count) - Number(b.line.count) || a.index - b.index);
  for (const { line } of order) {
    const count = Number(line.count);
    const match = /^(.*?)(\d+)$/.exec(line.first.trim());
    if (!match) {
      result.set(line.id, numberSeries(line.first, count));
      continue;
    }
    const [, head, digits] = match;
    const numbers: string[] = [];
    for (let step = 0; numbers.length < count && step < count + 1000; step += 1) {
      const number = head + String(Number(digits) + step).padStart(digits.length, "0");
      const key = number.toUpperCase();
      const sameRoomSaved = savedNames.has(norm(roomName(line.name, number)));
      if (!sameRoomSaved && (claimed.has(key) || savedNumbers.has(key))) continue;
      claimed.add(key);
      numbers.push(number);
    }
    result.set(line.id, numbers);
  }
  return result;
}

export function planRooms(lines: RoomLine[], existingNames: string[], edits: Record<string, string>): PlannedRoom[] {
  const norm = (name: string) => name.trim().replace(/\s+/g, " ").toLowerCase();
  const saved = new Set(existingNames.map(norm));
  const seen = new Set<string>();
  const numbersByLine = assignNumbers(lines, existingNames, norm);
  const out: PlannedRoom[] = [];
  for (const line of lines) {
    if (lineProblem(line)) continue;
    const capacity = line.capacity.trim() === "" ? null : Number(line.capacity);
    (numbersByLine.get(line.id) ?? []).forEach((number, index) => {
      const key = `${line.id}:${index}`;
      const name = edits[key]?.trim() || roomName(line.name, number);
      const id = norm(name);
      const exists = saved.has(id);
      const repeated = !exists && seen.has(id);
      seen.add(id);
      out.push({ key, lineId: line.id, name, kind: line.kind, capacity, exists, repeated, number: roomNumberOf(name), clash: false });
    });
  }
  // Two rooms may not share a door number, even with different names ("Room 106" and "Hall 106").
  const savedNumbers = new Set(existingNames.map(roomNumberOf).filter(Boolean));
  const counts = new Map<string, number>();
  for (const room of out) if (room.number && !room.exists && !room.repeated) counts.set(room.number, (counts.get(room.number) ?? 0) + 1);
  for (const room of out) {
    if (!room.number || room.exists || room.repeated) continue;
    room.clash = (counts.get(room.number) ?? 0) > 1 || savedNumbers.has(room.number);
  }
  return out;
}
