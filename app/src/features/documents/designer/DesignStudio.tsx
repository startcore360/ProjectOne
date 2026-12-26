import { useCallback, useEffect, useRef, useState } from "react";
import { Button, ErrorState, Notice, Panel, SelectField, SkeletonCard, SkeletonText, Switch, TextAreaField, TextField } from "../../../design-system/components";
import { feedback, useConfirm } from "../../../hooks";
import DesignCanvas from "./DesignCanvas";
import { StaffPicker } from "../../institution-admin/components/StaffPicker";
import { StudentPicker } from "../../students/components/StudentPicker";
import HtmlImport from "./import/HtmlImport";
import PictureImport from "./import/PictureImport";
import type { Imported } from "./import/imported";
import { HtmlProblem, readHtml } from "./import/readHtml";
import { openPicture } from "./import/readPicture";
import ItemPanel, { Choice, ColourField } from "./ItemPanel";
import { designApi } from "./designApi";
import { NEW_ITEMS, PAGE_SIZES, addBack, addItem, changeItem, changeSide, codeChoice, codeIsCovered, coloursOf, emptyPage, freePlace, makeItem, matchChoice, moveInFront, plainKey, removeItem, removeWrongDetails, setCodes, showsName, staleWords, svgAddress, swapColour, wrongDetails, type CodeChoice, type NewItem } from "./designModel";
import type { Design, DesignItem, DesignKind, DesignLibrary, DesignPreview, SampleKind, SideName } from "./designTypes";
import "./designer.css";

export type StudioStart = { name: string; designJson: string; layout?: string; holderType?: string; certificateType?: string };
export type StudioResult = { name: string; designJson: string; holderType: string; certificateType: string };
type Props = {
  tenantId: string; institutionId: string; kind: DesignKind;
  /** The saved design being changed; null starts with the ready-made designs. */
  start: StudioStart | null;
  /** Resolves when saved; rejects with the server's error, which is shown here. */
  onSave: (result: StudioResult) => Promise<void>; onClose: () => void;
  /** This person may look up real students or staff, so the design can be tried with one of them. */
  canTryReal?: boolean;
};
type Step = 1 | 2 | 3;

const GUIDE_KEY = "edu360-design-guide-closed";
const CERTIFICATE_TYPES = [
  { value: "BONAFIDE", label: "Bonafide" }, { value: "TRANSFER_CERTIFICATE", label: "Transfer certificate" },
  { value: "CONDUCT", label: "Conduct" }, { value: "DEGREE", label: "Degree" },
];
/** The empty page of each kind in the list of ready designs; shown as "Create your own design" instead. */
const EMPTY = ["blank", "empty"];
const CODE_HELP: Record<CodeChoice, string> = {
  QR: "Scan it with a phone. It opens a page that shows if this is real.",
  BARCODE: "Holds only the number, for library, gate and office scanners. It does not open a page, so nobody can check by phone if the card is real.",
  BOTH: "The QR code opens a page that shows if this is real. The barcode holds the number, for library, gate and office scanners.",
  NONE: "Nobody can check this card by scanning it. We advise a QR code.",
};
/** How many dots wide a picture is, or 0 when this browser cannot say. */
async function widthOf(file: File): Promise<number> {
  try { const bitmap = await createImageBitmap(file); const { width } = bitmap; bitmap.close(); return width; } catch { return 0; }
}
const guideClosed = () => { try { return localStorage.getItem(GUIDE_KEY) === "yes"; } catch { return false; } };

