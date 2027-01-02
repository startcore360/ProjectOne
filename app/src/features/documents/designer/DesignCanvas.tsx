import { useEffect, useRef, useState, type KeyboardEvent, type PointerEvent } from "react";
import { itemAt, snap, svgAddress, type Snap } from "./designModel";
import type { Design, DesignItem, DesignPart, SideName } from "./designTypes";

type Corner = "nw" | "ne" | "sw" | "se";
type Drag = {
  item: DesignItem; startX: number; startY: number; corner?: Corner; moved: boolean;
  /** Selected on release when the pointer did not move: a click on a smaller item inside the selected one. */
  clickId?: string;
};
type Props = {
  design: Design; side: SideName; background: string; parts: DesignPart[];
  /** The items as they were when the server drew the parts; the pictures follow the items from there. */
  drawn: DesignItem[]; selectedId: string | null; busy: boolean;
  onSelect: (id: string | null) => void;
  /** Live values while dragging; `done` once on release, which makes one undo step. */
  onChange: (id: string, values: Partial<DesignItem>, done: boolean) => void;
  onRemove: (id: string) => void;
};

const CORNERS: { id: Corner; label: string }[] = [
  { id: "nw", label: "top left" }, { id: "ne", label: "top right" }, { id: "sw", label: "bottom left" }, { id: "se", label: "bottom right" },
];
const SMALLEST = 2;

