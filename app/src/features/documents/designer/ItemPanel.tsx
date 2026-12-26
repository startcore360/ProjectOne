import { useState, type ChangeEvent } from "react";
import { Button, Notice, SelectField, Switch, TextAreaField, TextField } from "../../../design-system/components";
import { FONTS } from "./designModel";
import type { DesignField, DesignItem, DesignLibrary } from "./designTypes";

type Props = {
  item: DesignItem; fields: DesignField[]; logo?: DesignLibrary["logo"]; uploading: boolean;
  /** `group` joins quick changes of one control (typing, dragging a slider) into one undo step. */
  onChange: (values: Record<string, unknown>, group: string) => void;
  onUpload: (file: File) => void; onRemove: () => void; onCopy: () => void; onOrder: (where: "front" | "back") => void; onClose: () => void;
};

const number = (value: unknown, fallback: number) => (typeof value === "number" ? value : fallback);
const word = (value: unknown, fallback = "") => (typeof value === "string" ? value : fallback);

export function ColourField({ id, label, value, onChange }: { id: string; label: string; value: string; onChange: (colour: string) => void }) {
  return (
    <label className="studio-colour" htmlFor={id}>
      <input id={id} type="color" value={value} onChange={(event) => onChange(event.target.value.toUpperCase())} />
      <span>{label}</span>
    </label>
  );
}

export function Choice({ label, options, value, onChange }: { label: string; options: { value: string; label: string }[]; value: string; onChange: (value: string) => void }) {
  return (
    <fieldset className="studio-choice">
      <legend>{label}</legend>
      <div className="studio-choice__row">
        {options.map((option) => (
          <button key={option.value} type="button" aria-pressed={option.value === value} onClick={() => onChange(option.value)}>{option.label}</button>
        ))}
      </div>
    </fieldset>
  );
}

function Amount({ id, label, value, min, max, step = 0.5, unit, onChange }: {
  id: string; label: string; value: number; min: number; max: number; step?: number; unit: string; onChange: (value: number) => void;
}) {
  // Kept as typed, so a half-written number ("1.") is not changed under the person's fingers.
  const [typed, setTyped] = useState<string | null>(null);
  const change = (event: ChangeEvent<HTMLInputElement>) => {
    setTyped(event.target.value);
    const next = Number(event.target.value);
    if (event.target.value.trim() !== "" && Number.isFinite(next) && next >= min && next <= max) onChange(next);
  };
  return <TextField id={id} label={`${label} (${unit})`} type="number" min={min} max={max} step={step} value={typed ?? String(Math.round(value * 100) / 100)}
    onChange={change} onBlur={() => setTyped(null)} />;
}

