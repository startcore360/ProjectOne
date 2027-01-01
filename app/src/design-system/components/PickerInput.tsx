import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type ChangeEvent,
  type FocusEvent,
  type InputHTMLAttributes,
  type KeyboardEvent as ReactKeyboardEvent,
} from "react";
import { createPortal } from "react-dom";
import { Icon } from "../../components/ui/Icon";
import {
  MONTH_NAMES,
  MONTH_SHORT,
  PLACEHOLDERS,
  WEEKDAYS,
  addDays,
  addMonths,
  compareDate,
  formatDisplay,
  monthGrid,
  nowTime,
  pad,
  parseIsoDate,
  parseIsoMonth,
  parseIsoTime,
  parseTyped,
  todayParts,
  toIsoDate,
  toIsoTime,
  type DateParts,
  type PickerKind,
  type TimeParts,
} from "./dateTimeUtils";
import { announceEdit } from "./useUnsavedGuard";

type PickerInputProps = Omit<InputHTMLAttributes<HTMLInputElement>, "type" | "value" | "min" | "max"> & {
  kind: PickerKind;
  id: string;
  value?: string | number | readonly string[];
  min?: string | number;
  max?: string | number;
  onBlur?: (e: FocusEvent<HTMLInputElement>) => void;
};

type View = "days" | "months" | "years";

const asText = (v: unknown) => (typeof v === "string" ? v : typeof v === "number" ? String(v) : "");

/**
 * WHAT: the date, time, date-and-time and month boxes of the design system.
 * HOW: a text box people can type in (DD-MM-YYYY, HH:MM) plus a button that opens our own pop-up. The value is
 * still the ISO text the browser boxes used (2026-12-05, 09:30), and changes arrive as normal change events.
 * WHY: the browser pop-up cannot follow our theme. This one uses the tokens, so it matches light and dark.
 */
export default function PickerInput({
  kind,
  id,
  name,
  value,
  min,
  max,
  required,
  disabled,
  readOnly,
  onChange,
  onBlur,
  placeholder,
  "aria-describedby": describedBy,
  "aria-invalid": invalid,
  ...rest
}: PickerInputProps) {
  const stored = asText(value);
  const [draft, setDraft] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const [host, setHost] = useState<HTMLElement | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const wrapRef = useRef<HTMLDivElement>(null);
  const shown = draft ?? formatDisplay(kind, stored);

  const emit = useCallback(
    (next: string, source?: ChangeEvent<HTMLInputElement>) => {
      if (!onChange) return;
      const target = { ...(source?.target ?? {}), id, name, value: next } as unknown as EventTarget & HTMLInputElement;
      onChange({ ...(source ?? {}), target, currentTarget: target } as ChangeEvent<HTMLInputElement>);
    },
    [id, name, onChange],
  );

  const handleType = (e: ChangeEvent<HTMLInputElement>) => {
    const text = e.target.value;
    setDraft(text);
    if (!text.trim()) emit("", e);
    else emit(parseTyped(kind, text) ?? "", e);
  };

  const handleBlur = (e: FocusEvent<HTMLInputElement>) => {
    setDraft(null);
    onBlur?.(e);
  };

  const pick = (next: string) => {
    setDraft(null);
    announceEdit(inputRef.current);
    emit(next);
  };

  const closeAndFocus = () => {
    setOpen(false);
    inputRef.current?.focus();
  };

  const openPicker = () => {
    setHost(wrapRef.current?.closest<HTMLElement>('[role="dialog"]') ?? document.body);
    setOpen(true);
  };

  const onKeyDown = (e: ReactKeyboardEvent<HTMLInputElement>) => {
    if (disabled || readOnly) return;
    // The cursor can be in the field while the pop-up is open; Escape closes the pop-up only, not the window around it.
    if (e.key === "Escape" && open) {
      e.preventDefault();
      e.stopPropagation();
      setOpen(false);
      return;
    }
    if (e.key === "ArrowDown" || (e.altKey && e.key === "ArrowUp")) {
      e.preventDefault();
      openPicker();
    }
  };

  return (
    <div className="eds-picker" ref={wrapRef} data-kind={kind}>
      <input
        {...rest}
        ref={inputRef}
        id={id}
        name={name}
        type="text"
        inputMode={kind === "time" ? "numeric" : "text"}
        autoComplete="off"
        placeholder={placeholder ?? PLACEHOLDERS[kind]}
        required={required}
        disabled={disabled}
        readOnly={readOnly}
        value={shown}
        onChange={handleType}
        onBlur={handleBlur}
        onKeyDown={onKeyDown}
        onClick={(e) => {
          rest.onClick?.(e);
          // QA S5: clicking the date text opens the calendar too, not only the small icon. Not on focus,
          // so tabbing through a form never pops calendars open.
          if (!e.defaultPrevented && !open && !disabled && !readOnly) openPicker();
        }}
        aria-describedby={describedBy}
        aria-invalid={invalid}
        aria-haspopup="dialog"
        aria-expanded={open}
      />
      <button
        type="button"
        className="eds-picker__toggle"
        aria-label={kind === "time" ? "Choose time" : kind === "month" ? "Choose month" : "Choose date"}
        disabled={disabled || readOnly}
        onClick={() => (open ? setOpen(false) : openPicker())}
      >
        <Icon name={kind === "time" ? "clock" : "calendar"} size={18} />
      </button>
      {open && host && (
        <PickerPopover
          host={host}
          kind={kind}
          anchor={wrapRef}
          value={stored}
          min={asText(min)}
          max={asText(max)}
          required={Boolean(required)}
          onPick={pick}
          onClose={closeAndFocus}
        />
      )}
    </div>
  );
}

