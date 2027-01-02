import { memo } from "react";
import type { KeyboardEvent } from "react";

export type AttendanceStatus = "PRESENT" | "ABSENT" | "ON_APPROVED_LEAVE" | "NOT_HELD" | "";
export type RosterStudent = {
  enrollment_id: string;
  student_profile_id: string;
  student_code: string;
  full_name: string;
};

const CHOICES: Array<[AttendanceStatus, string, string]> = [
  ["PRESENT", "P", "Present"],
  ["ABSENT", "A", "Absent"],
  ["ON_APPROVED_LEAVE", "L", "Approved leave"],
];
const HOTKEYS: Record<string, Exclude<AttendanceStatus, "" | "NOT_HELD">> = {
  P: "PRESENT",
  A: "ABSENT",
  L: "ON_APPROVED_LEAVE",
  O: "ON_APPROVED_LEAVE", // the older key, kept for people who are used to it
};

type Props = {
  student: RosterStudent;
  mark: AttendanceStatus | undefined;
  notHeld: boolean;
  /** A submitted register is shown but cannot be changed here. */
  locked?: boolean;
  /** Only one row is a tab stop (roving tabindex); arrow keys move between rows. */
  isTabStop: boolean;
  onMark: (enrollmentId: string, status: AttendanceStatus) => void;
  onFocusRow: (enrollmentId: string) => void;
};

/**
 * One student in the register. Memoised so marking one student does not redraw the whole class.
 * Keys: P, A, L mark the focused row; Up and Down arrows move to the previous or next student.
 */
function Row({ student, mark, notHeld, locked = false, isTabStop, onMark, onFocusRow }: Props) {
  const id = student.enrollment_id;
  const onKeyDown = (event: KeyboardEvent<HTMLElement>) => {
    if (event.target !== event.currentTarget) return;
    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      const sibling = (
        event.key === "ArrowDown"
          ? event.currentTarget.nextElementSibling
          : event.currentTarget.previousElementSibling
      ) as HTMLElement | null;
      if (
        sibling?.getAttribute("role") === "row" &&
        sibling.tabIndex !== undefined &&
        !sibling.className.includes("--head")
      )
        sibling.focus();
      return;
    }
    const status = HOTKEYS[event.key.toUpperCase()];
    if (status && !notHeld && !locked) {
      event.preventDefault();
      onMark(id, status);
    }
  };
  return (
    <div
      role="row"
      tabIndex={isTabStop ? 0 : -1}
      onFocus={() => onFocusRow(id)}
      onKeyDown={onKeyDown}
      className={"att-roster__row" + (!notHeld && !mark ? " att-roster__row--unmarked" : "")}
    >
      <span role="cell" className="att-roster__code">
        {student.student_code || "—"}
      </span>
      <strong role="cell" className="att-roster__name">
        {student.full_name}
      </strong>
      <span role="cell" className="att-marks" aria-label={"Attendance of " + student.full_name}>
        {CHOICES.map(([status, letter, word]) => (
          <label
            key={status}
            className={
              "att-mark att-mark--" +
              status.toLowerCase() +
              (!notHeld && mark === status ? " is-on" : "") +
              (notHeld || locked ? " is-disabled" : "")
            }
          >
            <input
              type="radio"
              name={id}
              checked={notHeld ? false : mark === status}
              disabled={notHeld || locked}
              onChange={() => onMark(id, status)}
              aria-label={student.full_name + " " + status}
            />
            <span aria-hidden="true">{letter}</span>
            <small>{word}</small>
          </label>
        ))}
      </span>
    </div>
  );
}

export const AttendanceRosterRow = memo(Row);
