import { useEffect, useState, type FormEvent } from "react";
import api from "../../services/axios";
import { Button, Modal, Notice, Panel, PhoneField, TextField } from "../../design-system/components";
import { getApiErrorMessage } from "../../services/apiHelper";

type Contact = { name: string | null; relationship: string | null; mobile: string | null };
const EMPTY: Contact = { name: "", relationship: "", mobile: "" };

/** Emergency contact of a student or a staff member: shown on the record, edited in a popup. */
export function EmergencyContactPanel({ url, canEdit }: { url: string; canEdit: boolean }) {
  const [contact, setContact] = useState<Contact>(EMPTY);
  const [draft, setDraft] = useState<Contact>(EMPTY);
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [saveError, setSaveError] = useState("");

  useEffect(() => {
    let active = true;
    setLoadError("");
    api.get<Contact>(url).then((response) => { if (active) setContact(response.data ?? EMPTY); }).catch((cause) => { if (active) setLoadError(getApiErrorMessage(cause)); });
    return () => { active = false; };
  }, [url]);

  const save = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true); setSaveError("");
    try {
      await api.put(url, draft);
      setContact(draft);
      setOpen(false);
    } catch (cause) { setSaveError(getApiErrorMessage(cause)); }
    finally { setBusy(false); }
  };

  return (
    <Panel title="Emergency contact" description="Who to call if something happens."
      action={canEdit && !loadError ? <Button variant="secondary" onClick={() => { setDraft(contact); setSaveError(""); setOpen(true); }}>Edit emergency contact</Button> : undefined}>
      {loadError ? <Notice tone="warning">The emergency contact could not be loaded. {loadError}</Notice> : (
        <dl className="app-definition-grid app-form">
          <div><dt>Name</dt><dd>{contact.name || "Not given"}</dd></div>
          <div><dt>Relationship</dt><dd>{contact.relationship || "Not given"}</dd></div>
          <div><dt>Mobile number</dt><dd>{contact.mobile ? <a href={`tel:${contact.mobile}`}>{contact.mobile}</a> : "Not given"}</dd></div>
        </dl>
      )}
      <Modal isOpen={open} onClose={() => setOpen(false)} title="Emergency contact" description="Who to call if there is an emergency. Only people who need it can see this.">
        <form className="app-form" onSubmit={save}>
          {saveError && <Notice tone="danger">{saveError}</Notice>}
          <div className="app-form-grid">
            <TextField id="emergency-name" label="Name" maxLength={150} value={draft.name ?? ""} onChange={(e) => setDraft({ ...draft, name: e.target.value })} />
            <TextField id="emergency-relationship" label="Relationship" maxLength={60} value={draft.relationship ?? ""} onChange={(e) => setDraft({ ...draft, relationship: e.target.value })} placeholder="For example, Spouse" />
            <PhoneField id="emergency-mobile" label="Emergency mobile number" value={draft.mobile ?? ""} onChange={(e) => setDraft({ ...draft, mobile: e.target.value })} />
          </div>
          <footer className="app-modal__footer">
            <Button type="button" variant="secondary" onClick={() => setOpen(false)} disabled={busy}>Cancel</Button>
            <Button type="submit" busy={busy}>Save contact</Button>
          </footer>
        </form>
      </Modal>
    </Panel>
  );
}