interface PopoverProps {
  host: HTMLElement;
  kind: PickerKind;
  anchor: React.RefObject<HTMLDivElement | null>;
  value: string;
  min: string;
  max: string;
  required: boolean;
  onPick: (value: string) => void;
  onClose: () => void;
}

function PickerPopover({ host, kind, anchor, value, min, max, required, onPick, onClose }: PopoverProps) {
  const hasDate = kind === "date" || kind === "datetime-local";
  const hasTime = kind === "time" || kind === "datetime-local";
  const today = useMemo(() => todayParts(), []);
  const selectedDate = hasDate ? parseIsoDate(value) : null;
  const selectedMonth = kind === "month" ? parseIsoMonth(value) : null;
  const selectedTime = hasTime ? parseIsoTime(value) : null;
  const minDate = hasDate ? parseIsoDate(min) : null;
  const maxDate = hasDate ? parseIsoDate(max) : null;
  const minMonth = kind === "month" ? parseIsoMonth(min) : null;
  const maxMonth = kind === "month" ? parseIsoMonth(max) : null;

  const startView = selectedDate ?? (kind === "month" ? { y: selectedMonth?.y ?? today.y, m: selectedMonth?.m ?? today.m, d: 1 } : today);
  const [view, setView] = useState<View>(kind === "month" ? "months" : "days");
  const [cursor, setCursor] = useState<DateParts>(
    selectedDate ?? (minDate && compareDate(today, minDate) < 0 ? minDate : maxDate && compareDate(today, maxDate) > 0 ? maxDate : startView),
  );
  const [time, setTime] = useState<TimeParts>(selectedTime ?? { h: 9, min: 0 });
  // A date typed while the pop-up is open moves the calendar to that month.
  const [seenValue, setSeenValue] = useState(value);
  if (value !== seenValue) {
    setSeenValue(value);
    if (selectedDate) setCursor(selectedDate);
    if (selectedTime) setTime(selectedTime);
  }
  const [pos, setPos] = useState<{ top: number; left: number; width: number }>({ top: 0, left: 0, width: 0 });
  const panelRef = useRef<HTMLDivElement>(null);

  const placeRef = useRef<() => void>(() => undefined);
  const place = () => {
    const box = anchor.current?.getBoundingClientRect();
    const panel = panelRef.current;
    if (!box || !panel) return;
    const width = Math.min(hasDate && hasTime ? 31 * 16 : hasDate ? 20 * 16 : kind === "month" ? 18 * 16 : 14 * 16, window.innerWidth - 16);
    const height = panel.offsetHeight;
    const left = Math.max(8, Math.min(box.left, window.innerWidth - width - 8));
    const below = box.bottom + 6;
    const top = below + height > window.innerHeight - 8 && box.top - height - 6 > 8 ? box.top - height - 6 : Math.max(8, Math.min(below, window.innerHeight - height - 8));
    setPos((prev) => (prev.top === top && prev.left === left && prev.width === width ? prev : { top, left, width }));
  };
  useLayoutEffect(() => {
    placeRef.current = place;
  });

  useLayoutEffect(() => {
    // Measure the pop-up, then place it: the one case where state is set from a layout effect.
    placeRef.current();
  }, [view, cursor.m, cursor.y]);

  useEffect(() => {
    const run = () => placeRef.current();
    window.addEventListener("resize", run);
    window.addEventListener("scroll", run, true);
    return () => {
      window.removeEventListener("resize", run);
      window.removeEventListener("scroll", run, true);
    };
  }, []);

  // Move focus into the pop-up when it opens.
  useEffect(() => {
    const target = panelRef.current?.querySelector<HTMLElement>('[data-autofocus="true"]');
    target?.focus();
  }, []);

  const inRange = (d: DateParts) => (!minDate || compareDate(d, minDate) >= 0) && (!maxDate || compareDate(d, maxDate) <= 0);
  const monthInRange = (y: number, m: number) =>
    (!minMonth || y * 12 + m >= minMonth.y * 12 + minMonth.m) && (!maxMonth || y * 12 + m <= maxMonth.y * 12 + maxMonth.m);

  const commitDate = (d: DateParts) => {
    if (!inRange(d)) return;
    if (kind === "date") {
      onPick(toIsoDate(d));
      onClose();
    } else {
      onPick(`${toIsoDate(d)}T${toIsoTime(time)}`);
      setCursor(d);
    }
  };

  const commitTime = (t: TimeParts) => {
    setTime(t);
    if (kind === "time") onPick(toIsoTime(t));
    else if (selectedDate) onPick(`${toIsoDate(selectedDate)}T${toIsoTime(t)}`);
  };

  const onPanelKey = (e: ReactKeyboardEvent<HTMLDivElement>) => {
    if (e.key === "Escape") {
      e.stopPropagation();
      e.preventDefault();
      onClose();
    }
  };

  const onDayKey = (e: ReactKeyboardEvent<HTMLButtonElement>, d: DateParts) => {
    const moves: Record<string, DateParts | undefined> = {
      ArrowLeft: addDays(d, -1),
      ArrowRight: addDays(d, 1),
      ArrowUp: addDays(d, -7),
      ArrowDown: addDays(d, 7),
      PageUp: addMonths(d, -1),
      PageDown: addMonths(d, 1),
    };
    const next = moves[e.key];
    if (!next) return;
    e.preventDefault();
    setCursor(next);
  };

  // Keep the keyboard cursor focused as it moves.
  useEffect(() => {
    if (view !== "days") return;
    const el = panelRef.current?.querySelector<HTMLElement>(`[data-day="${toIsoDate(cursor)}"]`);
    if (el && panelRef.current?.contains(document.activeElement) && document.activeElement !== el) el.focus();
  }, [cursor, view]);

  const useNow = () => {
    if (kind === "time") {
      const t = nowTime();
      commitTime(t);
      onClose();
    } else if (kind === "month") {
      if (monthInRange(today.y, today.m)) {
        onPick(`${pad(today.y, 4)}-${pad(today.m)}`);
        onClose();
      }
    } else if (inRange(today)) {
      if (kind === "date") {
        onPick(toIsoDate(today));
        onClose();
      } else {
        const t = nowTime();
        setTime(t);
        onPick(`${toIsoDate(today)}T${toIsoTime(t)}`);
        setCursor(today);
      }
    }
  };

  const yearStart = Math.floor(cursor.y / 12) * 12;

  const dialog = (
    <>
      <div className="eds-dp-backdrop" onMouseDown={onClose} aria-hidden="true" />
      <div
        ref={panelRef}
        className="eds-dp"
        role="dialog"
        aria-label={kind === "time" ? "Choose time" : kind === "month" ? "Choose month" : "Choose date"}
        data-kind={kind}
        style={{ "--dp-top": `${pos.top}px`, "--dp-left": `${pos.left}px`, "--dp-width": `${pos.width}px` } as React.CSSProperties}
        onKeyDown={onPanelKey}
      >
        <div className="eds-dp__body">
          {(hasDate || kind === "month") && (
            <div className="eds-dp__calendar">
              {view === "days" && hasDate && (
                <>
                  <div className="eds-dp__head">
                    <button type="button" className="eds-dp__nav" aria-label="Previous month" onClick={() => setCursor(addMonths(cursor, -1))}>
                      <Icon name="chevron-left" size={18} />
                    </button>
                    <button type="button" className="eds-dp__title" onClick={() => setView("months")} aria-label="Choose month and year">
                      {MONTH_NAMES[cursor.m - 1]} {cursor.y}
                      <Icon name="chevron-down" size={14} />
                    </button>
                    <button type="button" className="eds-dp__nav" aria-label="Next month" onClick={() => setCursor(addMonths(cursor, 1))}>
                      <Icon name="chevron-right" size={18} />
                    </button>
                  </div>
                  <div className="eds-dp__weekdays" aria-hidden="true">
                    {WEEKDAYS.map((w) => (
                      <span key={w}>{w}</span>
                    ))}
                  </div>
                  <div className="eds-dp__grid" role="grid" aria-label={`${MONTH_NAMES[cursor.m - 1]} ${cursor.y}`}>
                    {monthGrid(cursor.y, cursor.m).map((d) => {
                      const iso = toIsoDate(d);
                      const outside = d.m !== cursor.m;
                      const selected = selectedDate && compareDate(d, selectedDate) === 0;
                      const isToday = compareDate(d, today) === 0;
                      const focusCell = compareDate(d, cursor) === 0;
                      return (
                        <button
                          key={iso}
                          type="button"
                          role="gridcell"
                          data-day={iso}
                          data-autofocus={focusCell ? "true" : undefined}
                          tabIndex={focusCell ? 0 : -1}
                          className="eds-dp__day"
                          data-outside={outside || undefined}
                          data-today={isToday || undefined}
                          aria-selected={Boolean(selected)}
                          aria-current={isToday ? "date" : undefined}
                          aria-label={`${d.d} ${MONTH_NAMES[d.m - 1]} ${d.y}`}
                          disabled={!inRange(d)}
                          onClick={() => commitDate(d)}
                          onKeyDown={(e) => onDayKey(e, d)}
                        >
                          {d.d}
                        </button>
                      );
                    })}
                  </div>
                </>
              )}

              {(view === "months" || (kind === "month" && view !== "years")) && (
                <>
                  <div className="eds-dp__head">
                    <button type="button" className="eds-dp__nav" aria-label="Previous year" onClick={() => setCursor({ ...cursor, y: cursor.y - 1 })}>
                      <Icon name="chevron-left" size={18} />
                    </button>
                    <button type="button" className="eds-dp__title" onClick={() => setView("years")} aria-label="Choose year">
                      {cursor.y}
                      <Icon name="chevron-down" size={14} />
                    </button>
                    <button type="button" className="eds-dp__nav" aria-label="Next year" onClick={() => setCursor({ ...cursor, y: cursor.y + 1 })}>
                      <Icon name="chevron-right" size={18} />
                    </button>
                  </div>
                  <div className="eds-dp__cells">
                    {MONTH_SHORT.map((label, i) => {
                      const m = i + 1;
                      const selected = kind === "month" ? selectedMonth?.y === cursor.y && selectedMonth?.m === m : selectedDate?.y === cursor.y && selectedDate?.m === m;
                      return (
                        <button
                          key={label}
                          type="button"
                          className="eds-dp__cell"
                          data-autofocus={cursor.m === m ? "true" : undefined}
                          aria-pressed={Boolean(selected)}
                          data-today={today.y === cursor.y && today.m === m ? true : undefined}
                          disabled={kind === "month" && !monthInRange(cursor.y, m)}
                          onClick={() => {
                            if (kind === "month") {
                              onPick(`${pad(cursor.y, 4)}-${pad(m)}`);
                              onClose();
                            } else {
                              setCursor({ y: cursor.y, m, d: Math.min(cursor.d, new Date(cursor.y, m, 0).getDate()) });
                              setView("days");
                            }
                          }}
                        >
                          {label}
                        </button>
                      );
                    })}
                  </div>
                </>
              )}

              {view === "years" && (
                <>
                  <div className="eds-dp__head">
                    <button type="button" className="eds-dp__nav" aria-label="Earlier years" onClick={() => setCursor({ ...cursor, y: cursor.y - 12 })}>
                      <Icon name="chevron-left" size={18} />
                    </button>
                    <span className="eds-dp__title eds-dp__title--static">
                      {yearStart} – {yearStart + 11}
                    </span>
                    <button type="button" className="eds-dp__nav" aria-label="Later years" onClick={() => setCursor({ ...cursor, y: cursor.y + 12 })}>
                      <Icon name="chevron-right" size={18} />
                    </button>
                  </div>
                  <div className="eds-dp__cells">
                    {Array.from({ length: 12 }, (_, i) => yearStart + i).map((y) => {
                      const selected = (kind === "month" ? selectedMonth?.y : selectedDate?.y) === y;
                      const blocked = (minDate && y < minDate.y) || (maxDate && y > maxDate.y) || (minMonth && y < minMonth.y) || (maxMonth && y > maxMonth.y);
                      return (
                        <button
                          key={y}
                          type="button"
                          className="eds-dp__cell"
                          data-autofocus={cursor.y === y ? "true" : undefined}
                          aria-pressed={Boolean(selected)}
                          data-today={today.y === y ? true : undefined}
                          disabled={Boolean(blocked)}
                          onClick={() => {
                            setCursor({ ...cursor, y });
                            setView(kind === "month" ? "months" : "months");
                          }}
                        >
                          {y}
                        </button>
                      );
                    })}
                  </div>
                </>
              )}
            </div>
          )}

          {hasTime && (
            <div className="eds-dp__time" role="group" aria-label="Time">
              <TimeColumn
                label="Hour"
                autoFocus={kind === "time"}
                count={24}
                selected={selectedTime?.h ?? (kind === "time" ? undefined : time.h)}
                onSelect={(h) => commitTime({ h, min: selectedTime?.min ?? time.min })}
              />
              <TimeColumn
                label="Minute"
                count={60}
                selected={selectedTime?.min ?? (kind === "time" ? undefined : time.min)}
                onSelect={(min) => commitTime({ h: selectedTime?.h ?? time.h, min })}
              />
            </div>
          )}
        </div>

        <div className="eds-dp__foot">
          <button type="button" className="eds-dp__link" onClick={useNow}>
            {kind === "time" ? "Now" : kind === "month" ? "This month" : kind === "datetime-local" ? "Now" : "Today"}
          </button>
          {!required && (
            <button
              type="button"
              className="eds-dp__link"
              onClick={() => {
                onPick("");
                onClose();
              }}
            >
              Clear
            </button>
          )}
          <button type="button" className="eds-dp__done" onClick={onClose}>
            Done
          </button>
        </div>
      </div>
    </>
  );

  return createPortal(dialog, host);
}

