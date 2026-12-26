import { useEffect, useRef, useState } from "react";
import { Button, Notice } from "../../design-system/components";
import { Icon } from "../ui/Icon";
import { feedback, useConfirm } from "../../hooks";
import { personPhotoApi, smallerPhoto, type PhotoOf } from "../../services/personPhotoApi";
import "./PersonPhoto.css";

type Props = {
  tenantId: string; person: PhotoOf; profileId: string; name: string; canEdit: boolean;
  /** Told whenever it is known if there is a photo. */
  onKnown?: (has: boolean) => void;
};

/** The photo of a student or staff member: see it, add it, change it or remove it. The same photo prints on the ID card. */
export function PersonPhoto({ tenantId, person, profileId, name, canEdit, onKnown }: Props) {
  const { confirm, dialog } = useConfirm();
  const [address, setAddress] = useState<string | null>(null);
  const [state, setState] = useState<"loading" | "ready" | "failed">("loading");
  const [work, setWork] = useState("");
  const [error, setError] = useState("");
  const [turn, setTurn] = useState(0);
  const known = useRef(onKnown);
  useEffect(() => { known.current = onKnown; }, [onKnown]);

  useEffect(() => {
    let on = true, made = "";
    setState("loading"); setAddress(null); setError("");
    personPhotoApi.get(tenantId, person, profileId).then((photo) => {
      if (!on) return;
      if (photo) { made = URL.createObjectURL(photo); setAddress(made); }
      setState("ready"); known.current?.(Boolean(photo));
    }).catch(() => { if (on) setState("failed"); });
    return () => { on = false; if (made) URL.revokeObjectURL(made); };
  }, [tenantId, person, profileId, turn]);

  async function save(file: File) {
    if (!["image/png", "image/jpeg"].includes(file.type)) { setError("Use a JPG or PNG photo."); return; }
    setWork("Checking and saving…"); setError("");
    try { await personPhotoApi.save(tenantId, person, profileId, await smallerPhoto(file)); feedback.success("Photo saved."); setTurn((old) => old + 1); }
    catch (cause) { setError(feedback.formError(cause, "The photo was not saved. Use a JPG or PNG up to 5 MB and try again.")); }
    finally { setWork(""); }
  }
  async function remove() {
    if (!(await confirm({ title: "Remove this photo?", message: `${name} will have no photo in their profile, their own account or on new ID cards. Cards already issued stay as they are.`, confirmLabel: "Remove photo", confirmTone: "danger" }))) return;
    setWork("Removing…"); setError("");
    try { await personPhotoApi.remove(tenantId, person, profileId); feedback.success("Photo removed."); setTurn((old) => old + 1); }
    catch (cause) { setError(feedback.formError(cause, "The photo was not removed. Try again.")); }
    finally { setWork(""); }
  }

  const id = `photo-${profileId}`;
  return (
    <div className="person-photo">
      {dialog}
      <div className="person-photo__frame" aria-busy={state === "loading" || Boolean(work)}>
        {address ? <img src={address} alt={`Photo of ${name}`} /> : <span>{state === "loading" ? "Loading…" : <><Icon name="user" size={28} />{state === "failed" ? "Did not load" : "No photo"}</>}</span>}
      </div>
      <div className="person-photo__text">
        <strong>Photo</strong>
        {state === "failed" ? <><p>The photo could not be loaded.</p><Button size="sm" variant="secondary" onClick={() => setTurn((old) => old + 1)}>Try again</Button></>
          : <p>{address ? "This photo prints on the ID card." : canEdit ? "Add a photo. It is saved in the profile and prints on the ID card." : "This person has no photo. Ask someone who may edit the profile to add one."}</p>}
        {canEdit && state === "ready" && <>
          <div className="person-photo__actions">
            <div className="person-photo__upload">
              <label className="eds-button eds-button--secondary eds-button--sm" htmlFor={id} aria-disabled={Boolean(work)}>{work || (address ? "Change photo" : "Add photo")}</label>
              <input id={id} type="file" accept="image/jpeg,image/png" disabled={Boolean(work)} onChange={(event) => {
                const file = event.target.files?.[0]; event.target.value = "";
                if (file) void save(file);
              }} />
            </div>
            {address && <Button size="sm" variant="tertiary" disabled={Boolean(work)} onClick={() => void remove()}>Remove</Button>}
          </div>
          <p className="eds-field__hint">JPG or PNG, face in the middle.{person === "students" ? " Add it only if your school has the parents' permission." : ""}</p>
        </>}
        {error && <Notice tone="danger" inline>{error}</Notice>}
      </div>
    </div>
  );
}
