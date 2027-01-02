import { useEffect, useRef, useState } from "react";
import { Button, Notice } from "../../../design-system/components";
import { feedback } from "../../../hooks";
import { personPhotoApi, smallerPhoto } from "../../../services/personPhotoApi";
import type { IdCardBatchCheck, PersonWithoutPhoto } from "../api/documentsApi";
import { matchPhotos } from "./matchPhotos";

type Props = {
  tenantId: string; check: IdCardBatchCheck; canEdit: boolean; busy: boolean;
  onCancel: () => void;
  /** `without`: everybody the user accepts a card without a photo for. */
  onIssue: (without: string[]) => void;
};
type Failed = { who: PersonWithoutPhoto; file: File; why: string };
const AT_ONCE = 3, WAIT_MS = 15_000, MOST_WAITS = 12;

/** Before a batch is made: who has no photo, by name. Add photos one by one or many at once, stop, or accept. */
export default function MissingPhotos({ tenantId, check, canEdit, busy, onCancel, onIssue }: Props) {
  const [missing, setMissing] = useState(check.noPhoto);
  const [job, setJob] = useState<{ done: number; all: number; waiting: boolean } | null>(null);
  const [failed, setFailed] = useState<Failed[]>([]);
  const [strangers, setStrangers] = useState<string[]>([]);
  const alive = useRef(true), head = useRef<HTMLHeadingElement>(null);
  useEffect(() => { alive.current = true; head.current?.focus(); return () => { alive.current = false; }; }, []);

  async function saveOne({ who, file }: { who: PersonWithoutPhoto; file: File }): Promise<string> {
    if (!["image/png", "image/jpeg"].includes(file.type)) return "Not a JPG or PNG photo.";
    const photo = await smallerPhoto(file);
    for (let waits = 0; ; waits++) {
      if (!alive.current) return "Stopped.";
      try { await personPhotoApi.save(tenantId, "students", who.profileId, photo); return ""; }
      catch (cause) {
        // The server takes a limited number of photos a minute. Wait and go on, so 100 photos need no extra clicks.
        if ((cause as { response?: { status?: number } })?.response?.status === 429 && waits < MOST_WAITS) {
          setJob((old) => old && { ...old, waiting: true });
          await new Promise((done) => window.setTimeout(done, WAIT_MS));
          setJob((old) => old && { ...old, waiting: false });
          continue;
        }
        return feedback.formError(cause, "The photo was not saved. Check your connection.");
      }
    }
  }
  async function saveAll(pairs: { who: PersonWithoutPhoto; file: File }[]) {
    if (!pairs.length) return;
    setFailed([]); setJob({ done: 0, all: pairs.length, waiting: false });
    const queue = [...pairs], wrong: Failed[] = [];
    await Promise.all(Array.from({ length: AT_ONCE }, async () => {
      for (let next = queue.shift(); next && alive.current; next = queue.shift()) {
        const why = await saveOne(next), { who } = next;
        if (why) wrong.push({ ...next, why }); else setMissing((old) => old.filter((entry) => entry.profileId !== who.profileId));
        setJob((old) => old && { ...old, done: old.done + 1 });
      }
    }));
    if (!alive.current) return;
    setFailed(wrong); setJob(null);
  }
  function addMany(files: File[]) {
    const { pairs, unmatched } = matchPhotos(files, missing);
    setStrangers(unmatched.map((file) => file.name));
    void saveAll(pairs);
  }

  const working = Boolean(job);
  return (
    <section className="missing-photos" aria-labelledby="missing-photos-title">
      <h3 id="missing-photos-title" ref={head} tabIndex={-1}>{missing.length === 0 ? `All ${check.total} students have a photo` : `${missing.length} of ${check.total} students have no photo`}</h3>
      {missing.length > 0 && <p>{canEdit ? "Add the photos now, or make the cards without them. Photos are saved in the student's profile." : "Ask someone who may edit students to add the photos, or make the cards without them."}</p>}
      {canEdit && missing.length > 0 && <div className="missing-photos__many">
        <div className="person-photo__upload">
          <label className="eds-button eds-button--secondary" htmlFor="many-photos" aria-disabled={working}>Add many photos at once</label>
          <input id="many-photos" type="file" multiple accept="image/jpeg,image/png" disabled={working} onChange={(event) => {
            const files = [...(event.target.files ?? [])]; event.target.value = "";
            if (files.length) addMany(files);
          }} />
        </div>
        <span className="eds-field__hint">Name each file with the student code, for example {missing[0].profileCode}.jpg. Add photos only if your school has the parents' permission.</span>
      </div>}
      {job && <div role="status" className="missing-photos__job"><progress max={job.all} value={job.done} aria-label="Saving photos" />
        <span>{job.waiting ? "Waiting a moment, then going on… " : "Checking and saving… "}{job.done} of {job.all}</span></div>}
      {strangers.length > 0 && <Notice tone="warning">{strangers.length === 1 ? "This file does" : `These ${strangers.length} files do`} not match one student in this list, so {strangers.length === 1 ? "it was" : "they were"} not used: {strangers.slice(0, 8).join(", ")}{strangers.length > 8 ? ` and ${strangers.length - 8} more` : ""}.</Notice>}
      {failed.length > 0 && <Notice tone="warning">
        <ul className="missing-photos__failed">{failed.slice(0, 8).map((entry) => <li key={entry.who.profileId}><strong>{entry.who.fullName}:</strong> {entry.why}</li>)}{failed.length > 8 && <li>and {failed.length - 8} more</li>}</ul>
        <Button size="sm" variant="secondary" onClick={() => void saveAll(failed)}>Try these again</Button></Notice>}
      {missing.length > 0 && <ul className="missing-photos__list" aria-label="Students without a photo">
        {missing.map((who) => <li key={who.profileId}><span><strong>{who.fullName}</strong><small>{who.profileCode}</small></span>
          {canEdit && <div className="person-photo__upload">
            <label className="eds-button eds-button--tertiary eds-button--sm" htmlFor={`missing-${who.profileId}`} aria-disabled={working}>Add photo<span className="visually-hidden"> for {who.fullName}</span></label>
            <input id={`missing-${who.profileId}`} type="file" accept="image/jpeg,image/png" disabled={working} onChange={(event) => {
              const file = event.target.files?.[0]; event.target.value = "";
              if (file) { setStrangers([]); void saveAll([{ who, file }]); }
            }} /></div>}</li>)}
      </ul>}
      <div className="missing-photos__actions">
        <Button variant="secondary" disabled={busy} onClick={onCancel}>Cancel</Button>
        <Button busy={busy} disabled={working} onClick={() => onIssue(missing.map((who) => who.profileId))}>
          {missing.length === 0 ? `Make all ${check.total} cards` : `Make all ${check.total} without ${missing.length === 1 ? "this photo" : "these photos"}`}</Button>
      </div>
    </section>
  );
}