function TimeColumn({
  label,
  count,
  selected,
  onSelect,
  autoFocus,
}: {
  label: string;
  count: number;
  selected: number | undefined;
  onSelect: (n: number) => void;
  autoFocus?: boolean;
}) {
  const listRef = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const active = listRef.current?.querySelector<HTMLElement>('[aria-selected="true"]');
    const list = listRef.current;
    if (active && list) list.scrollTop = active.offsetTop - list.clientHeight / 2 + active.offsetHeight / 2;
  }, [selected]);

  const onKey = (e: ReactKeyboardEvent<HTMLDivElement>) => {
    if (e.key !== "ArrowDown" && e.key !== "ArrowUp") return;
    e.preventDefault();
    const current = selected ?? (e.key === "ArrowDown" ? -1 : count);
    const next = (current + (e.key === "ArrowDown" ? 1 : -1) + count) % count;
    onSelect(next);
  };

  return (
    <div className="eds-dp__col">
      <span className="eds-dp__col-label">{label}</span>
      <div ref={listRef} className="eds-dp__list" role="listbox" aria-label={label} tabIndex={0} data-autofocus={autoFocus ? "true" : undefined} onKeyDown={onKey}>
        {Array.from({ length: count }, (_, n) => (
          <button
            key={n}
            type="button"
            role="option"
            tabIndex={-1}
            aria-selected={selected === n}
            className="eds-dp__opt"
            onClick={() => onSelect(n)}
          >
            {pad(n)}
          </button>
        ))}
      </div>
    </div>
  );
}