export default function DesignStudio({ tenantId, institutionId, kind, start, onSave, onClose, canTryReal = false }: Props) {
  const card = kind === "ID_CARD";
  const thing = card ? "card" : "certificate";
  const { confirm, dialog } = useConfirm();
  const [step, setStep] = useState<Step>(start ? 2 : 1);
  const [holderType, setHolderType] = useState(start?.holderType ?? "STUDENT");
  const [certificateType, setCertificateType] = useState(start?.certificateType ?? "BONAFIDE");
  const [library, setLibrary] = useState<DesignLibrary | null>(null);
  const [libraryError, setLibraryError] = useState("");
  const [design, setDesign] = useState<Design | null>(null);
  const [past, setPast] = useState<Design[]>([]);
  const [future, setFuture] = useState<Design[]>([]);
  const [drawn, setDrawn] = useState<{ design: Design; preview: DesignPreview; request?: unknown } | null>(null);
  const [sample, setSample] = useState<SampleKind>("NORMAL");
  const [side, setSide] = useState<SideName>("front");
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [name, setName] = useState(start?.name ?? "");
  const [error, setError] = useState("");
  const [nameError, setNameError] = useState("");
  const [drawing, setDrawing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [showGuide, setShowGuide] = useState(!guideClosed());
  const [code, setCode] = useState<string | null>(null);
  const [codeError, setCodeError] = useState("");
  const lastGroup = useRef(""), beforeDrag = useRef<Design | null>(null), order = useRef(0);
  const [changed, setChanged] = useState(false);
  // Colour boxes keep their place while a colour is being changed.
  // Paper size of an own design; null is the first size of the list.
  const [ownSize, setOwnSize] = useState(PAGE_SIZES[kind][0].id);
  const [own, setOwn] = useState(false);
  // Bringing an own file: which way is open, the opened picture, and what is happening to the file now.
  const [way, setWay] = useState<"HTML" | "PICTURE" | null>(null);
  const [picture, setPicture] = useState<HTMLCanvasElement | null>(null);
  const [fileStep, setFileStep] = useState("");
  const [notes, setNotes] = useState<string[]>([]);
  // The real person the design is tried with.
  const [personId, setPersonId] = useState("");
  // The ready designs whose words are on the page now, and the newest design, for a change from students to staff.
  const matched = useRef<DesignLibrary | null>(null), latest = useRef<Design | null>(null);
  useEffect(() => { latest.current = design; }, [design]);
  const [colourOrder, setColourOrder] = useState<string[]>([]);

  const request = useCallback((designJson: string, which: SampleKind, layout?: string) => ({
    institutionId, kind, holderType, certificateType, designJson, sample: which, layout, ...(personId ? { personId } : {}),
  }), [institutionId, kind, holderType, certificateType, personId]);

  const asked = useRef(0);
  const loadLibrary = useCallback(() => {
    const turn = ++asked.current;
    setLibraryError(""); setLibrary(null);
    designApi.library(tenantId, { institutionId, kind, holderType, certificateType }).then((next) => {
      if (turn !== asked.current) return;
      const present = latest.current, before = matched.current;
      setLibrary(next); matched.current = next;
      // Students to staff, or one certificate to another: the words of the design follow.
      const fitted = present && before ? matchChoice(present, before, next) : present;
      if (present && fitted && fitted !== present) {
        setPast((old) => [...old.slice(-59), present]); setFuture([]); setDesign(fitted); setChanged(true); lastGroup.current = "";
        setNotes(["We changed the words of your design to fit your new choice. Check them. Undo brings the old words back."]);
      }
    }).catch((cause) => { if (turn === asked.current) setLibraryError(feedback.formError(cause, "The designs could not be loaded. Check your connection and try again.")); });
  }, [tenantId, institutionId, kind, holderType, certificateType]);
  useEffect(() => { loadLibrary(); }, [loadLibrary]);

  // A saved design is opened by the server, because an older card saves only its switches and colours.
  const opened = useRef(false);
  const open = useCallback(async (saved: StudioStart) => {
    setError("");
    try {
      const preview = await designApi.preview(tenantId, request(saved.designJson, "NORMAL", saved.layout));
      const placed = JSON.parse(preview.designJson) as Design;
      setDesign(placed); setDrawn({ design: placed, preview, request });
    } catch (cause) { setError(feedback.formError(cause, "This design could not be opened. Check your connection and try again.")); }
  }, [tenantId, request]);
  useEffect(() => { if (start && !opened.current) { opened.current = true; void open(start); } }, [start, open]);

  // The server draws every change, so this screen shows exactly what the printer gets.
  useEffect(() => {
    if (!design || (drawn?.design === design && sample === "NORMAL" && drawn.request === request)) return;
    const turn = ++order.current;
    const timer = window.setTimeout(() => {
      setDrawing(true);
      designApi.preview(tenantId, request(JSON.stringify(design), sample))
        .then((preview) => { if (turn === order.current) { setDrawn({ design, preview, request: sample === "NORMAL" ? request : undefined }); setError(""); } })
        .catch((cause) => { if (turn === order.current) setError(feedback.formError(cause, "The picture could not be updated. Check your connection; your changes are still here.")); })
        .finally(() => { if (turn === order.current) setDrawing(false); });
    }, 180);
    return () => window.clearTimeout(timer);
    // `drawn` is only read to skip the picture that is already on the screen.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [design, sample, tenantId, request]);

  function change(next: Design, group = "") {
    if (!design) return;
    if (!group || group !== lastGroup.current) setPast((old) => [...old.slice(-59), design]);
    lastGroup.current = group;
    setFuture([]); setDesign(next); setChanged(true);
  }
  function undo() {
    const last = past.at(-1);
    if (!last || !design) return;
    setPast(past.slice(0, -1)); setFuture([design, ...future]); setDesign(last); lastGroup.current = "";
  }
  function redo() {
    const [next, ...rest] = future;
    if (!next || !design) return;
    setFuture(rest); setPast([...past, design]); setDesign(next); lastGroup.current = "";
  }

  function drag(id: string, values: Partial<DesignItem>, done: boolean) {
    if (!design) return;
    beforeDrag.current ??= design;
    const next = changeItem(design, side, id, values);
    setDesign(next); setChanged(true);
    if (done) {
      const before = beforeDrag.current;
      setPast((old) => [...old.slice(-59), before]); setFuture([]);
      beforeDrag.current = null; lastGroup.current = "";
    }
  }

  async function pick(designJson: string, title: string) {
    if (changed && !(await confirm({ title: "Start again with this design?", message: "Your changes to the present design will be lost.", confirmLabel: "Start again" }))) return;
    const next = JSON.parse(designJson) as Design;
    setDesign(next); setPast([]); setFuture([]); setSelectedId(null); setSide("front"); setChanged(false); setSample("NORMAL"); setColourOrder([]);
    if (!name) setName(title);
    setNotes([]); setOwn(false); setStep(2);
  }

  const mayStart = async () => !changed || confirm({ title: "Start your own design?", message: "Your changes to the present design will be lost.", confirmLabel: "Start" });
  function openOwn(next: Design, touched: boolean, toCheck: string[] = []) {
    setDesign(next); setPast([]); setFuture([]); setSelectedId(null); setSide("front"); setChanged(touched); setSample("NORMAL"); setColourOrder([]);
    if (!name) setName(`My ${thing} design`);
    setNotes(toCheck); setWay(null); setPicture(null); setOwn(true); setStep(2);
  }

  /** Create your own from an empty page. */
  async function startEmpty() {
    const base = library?.designs.find((entry) => EMPTY.includes(entry.key));
    const paper = PAGE_SIZES[kind].find((entry) => entry.id === ownSize);
    if (!base || !paper || !(await mayStart())) return;
    openOwn(emptyPage(JSON.parse(base.designJson) as Design, paper.width, paper.height), false);
  }

  /** Every own file is checked by the server first. Nothing in it is opened until the answer is "safe". */
  async function startFromFile(file: File, wanted: "HTML" | "PICTURE") {
    const html = /\.html?$/i.test(file.name);
    if (!(await mayStart())) return;
    setError(""); setPicture(null); setFileStep("Checking the file…");
    try {
      const found = await designApi.checkFile(tenantId, institutionId, kind, file);
      if (found !== wanted) { setWay(found); setError(found === "HTML" ? "This is an HTML file. Upload it here." : "This is a picture. Upload it here."); return; }
      setFileStep("The file is safe. Opening it…");
      if (found === "PICTURE") setPicture(await openPicture(file));
      else await bring(await readHtml(await file.text(), kind, library?.fields ?? []));
    } catch (cause) {
      setError(cause instanceof HtmlProblem ? cause.message : feedback.formError(cause, html ? "This file could not be used. Try the starter file." : "This picture could not be opened. Use a PNG or JPG file up to 10 MB."));
    } finally { setFileStep(""); }
  }

  /** Saves the pictures of an imported design one by one, then opens it on the design screen. */
  async function bring({ design: made, pictures, notes: toCheck }: Imported) {
    let next = made, waiting = false;
    for (const [index, entry] of pictures.entries()) {
      setFileStep(`Saving picture ${index + 1} of ${pictures.length}…`);
      const saved = await designApi.uploadPicture(tenantId, institutionId, entry.file);
      waiting ||= saved.scanStatus !== "CLEAN";
      next = entry.id === null ? changeSide(next, entry.side, (old) => ({ ...old, fileId: saved.fileId })) : changeItem(next, entry.side, entry.id, { fileId: saved.fileId });
    }
    openOwn(next, true, toCheck);
    if (waiting) lookAgain();
  }
  async function finishPicture(made: Imported) {
    setError("");
    try { await bring(made); }
    catch (cause) { setError(feedback.formError(cause, "The pictures of this design could not be saved. Check your connection and try again.")); throw cause; }
    finally { setFileStep(""); }
  }
  function lookAgain() {
    setError("A picture is in the safety check. It shows here by itself when the check is done, usually in a minute.");
    // Drawing the same design again picks the picture up once it is safe.
    for (const seconds of [5, 15, 30, 60]) window.setTimeout(() => setDesign((old) => old && { ...old }), seconds * 1000);
  }

  async function close() {
    if (changed && !(await confirm({ title: "Leave without saving?", message: "Your changes will be lost.", confirmLabel: "Leave", confirmTone: "danger" }))) return;
    onClose();
  }

  function add(what: NewItem) {
    if (!design) return;
    const added = addItem(design, side, freePlace(design, side, makeItem(what, design)));
    change(added.design); setSelectedId(added.id);
  }

  /** `wide`: how wide the picture is printed, in millimetres, to warn about a picture that would print unclear. */
  async function upload(file: File, wide: number, place: (fileId: string) => void) {
    if (!["image/png", "image/jpeg"].includes(file.type)) {
      setError(/\.html?$/i.test(file.name) ? "This is an HTML file. Go to “Start” and choose “Use my HTML file”." : "This kind of file cannot be used. Use a PNG or JPG picture.");
      return;
    }
    setUploading(true); setError("");
    try {
      const saved = await designApi.uploadPicture(tenantId, institutionId, file);
      place(saved.fileId);
      const dots = await widthOf(file);
      if (dots && dots / (wide / 25.4) < 150) setNotes([`“${file.name}” is small for this size and may print unclear. Use a picture at least ${Math.ceil((wide / 25.4) * 200 / 50) * 50} dots wide.`]);
      if (saved.scanStatus !== "CLEAN") lookAgain();
    } catch (cause) { setError(feedback.formError(cause, "The picture could not be uploaded. Use a PNG or JPG file up to 10 MB.")); }
    finally { setUploading(false); }
  }

  async function applyCode() {
    if (code === null) return;
    setCodeError("");
    try {
      const preview = await designApi.preview(tenantId, request(code, "NORMAL"));
      const next = JSON.parse(preview.designJson) as Design;
      change(next); setSelectedId(null); setSide("front"); setCode(null);
    } catch (cause) { setCodeError(feedback.formError(cause, "This code could not be used. Check it and try again.")); }
  }

  async function save() {
    if (!design) return;
    if (!named) { document.getElementById("studio-no-name")?.scrollIntoView?.({ block: "center" }); return; }
    if (!name.trim()) { setNameError("Give this design a name."); document.getElementById("studio-name")?.focus(); return; }
    setSaving(true); setError("");
    try { await onSave({ name: name.trim(), designJson: JSON.stringify(design), holderType, certificateType }); }
    catch (cause) {
      const conflict = (cause as { response?: { status?: number } })?.response?.status === 409;
      if (conflict) setError("Someone else changed this design while you were working. Close this screen, open the design again, and repeat your change.");
      else setError(feedback.formError(cause, "The design could not be saved. Check your connection and try again."));
    }
    finally { setSaving(false); }
  }

  async function download() {
    if (!design) return;
    setError("");
    try {
      const address = URL.createObjectURL(await designApi.samplePdf(tenantId, request(JSON.stringify(design), sample)));
      const link = document.createElement("a");
      link.href = address; link.download = `sample-${thing}.pdf`; link.click();
      window.setTimeout(() => URL.revokeObjectURL(address), 60_000);
    } catch (cause) { setError(feedback.formError(cause, "The sample PDF could not be made. Try again.")); }
  }

  const named = !design || showsName(design);
  const covered = design ? codeIsCovered(design) : false;
  const wrong = design && library ? wrongDetails(design, library.fields) : [], stale = design ? staleWords(design, card ? holderType : certificateType) : [];
  function changeWho(set: (value: string) => void, value: string) { set(value); setPersonId(""); setNotes([]); }
  const used = design ? coloursOf(design) : [];
  const colours = [...colourOrder.filter((colour) => used.includes(colour)), ...used.filter((colour) => !colourOrder.includes(colour))].slice(0, 8);
  const current = design?.[side] ?? null;
  const selected = current?.elements.find((item) => item.id === selectedId) ?? null;
  const drawnSide = drawn?.preview.sides.find((entry) => entry.side === side);
  const size = design && PAGE_SIZES[kind].find((entry) => entry.width === design.page.width && entry.height === design.page.height);
  const steps: { id: Step; label: string }[] = [{ id: 1, label: "Start" }, { id: 2, label: "Change it" }, { id: 3, label: "Check and save" }];

  const canvas = design && (
    <DesignCanvas design={design} side={side} background={drawnSide?.background ?? ""} parts={drawnSide?.items ?? []}
      drawn={drawn?.design[side]?.elements ?? []} selectedId={step === 2 ? selectedId : null} busy={drawing}
      onSelect={(id) => { setSelectedId(id); lastGroup.current = ""; }} onChange={drag}
      onRemove={(id) => { change(removeItem(design, side, id)); setSelectedId(null); }} />
  );
  const sides = design && (design.back || (card && step === 2)) && (
    <div className="studio-sides" role="group" aria-label="Side">
      <button type="button" aria-pressed={side === "front"} onClick={() => { setSide("front"); setSelectedId(null); }}>Front</button>
      {design.back
        ? <button type="button" aria-pressed={side === "back"} onClick={() => { setSide("back"); setSelectedId(null); }}>Back</button>
        : card && <button type="button" onClick={() => { change(addBack(design)); setSide("back"); setSelectedId(null); }}>+ Add a back side</button>}
    </div>
  );
  const who = card
    ? <SelectField id="studio-holder" label="Who is this card for?" value={holderType} onChange={(event) => changeWho(setHolderType, event.target.value)}>
        <option value="STUDENT">Students</option><option value="STAFF">Staff</option></SelectField>
    : <SelectField id="studio-type" label="Which certificate?" value={certificateType} onChange={(event) => changeWho(setCertificateType, event.target.value)}>
        {CERTIFICATE_TYPES.map((type) => <option key={type.value} value={type.value}>{type.label}</option>)}</SelectField>;
  // What would print wrong. Shown while designing and again before saving.
  const warnings = design && <>
    {!named && <div id="studio-no-name"><Notice tone="danger" inline>The person's name is not on the front, so this {thing} would be the same for everyone. Add the name before you save.
      <span className="studio-actions"><Button size="sm" variant="secondary" onClick={() => { setSide("front"); const added = addItem(design, "front", freePlace(design, "front", makeItem("name", design))); change(added.design); setSelectedId(added.id); setStep(2); }}>Add the name</Button></span></Notice></div>}
    {covered && <Notice tone="warning">The QR code or barcode may lie on something else, so it may not scan. Drag it to a free place, or make another thing smaller.</Notice>}
    {wrong.length > 0 && <Notice tone="warning">{card && holderType === "STAFF" ? "Staff do" : "This choice does"} not have: {wrong.map(plainKey).join(", ")}. {wrong.length === 1 ? "It prints" : "They print"} empty. Remove {wrong.length === 1 ? "it" : "them"}, or choose another detail.
      <span className="studio-actions"><Button size="sm" variant="secondary" onClick={() => { change(removeWrongDetails(design, library!.fields)); setSelectedId(null); }}>Remove {wrong.length === 1 ? "it" : "them"}</Button></span></Notice>}
    {stale.length > 0 && <Notice tone="warning">These words may not fit your choice: {stale.map((words) => `“${words}”`).join(", ")}. Click them to change them.</Notice>}
  </>;
  const samples = (
    <SelectField id="studio-sample" label="Try it with" value={sample} onChange={(event) => setSample(event.target.value as SampleKind)}>
      <option value="NORMAL">A normal name</option><option value="LONG_NAME">A very long name</option><option value="NO_PHOTO">No photo</option>
    </SelectField>
  );

  return (
    <Panel title={start ? `Change design: ${start.name}` : `New ${thing} design`} action={<Button size="sm" variant="secondary" onClick={() => void close()}>Close</Button>}>
      {dialog}
      <div className="app-panel__body studio">
        <ol className="studio-steps">
          {steps.map((entry) => (
            <li key={entry.id}><button type="button" aria-current={step === entry.id ? "step" : undefined} disabled={entry.id !== 1 && !design}
              onClick={() => { setStep(entry.id); setSelectedId(null); }}><span>{entry.id}</span>{entry.label}</button></li>
          ))}
          <li className="studio-steps__help"><Button size="sm" variant="tertiary" aria-expanded={showGuide} onClick={() => {
            setShowGuide(!showGuide);
            try { localStorage.setItem(GUIDE_KEY, showGuide ? "yes" : "no"); } catch { /* private window: the guide just opens again */ }
          }}>{showGuide ? "Hide help" : "How does this work?"}</Button></li>
        </ol>
        {showGuide && (
          <div className="studio-guide-box">
            {step === 1 && <p><strong>Create your own design, or start from a ready one.</strong> Nothing is final. You can change every word, colour and picture in the next step.</p>}
            {step === 2 && <ul>
              {own && <li><strong>Your own design:</strong> press the buttons under <strong>Add</strong>. Start with the name, the photo and the logo.</li>}
              <li><strong>Click</strong> anything on the {thing} to change it.</li>
              <li><strong>Drag</strong> it to move it. Drag a corner to change its size. Lines appear when things line up.</li>
              <li><strong>Colours:</strong> change one colour here, and it changes everywhere.</li>
              <li><strong>Add</strong> your signature, seal, class, roll number or any words.</li>
              <li>Made a mistake? Press <strong>Undo</strong>.</li>
            </ul>}
            {step === 3 && <p><strong>Look at it with a very long name and with no photo.</strong> Then download the sample PDF, print it at “Actual size” (100%), and scan the QR code. If all is well, save.</p>}
          </div>
        )}
        {error && <Notice tone="danger" inline={step === 1}>{error}</Notice>}
        {notes.length > 0 && step !== 1 && <Notice tone="info"><ul className="studio-notes">{notes.map((note) => <li key={note}>{note}</li>)}</ul>
          <Button size="sm" variant="tertiary" onClick={() => setNotes([])}>OK, I have read this</Button></Notice>}

        {step === 1 && <>
          <div className="studio-who">{who}</div>
          {libraryError ? <ErrorState title="Designs did not load" message={libraryError} action={<Button size="sm" variant="secondary" onClick={loadLibrary}>Try again</Button>} />
            : !library ? <SkeletonCard><SkeletonText lines={4} /></SkeletonCard>
              : <>
              <section className="studio-own" aria-labelledby="studio-own-title">
                <div className="studio-own__text"><h3 id="studio-own-title">Create your own design</h3>
                  <p>Choose how you want to start. Every {thing} gets the details of its own person.</p></div>
                <div className="studio-ways">
                  <button type="button" aria-pressed={way === null} onClick={() => { setWay(null); setPicture(null); setError(""); }}><strong>Start empty</strong><span>Add the name, photo and logo yourself.</span></button>
                  <button type="button" aria-pressed={way === "PICTURE"} onClick={() => { setWay("PICTURE"); setError(""); }}><strong>Use a picture</strong><span>Show us a {thing} you like. We make a similar one.</span></button>
                  <button type="button" aria-pressed={way === "HTML"} onClick={() => { setWay("HTML"); setPicture(null); setError(""); }}><strong>Use my HTML file</strong><span>For a design made by you or a designer.</span></button>
                </div>
                {way === null && <div className="studio-import">
                  <SelectField id="studio-own-size" label="Size and shape" value={ownSize} onChange={(event) => setOwnSize(event.target.value)}>
                    {PAGE_SIZES[kind].map((entry) => <option key={entry.id} value={entry.id}>{entry.label}</option>)}
                  </SelectField>
                  <div className="studio-actions"><Button onClick={() => void startEmpty()}>Start with an empty {card ? "card" : "page"}</Button></div>
                </div>}
                {way === "HTML" && <HtmlImport kind={kind} holderType={holderType} fields={library.fields} busy={fileStep} onFile={(file) => void startFromFile(file, "HTML")} />}
                {way === "PICTURE" && (picture
                  ? <PictureImport picture={picture} kind={kind} fields={library.fields} schoolHasLogo={library.logo !== "NONE" && library.logo !== "CANNOT_PRINT"} onCancel={() => setPicture(null)} onDone={finishPicture} />
                  : <div className="studio-import">
                    <ol className="studio-how">
                      <li><strong>Upload a photo or picture</strong> of a finished {thing}. A straight, sharp picture works best.</li>
                      <li><strong>Check what we found:</strong> name, class, photo, logo and codes.</li>
                      <li><strong>Get a similar design</strong> with live details. You can change everything on the screen.</li>
                    </ol>
                    <div className="studio-actions">
                      <div className="studio-upload">
                        <label className="eds-button eds-button--primary" htmlFor="studio-own-picture" aria-disabled={Boolean(fileStep)}>{fileStep || "Upload a picture"}</label>
                        <input id="studio-own-picture" type="file" accept="image/png,image/jpeg" disabled={Boolean(fileStep)} onChange={(event) => {
                          const file = event.target.files?.[0]; event.target.value = "";
                          if (file) void startFromFile(file, "PICTURE");
                        }} />
                      </div>
                      <span className="eds-field__hint">PNG or JPG, up to 10 MB</span>
                    </div>
                    <p className="eds-field__hint">It will look similar, not exactly the same. Words in English are read by themselves. Words in other languages are marked by hand.</p>
                  </div>)}
                <p className="visually-hidden" role="status">{fileStep}</p>
              </section>
              {!picture && <><h3 className="studio-or">Or start from a ready design</h3>
              <ul className="studio-gallery">
                {library.designs.filter((item) => !EMPTY.includes(item.key)).map((item) => (
                  <li key={item.key}><button type="button" onClick={() => void pick(item.designJson, item.name)}>
                    <span className="studio-gallery__art"><img src={svgAddress(item.previewSvg)} alt="" /></span>
                    <strong>{item.name}</strong><span>{item.description}</span>
                  </button></li>
                ))}
              </ul></>}</>}
        </>}

        {step !== 1 && !design && !error && <SkeletonCard><SkeletonText lines={6} /></SkeletonCard>}

        {step === 2 && design && current && (
          <div className="studio-work">
            <div className="studio-work__page">
              <div className="studio-toolbar">
                {sides}
                <div className="studio-actions">
                  <Button size="sm" variant="secondary" disabled={!past.length} onClick={undo}>Undo</Button>
                  <Button size="sm" variant="secondary" disabled={!future.length} onClick={redo}>Redo</Button>
                </div>
              </div>
              {canvas}
              <div className="studio-actions studio-next"><Button onClick={() => { setStep(3); setSelectedId(null); }}>Next: check it</Button></div>
            </div>
            <div className="studio-work__side">
              {warnings}
              {selected ? (
                <ItemPanel key={selected.id} item={selected} fields={library?.fields ?? []} logo={library?.logo} uploading={uploading} onClose={() => setSelectedId(null)}
                  onChange={(values, group) => { change(changeItem(design, side, selected.id, values), group); if (values.visible === false) setSelectedId(null); }}
                  onUpload={(file) => void upload(file, selected.w, (fileId) => change(changeItem(design, side, selected.id,
                    // An uploaded logo is a picture of this design; the empty logo place follows the logo set for the whole school.
                    selected.type === "LOGO" ? { type: "IMAGE", fit: "contain", fileId } : { fileId })))}
                  onRemove={() => { change(removeItem(design, side, selected.id)); setSelectedId(null); }}
                  onCopy={() => { const { id: _old, ...rest } = selected; void _old; const added = addItem(design, side, { ...rest, x: selected.x + 2, y: selected.y + 2 } as Omit<DesignItem, "id">); change(added.design); setSelectedId(added.id); }}
                  onOrder={(where) => change(moveInFront(design, side, selected.id, where))} />
              ) : <>
                <section className="studio-panel" aria-label={card ? "Who" : "Type"}>{who}</section>
                <section className="studio-panel" aria-label="Code to scan">
                  <Choice label="Code to scan" value={codeChoice(design)} options={card
                    ? [{ value: "QR", label: "QR code" }, { value: "BARCODE", label: "Barcode" }, { value: "BOTH", label: "Both" }, { value: "NONE", label: "None" }]
                    : [{ value: "QR", label: "QR code" }, { value: "BOTH", label: "QR code and barcode" }]}
                    onChange={(value) => change(setCodes(design, value as CodeChoice))} />
                  <p className="eds-field__hint">{CODE_HELP[codeChoice(design)]}</p>
                </section>
                <section className="studio-panel" aria-label="Colours">
                  <h3>Colours</h3>
                  <p className="eds-field__hint">Change a colour, and it changes everywhere.</p>
                  <div className="studio-swatches">
                    {colours.map((colour, index) => <ColourField key={index} id={`studio-theme-${index}`} label={index === 0 ? "Main" : `Colour ${index + 1}`} value={colour}
                      onChange={(next) => {
                        setColourOrder([...new Set(colours.map((entry) => (entry === colour ? next.toUpperCase() : entry)))]);
                        change(swapColour(design, colour, next), `theme-${index}`);
                      }} />)}
                    <ColourField id="studio-background" label="Background" value={current.fill ?? "#FFFFFF"} onChange={(fill) => change(changeSide(design, side, (old) => ({ ...old, fill })), "background")} />
                  </div>
                </section>
                <section className="studio-panel" aria-label="Add">
                  <h3>Add</h3>
                  <div className="studio-add">{NEW_ITEMS.map((entry) => <Button key={entry.id} size="sm" variant="secondary" onClick={() => add(entry.id)}>+ {entry.label}</Button>)}</div>
                </section>
                <section className="studio-panel" aria-label="Show or hide">
                  <h3>Show or hide</h3>
                  {current.elements.length === 0 ? <p className="eds-field__hint">This side is empty. Add something above.</p>
                    : <ul className="studio-list">{current.elements.map((item) => <li key={item.id}>
                      <Switch id={`studio-show-${item.id}`} label={item.name} checked={item.visible !== false} onChange={(visible) => change(changeItem(design, side, item.id, { visible: visible ? undefined : false }))} />
                      <Button size="sm" variant="tertiary" disabled={item.visible === false} aria-label={`Change ${item.name}`} onClick={() => setSelectedId(item.id)}>Change</Button>
                    </li>)}</ul>}
                </section>
                <details className="studio-more studio-panel">
                  <summary>More options</summary>
                  <div className="studio-more__body">
                    <SelectField id="studio-page-size" label="Paper size" value={size?.id ?? "own"} onChange={(event) => {
                      const next = PAGE_SIZES[kind].find((entry) => entry.id === event.target.value);
                      if (next) change({ ...design, page: { ...design.page, width: next.width, height: next.height } });
                    }}>
                      {!size && <option value="own">Own size ({design.page.width} × {design.page.height} mm)</option>}
                      {PAGE_SIZES[kind].map((entry) => <option key={entry.id} value={entry.id}>{entry.label}</option>)}
                    </SelectField>
                    <p className="eds-field__hint">Things stay where they are, so move them after you change the size.</p>
                    <div className="studio-upload">
                      <label className="eds-button eds-button--secondary eds-button--sm" htmlFor="studio-background-picture">{uploading ? "Uploading…" : current.fileId ? "Change background picture" : "Background picture"}</label>
                      <input id="studio-background-picture" type="file" accept="image/png,image/jpeg" disabled={uploading} onChange={(event) => {
                        const file = event.target.files?.[0]; event.target.value = "";
                        if (file) void upload(file, design.page.width, (fileId) => change(changeSide(design, side, (old) => ({ ...old, fileId }))));
                      }} />
                      {current.fileId && <Button size="sm" variant="tertiary" onClick={() => change(changeSide(design, side, (old) => { const next = { ...old }; delete next.fileId; return next; }))}>Remove it</Button>}
                    </div>
                    {side === "back" && <Button size="sm" variant="danger" onClick={() => { change({ ...design, back: null }); setSide("front"); }}>Remove the back side</Button>}
                    {code === null ? <Button size="sm" variant="secondary" onClick={() => { setCode(JSON.stringify(design, null, 2)); setCodeError(""); }}>Design code (for experts)</Button> : <>
                      <TextAreaField id="studio-code" label="Design code (JSON)" rows={8} value={code} error={codeError} onChange={(event) => setCode(event.target.value)}
                        hint={card ? "Copy it to another school, or paste a design. Simple card settings such as headerColor and showQr also work." : "Copy it to another school, or paste a design here."} />
                      <div className="studio-actions"><Button size="sm" onClick={() => void applyCode()}>Use this code</Button><Button size="sm" variant="secondary" onClick={() => setCode(null)}>Cancel</Button></div>
                    </>}
                  </div>
                </details>
              </>}
            </div>
          </div>
        )}

        {step === 3 && design && (
          <div className="studio-work">
            <div className="studio-work__page">{sides && <div className="studio-toolbar">{sides}</div>}<div className="studio-still" inert>{canvas}</div></div>
            <div className="studio-work__side">
              <section className="studio-panel" aria-label="Check">
                <h3>Check it</h3>
                {!personId && samples}
                {canTryReal && <details className="studio-more"><summary>Try it with a real {!card || holderType === "STUDENT" ? "student" : "staff member"}</summary>
                  <div className="studio-more__body">
                    {!card || holderType === "STUDENT" ? <StudentPicker id="studio-person" tenantId={tenantId} institutionId={institutionId} value={personId} onChange={(id) => setPersonId(id)} />
                      : <StaffPicker id="studio-person" tenantId={tenantId} value={personId} onChange={(id) => setPersonId(id)} />}
                    {personId && <Button size="sm" variant="tertiary" onClick={() => setPersonId("")}>Back to the example person</Button>}
                    <p className="eds-field__hint">Only a test. No {thing} is made.</p>
                  </div></details>}
                <Button size="sm" variant="secondary" onClick={() => void download()}>Download sample PDF</Button>
              </section>
              <section className="studio-panel" aria-label="Save">
                <h3>Save it</h3>
                {warnings}
                <TextField id="studio-name" label="Name of this design" required maxLength={100} value={name} error={nameError} onChange={(event) => { setName(event.target.value); setNameError(""); }} />
                <p className="eds-field__hint">{start ? `New ${thing}s will use this design. ${card ? "Cards" : "Certificates"} already issued keep their old look.` : `You can choose this design when you ${card ? "issue a card" : "request a certificate"}.`}</p>
                <div className="studio-actions"><Button variant="secondary" onClick={() => setStep(2)}>Back</Button><Button busy={saving} onClick={() => void save()}>Save design</Button></div>
              </section>
            </div>
          </div>
        )}
      </div>
    </Panel>
  );
}
