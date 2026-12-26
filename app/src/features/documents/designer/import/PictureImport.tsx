import { useEffect, useMemo, useRef, useState, type KeyboardEvent, type PointerEvent } from "react";
import { Button, Notice, SelectField } from "../../../../design-system/components";
import { PAGE_SIZES } from "../designModel";
import type { DesignField, DesignKind } from "../designTypes";
import { paperFor, type Imported } from "./imported";
import { buildDesign, findPictures, flatten, leftovers, readWords, tidy, understand, type Flat, type Found, type PictureStyle, type Point } from "./readPicture";

type Props = {
  picture: HTMLCanvasElement; kind: DesignKind; fields: DesignField[]; schoolHasLogo: boolean;
  onDone: (imported: Imported) => Promise<void>; onCancel: () => void;
};
const CORNERS = ["Top left corner", "Top right corner", "Bottom right corner", "Bottom left corner"];
const PICTURES = [["photo", "Photo of the person"], ["logo", "School logo"], ["qrCode", "QR code"], ["barcode", "Barcode"], ["picture", "Keep as a picture"]];
const long = (a: Point, b: Point) => Math.hypot(a.x - b.x, a.y - b.y);

/** Shows a canvas inside the page, always at the width of its frame. */
function Art({ canvas }: { canvas: HTMLCanvasElement }) {
  const holder = useRef<HTMLDivElement>(null);
  useEffect(() => { holder.current?.replaceChildren(canvas); }, [canvas]);
  return <div ref={holder} className="studio-mark__art" aria-hidden="true" />;
}

/**
 * Makes a similar design from a picture: mark the corners, wait while it is read, check the list, done.
 * Everything runs in this browser. The sample person in the picture is never saved.
 */