export default function ItemPanel({ item, fields, logo, uploading, onChange, onUpload, onRemove, onCopy, onOrder, onClose }: Props) {
  const set = (key: string) => (value: unknown) => onChange({ [key]: value }, `${item.id}-${key}`);
  const letters = item.type === "TEXT" || item.type === "DETAIL";
  const line = item.shape === "LINE";
  const usesPicture = item.type === "IMAGE";
  const personalKeys = new Set(fields.filter((field) => field.personal).map((field) => field.key));
  const usedKeys = item.type === "DETAIL" ? [word(item.field)] : [...word(item.text).matchAll(/\{\{\s*(\w+)\s*\}\}/g)].map((match) => match[1]);
  const isPrivate = usedKeys.some((key) => personalKeys.has(key));
  const fieldOptions = fields.map((field) => <option key={field.key} value={field.key}>{field.label}{field.personal ? " (private)" : ""}</option>);

  const size = number(item.size, 8);
  return (
    <section className="studio-panel" aria-label={`Change ${item.name}`}>
      <div className="studio-panel__head">
        <h3>{item.name}</h3>
        <Button size="sm" variant="tertiary" onClick={onClose}>Done</Button>
      </div>

      {item.type === "TEXT" && <>
        <TextAreaField id="studio-text" label="Words" rows={3} maxLength={2000} value={word(item.text)} onChange={(event) => set("text")(event.target.value)}
          hint="Words in {{ }} are filled in for each person." />
        <SelectField id="studio-insert" label="Add a detail to the words" value="" onChange={(event) => {
          if (event.target.value) onChange({ text: `${word(item.text)}${word(item.text) && !word(item.text).endsWith(" ") ? " " : ""}{{${event.target.value}}}` }, "insert");
        }}>
          <option value="">Choose a detail…</option>{fieldOptions}
        </SelectField>
      </>}
      {item.type === "DETAIL" && <>
        <SelectField id="studio-field" label="Which detail" value={word(item.field)} onChange={(event) => {
          const field = fields.find((entry) => entry.key === event.target.value);
          if (field) onChange({ field: field.key, label: field.label.toUpperCase(), name: field.label }, "field");
        }}>{fieldOptions}</SelectField>
        <TextField id="studio-label" label="Small label above it" maxLength={60} value={word(item.label)} onChange={(event) => set("label")(event.target.value)} />
      </>}
      {isPrivate && <Notice tone="warning">This prints a private detail. Anyone who sees the card or certificate can read it.</Notice>}

      {(usesPicture || item.type === "LOGO") && (
        <div className="studio-upload">
          <label className="eds-button eds-button--secondary eds-button--sm" htmlFor="studio-picture">{uploading ? "Uploading…" : item.type === "LOGO" ? "Upload your logo" : item.fileId ? "Change picture" : "Choose a picture"}</label>
          <input id="studio-picture" type="file" accept="image/png,image/jpeg" disabled={uploading} onChange={(event) => {
            const file = event.target.files?.[0];
            event.target.value = "";
            if (file) onUpload(file);
          }} />
          <p className="eds-field__hint">PNG or JPG, up to 10 MB. A PNG with a clear background looks best for logos, signatures and seals.</p>
        </div>
      )}
      {item.type === "PHOTO" && <p className="eds-field__hint">Each person's own photo goes here, from their profile. You can also add a missing photo when you issue the card. People without a photo get a plain box.</p>}
      {item.type === "LOGO" && (logo === "CANNOT_PRINT"
        ? <Notice tone="warning">Your school's logo in EDU 360 is an SVG file, which cannot be printed here. Upload a PNG or JPG logo above. Until then a shield is drawn.</Notice>
        : <p className="eds-field__hint">{logo === "NONE" ? "Your school has no logo in EDU 360 yet, so a shield is drawn. Upload your logo above, or ask your Admin to add it for the whole school."
          : "Your school's logo in EDU 360 is used. Upload another one above only for this design."}</p>)}
      {item.type === "BARCODE" && <p className="eds-field__hint">Holds only the number, for library, gate and office scanners. It does not open a page. It has a smallest size, so scanners can read it.</p>}
      {item.type === "QR" && <p className="eds-field__hint">Scanning this code opens a page that shows if the document is real. It always stays black and white, so phones can read it.</p>}
      {item.type === "PHOTO" && <Choice label="Photo shape" value={item.shape === "ELLIPSE" ? "circle" : number(item.radius, 0) > 0 ? "rounded" : "square"}
        options={[{ value: "rounded", label: "Rounded" }, { value: "circle", label: "Circle" }, { value: "square", label: "Square" }]}
        onChange={(value) => onChange({ shape: value === "circle" ? "ELLIPSE" : "RECT", radius: value === "rounded" ? Math.max(1, item.w * 0.15) : 0,
          ...(value === "circle" ? { h: item.w } : {}) }, "photo-shape")} />}

      {letters && <>
        <div className="studio-row">
          <div className="studio-size" role="group" aria-label="Letter size">
            <Button size="sm" variant="secondary" aria-label="Smaller letters" disabled={size <= 2.5} onClick={() => set("size")(Math.max(2.5, Math.round(size * 0.9 * 10) / 10))}>A−</Button>
            <output aria-live="polite">{Math.round(size * 10) / 10}</output>
            <Button size="sm" variant="secondary" aria-label="Bigger letters" disabled={size >= 150} onClick={() => set("size")(Math.min(150, Math.round(size * 1.1 * 10 + 1) / 10))}>A+</Button>
          </div>
          <ColourField id="studio-color" label="Letters" value={word(item.color, "#0F172A")} onChange={set("color")} />
        </div>
        <Choice label="Thickness" value={word(item.weight, "NORMAL")} onChange={set("weight")}
          options={[{ value: "NORMAL", label: "Normal" }, { value: "MEDIUM", label: "Medium" }, { value: "BOLD", label: "Bold" }]} />
        <Choice label="Position" value={word(item.align, "left")} onChange={set("align")}
          options={[{ value: "left", label: "Left" }, { value: "center", label: "Middle" }, { value: "right", label: "Right" }]} />
        <SelectField id="studio-font" label="Letter style" value={word(item.font, "MODERN")} onChange={(event) => set("font")(event.target.value)}>
          {FONTS.map((font) => <option key={font.value} value={font.value}>{font.label}</option>)}
        </SelectField>
      </>}
      {item.type === "SHAPE" && !line && Array.isArray(item.gradient) && item.gradient.length > 1 && (
        <div className="studio-row">
          {(item.gradient as string[]).map((colour, index) => <ColourField key={index} id={`studio-blend-${index}`} label={`Blend ${index + 1}`} value={colour}
            onChange={(next) => onChange({ gradient: (item.gradient as string[]).map((old, at) => (at === index ? next : old)) }, `blend-${index}`)} />)}
        </div>
      )}
      {item.type === "SHAPE" && !line && !Array.isArray(item.gradient) && <ColourField id="studio-fill" label="Fill colour" value={word(item.fill, "#FFFFFF")} onChange={set("fill")} />}
      {line && <ColourField id="studio-line" label="Line colour" value={word(item.borderColor, "#0F172A")} onChange={set("borderColor")} />}
      {item.type === "LOGO" && <ColourField id="studio-logo-color" label="Shield colour" value={word(item.color, "#FFFFFF")} onChange={set("color")} />}

      <div className="studio-actions">
        <Button size="sm" variant="secondary" onClick={onCopy}>Copy</Button>
        <Button size="sm" variant="secondary" onClick={() => onChange({ visible: false }, "hide")}>Hide</Button>
        <Button size="sm" variant="danger" onClick={onRemove}>Remove</Button>
      </div>

      <details className="studio-more">
        <summary>More options</summary>
        <div className="studio-more__body">
          <div className="studio-grid">
            <Amount key={`x${item.id}`} id="studio-x" label="From left" unit="mm" min={-300} max={450} value={item.x} onChange={set("x")} />
            <Amount key={`y${item.id}`} id="studio-y" label="From top" unit="mm" min={-300} max={450} value={item.y} onChange={set("y")} />
            <Amount key={`w${item.id}`} id="studio-w" label="Width" unit="mm" min={0.5} max={450} value={item.w} onChange={set("w")} />
            <Amount key={`h${item.id}`} id="studio-h" label="Height" unit="mm" min={0.5} max={450} value={item.h} onChange={set("h")} />
            <Amount key={`r${item.id}`} id="studio-rotation" label="Turn" unit="degrees" min={-360} max={360} step={1} value={number(item.rotation, 0)} onChange={set("rotation")} />
            {item.type !== "QR" && item.type !== "BARCODE" && <Amount key={`o${item.id}`} id="studio-opacity" label="Strength" unit="%" min={0} max={100} step={5} value={number(item.opacity, 1) * 100} onChange={(value) => set("opacity")(value / 100)} />}
            {!line && item.type !== "LOGO" && item.shape !== "PATH" && <Amount key={`c${item.id}`} id="studio-radius" label="Round corners" unit="mm" min={0} max={200} value={number(item.radius, 0)} onChange={set("radius")} />}
            <Amount key={`b${item.id}`} id="studio-border" label={line ? "Line thickness" : "Border"} unit="mm" min={0} max={20} step={0.1} value={number(item.borderWidth, 0)}
              onChange={(value) => onChange({ borderWidth: value, borderColor: word(item.borderColor, "#0F172A") }, "border")} />
          </div>
          {!line && number(item.borderWidth, 0) > 0 && <ColourField id="studio-border-color" label="Border colour" value={word(item.borderColor, "#0F172A")} onChange={set("borderColor")} />}
          {letters && <>
            <div className="studio-row">
              <Switch id="studio-behind" label="Box behind the words" checked={Boolean(word(item.fill))} onChange={(on) => onChange({ fill: on ? "#FFFFFF" : undefined, padding: on ? Math.max(1, number(item.padding, 0)) : number(item.padding, 0) }, "behind")} />
              {word(item.fill) && <ColourField id="studio-behind-color" label="Box colour" value={word(item.fill)} onChange={set("fill")} />}
            </div>
            <div className="studio-grid">
              <Amount key={`s${item.id}`} id="studio-font-size" label="Letter size" unit="points" min={2} max={200} value={size} onChange={set("size")} />
              <Amount key={`l${item.id}`} id="studio-line-height" label="Line spacing" unit="times" min={0.8} max={3} step={0.1} value={number(item.lineHeight, 1.2)} onChange={set("lineHeight")} />
            </div>
            <Switch id="studio-uppercase" label="CAPITAL LETTERS" checked={item.uppercase === true} onChange={set("uppercase")} />
          </>}
          {(item.type === "PHOTO" || item.type === "IMAGE" || item.type === "SHAPE") && !line && <Switch id="studio-shadow" label="Soft shadow" checked={item.shadow === true} onChange={set("shadow")} />}
          <div className="studio-actions">
            <Button size="sm" variant="secondary" onClick={() => onOrder("front")}>Bring to front</Button>
            <Button size="sm" variant="secondary" onClick={() => onOrder("back")}>Send to back</Button>
          </div>
        </div>
      </details>
    </section>
  );
}