export default function DesignCanvas({ design, side, background, parts, drawn, selectedId, busy, onSelect, onChange, onRemove }: Props) {
  const box = useRef<HTMLDivElement>(null);
  const page = useRef<HTMLDivElement>(null);
  const drag = useRef<Drag | null>(null);
  const [room, setRoom] = useState({ width: 560, height: 480 });
  const [guides, setGuides] = useState<Snap["guides"]>({});

  useEffect(() => {
    const element = box.current;
    if (!element || typeof ResizeObserver === "undefined") return;
    const measure = () => { if (element.clientWidth) setRoom({ width: element.clientWidth, height: Math.max(280, Math.min(560, window.innerHeight - 330)) }); };
    const observer = new ResizeObserver(measure);
    observer.observe(element); measure();
    window.addEventListener("resize", measure);
    return () => { observer.disconnect(); window.removeEventListener("resize", measure); };
  }, []);

  const { width, height } = design.page;
  const scale = Math.min((room.width - 32) / width, room.height / height);
  const items = design[side]?.elements ?? [];
  const selected = items.find((item) => item.id === selectedId);

  const place = (event: PointerEvent) => {
    const area = page.current!.getBoundingClientRect();
    return { x: (event.clientX - area.left) / scale, y: (event.clientY - area.top) / scale };
  };

  function press(event: PointerEvent, corner?: Corner) {
    if (event.button !== 0) return;
    const point = place(event);
    const hit = itemAt(items, point.x, point.y);
    const inside = selected && point.x >= selected.x && point.x <= selected.x + selected.w && point.y >= selected.y && point.y <= selected.y + selected.h;
    const item = corner ? selected : inside ? selected : hit;
    if (!item) { onSelect(null); return; }
    event.stopPropagation();
    page.current?.setPointerCapture?.(event.pointerId);
    drag.current = { item, startX: point.x, startY: point.y, corner, moved: false, clickId: inside && hit && hit.id !== item.id && !corner ? hit.id : undefined };
    if (item.id !== selectedId) onSelect(item.id);
  }

  function values(event: PointerEvent): Partial<DesignItem> | null {
    const current = drag.current;
    if (!current) return null;
    const point = place(event);
    const dx = point.x - current.startX, dy = point.y - current.startY;
    // A small shake of the hand is still a click.
    if (!current.moved && Math.hypot(dx, dy) * scale < 4) return null;
    current.moved = true;
    const { item, corner } = current;
    if (!corner) {
      const pulled = snap(design, side, item, item.x + dx, item.y + dy, event.altKey ? 0 : 5 / scale);
      setGuides(pulled.guides);
      return { x: pulled.x, y: pulled.y };
    }
    const left = corner.endsWith("w"), top = corner.startsWith("n");
    let w = Math.max(SMALLEST, item.w + (left ? -dx : dx)), h = Math.max(SMALLEST, item.h + (top ? -dy : dy));
    if (["PHOTO", "LOGO", "IMAGE", "QR"].includes(item.type)) {
      // Pictures keep their shape.
      const grow = Math.max(w / item.w, h / item.h);
      w = item.w * grow; h = item.h * grow;
    }
    return { w, h, x: left ? item.x + item.w - w : item.x, y: top ? item.y + item.h - h : item.y };
  }

  function move(event: PointerEvent) {
    const next = values(event);
    if (next && drag.current) onChange(drag.current.item.id, next, false);
  }

  function release(event: PointerEvent) {
    const current = drag.current;
    if (!current) return;
    const next = values(event);
    if (next) onChange(current.item.id, next, true);
    else if (current.clickId) onSelect(current.clickId);
    drag.current = null;
    setGuides({});
  }

  function keys(event: KeyboardEvent, item: DesignItem) {
    const step = event.shiftKey ? 5 : 0.5;
    const moves: Record<string, [number, number]> = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] };
    const by = moves[event.key];
    if (by) {
      event.preventDefault();
      onChange(item.id, event.ctrlKey || event.metaKey
        ? { w: Math.max(SMALLEST, item.w + by[0]), h: Math.max(SMALLEST, item.h + by[1]) }
        : { x: item.x + by[0], y: item.y + by[1] }, true);
    } else if (event.key === "Delete" || event.key === "Backspace") { event.preventDefault(); onRemove(item.id); }
    else if (event.key === "Escape") onSelect(null);
  }

  const mm = (value: number) => `${value * scale}px`;
  return (
    <div ref={box} className="studio-canvas" onPointerDown={() => onSelect(null)}>
      <div ref={page} className="studio-page" data-testid="design-page" aria-busy={busy}
        style={{ width: mm(width), height: mm(height), borderRadius: mm(design.page.radius ?? 0) }}
        onPointerDown={(event) => press(event)} onPointerMove={move} onPointerUp={release} onPointerCancel={release}>
        <div className="studio-page__art" style={{ borderRadius: mm(design.page.radius ?? 0) }} aria-hidden="true">
          {background && <img src={svgAddress(background)} alt="" draggable={false} style={{ left: 0, top: 0, width: "100%", height: "100%" }} />}
          {items.map((item) => {
            const part = parts.find((entry) => entry.id === item.id), before = drawn.find((entry) => entry.id === item.id);
            if (!part || !before || item.visible === false) return null;
            const sx = item.w / before.w, sy = item.h / before.h;
            return <img key={item.id} src={svgAddress(part.svg)} alt="" draggable={false} style={{
              left: mm(item.x + (part.x - before.x) * sx), top: mm(item.y + (part.y - before.y) * sy), width: mm(part.w * sx), height: mm(part.h * sy),
            }} />;
          })}
        </div>
        {guides.x !== undefined && <span className="studio-guide studio-guide--v" style={{ left: mm(guides.x) }} />}
        {guides.y !== undefined && <span className="studio-guide studio-guide--h" style={{ top: mm(guides.y) }} />}
        {/* One focus stop per item: Tab picks it, arrow keys move it. The pointer is handled by the page above. */}
        {items.filter((item) => item.visible !== false).map((item) => (
          <button key={item.id} type="button" className="studio-item" aria-label={`${item.name}. Arrow keys move it, Control and arrow keys change its size.`}
            aria-pressed={item.id === selectedId} onFocus={() => { if (!drag.current) onSelect(item.id); }} onKeyDown={(event) => keys(event, item)}
            style={{ left: mm(item.x), top: mm(item.y), width: mm(item.w), height: mm(item.h), transform: item.rotation ? `rotate(${Number(item.rotation)}deg)` : undefined }} />
        ))}
        {selected && selected.visible !== false && CORNERS.map(({ id, label }) => (
          <span key={id} className={`studio-corner studio-corner--${id}`} title={`Drag to change the size (${label})`} data-corner={id}
            onPointerDown={(event) => press(event, id)}
            style={{ left: mm(selected.x + (id.endsWith("e") ? selected.w : 0)), top: mm(selected.y + (id.startsWith("s") ? selected.h : 0)) }} />
        ))}
      </div>
    </div>
  );
}