export default function PictureImport({ picture, kind, fields, schoolHasLogo, onDone, onCancel }: Props) {
  const thing = kind === "ID_CARD" ? "card" : "certificate";
  const [corners, setCorners] = useState<Point[]>(() => {
    // A picture in the shape of a paper is most likely only the card; else start a little inside.
    const known = PAGE_SIZES[kind].some((paper) => Math.abs(Math.log(paper.width / paper.height / (picture.width / picture.height))) < 0.03);
    const inset = known ? 0 : 0.12, x = picture.width * inset, y = picture.height * inset;
    return [{ x, y }, { x: picture.width - x, y }, { x: picture.width - x, y: picture.height - y }, { x, y: picture.height - y }];
  });
  const [size, setSize] = useState("auto");
  const [part, setPart] = useState<number | null>(null);
  const [flat, setFlat] = useState<Flat | null>(null);
  const [found, setFound] = useState<Found[]>([]);
  const [chosen, setChosen] = useState("");
  const [style, setStyle] = useState<PictureStyle>("SHAPES");
  const [message, setMessage] = useState("");
  const [making, setMaking] = useState(false);
  const [newBox, setNewBox] = useState<{ from: Point; to: Point } | null>(null);
  const stop = useRef<AbortController | null>(null), count = useRef(0), frame = useRef<HTMLDivElement>(null), dragging = useRef<number | null>(null);
  useEffect(() => () => stop.current?.abort(), []);
  // The new step comes into view by itself; it is often below the screen on a laptop.
  const top = useRef<HTMLHeadingElement>(null);
  useEffect(() => { top.current?.scrollIntoView?.({ block: "start" }); top.current?.focus({ preventScroll: true }); }, [flat]);

  const place = (event: PointerEvent, width: number, height: number): Point => {
    const box = frame.current!.getBoundingClientRect();
    return { x: Math.max(0, Math.min(1, (event.clientX - box.left) / (box.width || 1))) * width, y: Math.max(0, Math.min(1, (event.clientY - box.top) / (box.height || 1))) * height };
  };
  const move = (index: number, to: Point) => setCorners((old) => old.map((corner, at) => (at === index
    ? { x: Math.max(0, Math.min(picture.width, to.x)), y: Math.max(0, Math.min(picture.height, to.y)) } : corner)));
  const paper = useMemo(() => {
    const own = PAGE_SIZES[kind].find((entry) => entry.id === size);
    const [a, b, c, d] = corners;
    return own ? { width: own.width, height: own.height } : paperFor(kind, (long(a, b) + long(d, c)) / 2, (long(a, d) + long(b, c)) / 2);
  }, [corners, kind, size]);
  // The four corners must go round the card; crossed or very flat ones would give a broken picture.
  const goodCorners = corners.every((corner, index) => {
    const next = corners[(index + 1) % 4], after = corners[(index + 2) % 4];
    return (next.x - corner.x) * (after.y - next.y) - (next.y - corner.y) * (after.x - next.x) > picture.width * picture.height * 0.004;
  });

  async function read() {
    const work = new AbortController();
    stop.current = work;
    setPart(0); setMessage("");
    // Lets the screen show "Reading" before the computer gets busy.
    await new Promise((done) => window.setTimeout(done, 30));
    try {
      const next = flatten(picture, corners, paper);
      let words: Found[] = [], places: Found[] = [];
      try {
        const lines = await readWords(next.canvas, work.signal, setPart);
        places = findPictures(next.canvas, lines).map((entry, index) => ({ ...entry, id: `p${index + 1}` }));
        words = understand(lines, kind, fields);
      } catch {
        if (work.signal.aborted) return;
        places = findPictures(next.canvas, []).map((entry, index) => ({ ...entry, id: `p${index + 1}` }));
        setMessage("The words could not be read. Draw a box around each word or line, and choose what it is.");
      }
      if (work.signal.aborted) return;
      setFound(tidy(places, words)); setFlat(next);
    } catch { setMessage("This picture could not be read. Check the four corners, or try a clearer picture."); }
    finally { if (!work.signal.aborted) setPart(null); }
  }
  function cancelReading() { stop.current?.abort(); setPart(null); }

  const change = (id: string, values: Partial<Found>) => setFound((old) => old.map((entry) => (entry.id === id ? { ...entry, ...values } : entry)));
  function addBox(box: { x: number; y: number; w: number; h: number }) {
    const id = `m${++count.current}`;
    setFound((old) => [...old, { ...box, id, text: "", as: "leave", sure: false }]);
    setChosen(id);
    window.setTimeout(() => document.getElementById(`found-${id}`)?.focus(), 0);
  }
  function boxKeys(event: KeyboardEvent, entry: Found) {
    const step = flat!.canvas.width * 0.01, [dx, dy] = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] }[event.key] ?? [0, 0];
    if (event.key === "Delete") { event.preventDefault(); setFound((old) => old.filter(({ id }) => id !== entry.id)); return; }
    if (!dx && !dy) return;
    event.preventDefault();
    change(entry.id, event.shiftKey ? { w: Math.max(6, entry.w + dx), h: Math.max(6, entry.h + dy) } : { x: Math.max(0, entry.x + dx), y: Math.max(0, entry.y + dy) });
  }
  async function make() {
    if (!flat) return;
    setMaking(true); setMessage("");
    await new Promise((done) => window.setTimeout(done, 30));
    try { await onDone(await buildDesign(flat, found, kind, style, schoolHasLogo)); }
    catch { setMessage("The design could not be made. Try again, or choose “My picture stays behind”."); setMaking(false); }
  }

  const percent = (value: number, of: number) => `${(value / of) * 100}%`;
  if (!flat) return (
    <div className="studio-import">
      <h4 ref={top} tabIndex={-1}>1. Show us the {thing}</h4>
      <p className="eds-field__hint">Drag the four dots to the corners of the {thing}. Leave out the strap, the holder and the table.</p>
      <div className="studio-check">
        <div ref={frame} className="studio-mark" style={{ aspectRatio: `${picture.width} / ${picture.height}`, maxWidth: `min(100%, calc(62vh * ${picture.width / picture.height}))` }}
          onPointerMove={(event) => { if (dragging.current !== null) move(dragging.current, place(event, picture.width, picture.height)); }}
          onPointerUp={() => { dragging.current = null; }} onPointerCancel={() => { dragging.current = null; }}>
          <Art canvas={picture} />
          <svg className="studio-mark__line" viewBox={`0 0 ${picture.width} ${picture.height}`} preserveAspectRatio="none" aria-hidden="true">
            <polygon points={corners.map((corner) => `${corner.x},${corner.y}`).join(" ")} vectorEffect="non-scaling-stroke" /></svg>
          {corners.map((corner, index) => (
            <button key={CORNERS[index]} type="button" className="studio-mark__dot" aria-label={`${CORNERS[index]}. Use the arrow keys to move it.`} disabled={part !== null}
              style={{ left: percent(corner.x, picture.width), top: percent(corner.y, picture.height) }}
              onPointerDown={(event) => { dragging.current = index; frame.current?.setPointerCapture?.(event.pointerId); }}
              onKeyDown={(event) => {
                const step = picture.width * (event.shiftKey ? 0.02 : 0.003), [dx, dy] = { ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step] }[event.key] ?? [0, 0];
                if (dx || dy) { event.preventDefault(); move(index, { x: corner.x + dx, y: corner.y + dy }); }
              }} />
          ))}
        </div>
        <div className="studio-check__side">
          <SelectField id="studio-picture-size" label="Size when printed" value={size} onChange={(event) => setSize(event.target.value)}>
            <option value="auto">Same shape as the picture ({Math.round(paper.width)} × {Math.round(paper.height)} mm)</option>
            {PAGE_SIZES[kind].map((entry) => <option key={entry.id} value={entry.id}>{entry.label}</option>)}
          </SelectField>
          {!goodCorners && <Notice tone="warning">The corners are crossed. Put each dot on its own corner.</Notice>}
          {message && <Notice tone="danger" inline>{message}</Notice>}
          {part === null
            ? <div className="studio-actions"><Button disabled={!goodCorners} onClick={() => void read()}>Read this picture</Button><Button variant="secondary" onClick={onCancel}>Cancel</Button></div>
            : <div className="studio-reading" role="status"><p>Reading the picture… {Math.round(part * 100)}%</p><progress max={1} value={part} aria-label="Reading the picture" />
              <p className="eds-field__hint">This can take up to a minute. It runs on your own computer.</p><Button size="sm" variant="secondary" onClick={cancelReading}>Stop</Button></div>}
          <p className="eds-field__hint">The photo, name and numbers in your picture are only an example. They are taken out and never saved.</p>
        </div>
      </div>
    </div>
  );

  const { canvas } = flat;
  const hasName = found.some((entry) => entry.as === "fullName"), hasPhoto = found.some((entry) => entry.as === "photo"), same = leftovers(found);
  const known = new Set(fields.map((field) => field.key));
  const label = (as: string) => as === "leave" ? "Leave out" : as === "words" ? "Same for everyone" : PICTURES.find(([key]) => key === as)?.[1] ?? fields.find((field) => field.key === as)?.label ?? as;
  return (
    <div className="studio-import">
      <h4 ref={top} tabIndex={-1}>2. Check what we found</h4>
      <p className="eds-field__hint">Choose what each thing is. Did we miss something? Draw a box around it on the picture.</p>
      <div className="studio-check">
        <div ref={frame} className="studio-mark studio-mark--draw" style={{ aspectRatio: `${canvas.width} / ${canvas.height}`, maxWidth: `min(100%, calc(66vh * ${canvas.width / canvas.height}))` }}
          onPointerDown={(event) => { if ((event.target as Element).closest("button")) return; frame.current?.setPointerCapture?.(event.pointerId); const from = place(event, canvas.width, canvas.height); setNewBox({ from, to: from }); }}
          onPointerMove={(event) => { if (newBox) setNewBox({ ...newBox, to: place(event, canvas.width, canvas.height) }); }}
          onPointerCancel={() => setNewBox(null)}
          onPointerUp={() => {
            if (!newBox) return;
            const box = { x: Math.min(newBox.from.x, newBox.to.x), y: Math.min(newBox.from.y, newBox.to.y), w: Math.abs(newBox.from.x - newBox.to.x), h: Math.abs(newBox.from.y - newBox.to.y) };
            setNewBox(null);
            if (box.w > 6 && box.h > 6) addBox(box);
          }}>
          <Art canvas={canvas} />
          {found.map((entry) => (
            <button key={entry.id} type="button" className="studio-mark__box" data-as={entry.as === "leave" ? "leave" : entry.as === "words" ? "words" : "live"} aria-pressed={entry.id === chosen}
              aria-label={`${label(entry.as)}${entry.text ? `: ${entry.text}` : ""}`} title={label(entry.as)}
              style={{ left: percent(entry.x, canvas.width), top: percent(entry.y, canvas.height), width: percent(entry.w, canvas.width), height: percent(entry.h, canvas.height) }}
              onClick={() => { setChosen(entry.id); document.getElementById(`found-${entry.id}`)?.focus(); }} onKeyDown={(event) => boxKeys(event, entry)} />
          ))}
          {newBox && <span className="studio-mark__new" style={{ left: percent(Math.min(newBox.from.x, newBox.to.x), canvas.width), top: percent(Math.min(newBox.from.y, newBox.to.y), canvas.height),
            width: percent(Math.abs(newBox.from.x - newBox.to.x), canvas.width), height: percent(Math.abs(newBox.from.y - newBox.to.y), canvas.height) }} />}
        </div>
        <div className="studio-check__side">
          {message && <Notice tone="warning">{message}</Notice>}
          {!hasPhoto && kind === "ID_CARD" && <Notice tone="info">We found no photo. If there is one, draw a box around it and choose “Photo of the person”.</Notice>}
          <ul className="studio-found">
            {found.map((entry) => (
              <li key={entry.id} data-chosen={entry.id === chosen || undefined}>
                <span>{entry.text ? <strong>{entry.text}</strong> : <strong>{entry.id.startsWith("m") ? "Your box" : "Picture"}</strong>}{!entry.sure && entry.as !== "leave" && <em>Please check</em>}</span>
                <span className="eds-field"><select id={`found-${entry.id}`} aria-label={`What is ${entry.text || "this"}?`} value={entry.as} onFocus={() => setChosen(entry.id)}
                  onChange={(event) => change(entry.id, { as: event.target.value, sure: true, text: entry.text || (event.target.value === "words" ? "Write your words" : "") })}>
                  <option value="leave">Leave out</option>
                  <option value="words">Same for everyone</option>
                  <optgroup label="Changes for each person">{fields.map((field) => <option key={field.key} value={field.key}>{field.label}{field.personal ? " (private)" : ""}</option>)}
                    {!known.has(entry.as) && entry.as !== "leave" && entry.as !== "words" && !PICTURES.some(([key]) => key === entry.as) && <option value={entry.as}>{entry.as}</option>}</optgroup>
                  <optgroup label="Pictures">{PICTURES.map(([key, name]) => <option key={key} value={key}>{name}</option>)}</optgroup>
                </select></span>
              </li>
            ))}
          </ul>
          <Button size="sm" variant="secondary" onClick={() => addBox({ x: canvas.width * 0.35, y: canvas.height * 0.45, w: canvas.width * 0.3, h: canvas.height * 0.06 })}>+ Add a box</Button>
          <fieldset className="studio-style"><legend>How should we make it?</legend>
            {([["SHAPES", "Make a similar design", "Best for most. You can change every colour and shape."], ["BACKGROUND", "My picture stays behind", "For artwork that is hard to copy. The details above are placed on it."]] as const).map(([value, name, about]) => (
              <label key={value}><input type="radio" name="studio-style" value={value} checked={style === value} onChange={() => setStyle(value)} /><span><strong>{name}</strong>{about}</span></label>
            ))}
          </fieldset>
          {same.length > 0 && <Notice tone="warning">These will be the same on every {thing}: {same.map((entry) => `“${entry.text}”`).join(", ")}. If one belongs to the example person, choose what it is, or leave it out.</Notice>}
          <div className="studio-actions">
            <Button busy={making} disabled={!hasName} onClick={() => void make()}>Make my design</Button>
            <Button variant="secondary" disabled={making} onClick={() => { setFlat(null); setFound([]); }}>Back</Button>
            <Button variant="tertiary" disabled={making} onClick={onCancel}>Cancel</Button>
          </div>
          {!hasName && <p className="eds-field__hint" role="status">Show us where the person's name is first. Every {thing} must have the right name.</p>}
        </div>
      </div>
    </div>
  );
}
