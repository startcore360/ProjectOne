import { useCallback, useEffect, useState } from "react";
import api from "../../services/axios";
import { Button, ErrorState, FormModal, Panel, PhoneField, SkeletonText, TextField } from "../../design-system/components";
import { useFeedback } from "../../hooks";
import { getApiErrorMessage } from "../../services/apiHelper";
import { emergencyContactProblems } from "../../lib/emergencyContactRule";

type Contact = { name: string | null; relationship: string | null; mobile: string | null };
const EMPTY: Contact = { name: "", relationship: "", mobile: "" };

/** Emergency contact of a student or a staff member: shown on the record, edited in a popup. */
export function EmergencyContactPanel({ url, canEdit }: { url: string; canEdit: boolean }) {
  const notify = useFeedback();
  const [contact, setContact] = useState<Contact>(EMPTY);
  const [draft, setDraft] = useState<Contact>(EMPTY);
  const [open, setOpen] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [mobileError, setMobileError] = useState<string | undefined>();
  const [nameError, setNameError] = useState<string | undefined>();
  const [attempt, setAttempt] = useState(0);
  const retry = useCallback(() => setAttempt((value) => value + 1), []);

  // Each load is keyed by url + attempt; loading and the error are worked out from the last finished load,
  // so nothing has to be reset by hand when the url changes or the user retries.
  const requestKey = `${url}#${attempt}`;
  const [settled, setSettled] = useState<{ key: string; error: string } | null>(null);
  const loading = settled?.key !== requestKey;
  const loadError = settled && !loading ? settled.error : "";

  useEffect(() => {
    let active = true;
    api.get<Contact>(url)
      .then((response) => {
        if (!active) return;
        setContact(response.data ?? EMPTY);
        setSettled({ key: requestKey, error: "" });
      })
      .catch((cause) => { if (active) setSettled({ key: requestKey, error: getApiErrorMessage(cause) }); });
    return () => { active = false; };
  }, [url, requestKey]);

  const close = () => { setOpen(false); setSaveError(null); setMobileError(undefined); setNameError(undefined); };

  const save = async () => {
    setSaveError(null);
    // Same rule as the server: a name and a mobile together, relationship optional.
    const problems = emergencyContactProblems(draft);
    setNameError(problems.name);
    setMobileError(problems.mobile);
    if (problems.name || problems.mobile) return;
    try {
      await api.put(url, draft);
      setContact(draft);
      notify.success("Emergency contact saved.");
      close();
    } catch (cause) { setSaveError(getApiErrorMessage(cause)); }
  };

  return (
    <Panel title="Emergency contact" description="Who to call if something happens."
      action={canEdit && !loadError && !loading ? <Button variant="secondary" onClick={() => { setDraft(contact); setSaveError(null); setMobileError(undefined); setOpen(true); }}>Edit emergency contact</Button> : undefined}>
      {loading ? (
        <div role="status" aria-busy="true" aria-label="Loading emergency contact"><SkeletonText lines={3} /></div>
      ) : loadError ? (
        <ErrorState title="Could not load the emergency contact" message={loadError}
          action={<Button variant="secondary" size="sm" onClick={retry}>Try again</Button>} />
      ) : (
        <dl className="app-definition-grid app-form">
          <div><dt>Name</dt><dd>{contact.name || "Not given"}</dd></div>
          <div><dt>Relationship</dt><dd>{contact.relationship || "Not given"}</dd></div>
          <div><dt>Mobile number</dt><dd>{contact.mobile ? <a href={`tel:${contact.mobile}`}>{contact.mobile}</a> : "Not given"}</dd></div>
        </dl>
      )}
      <FormModal isOpen={open} onClose={close} title="Emergency contact" description="Who to call if there is an emergency. Only people who need it can see this."
        submitLabel="Save contact" onSubmit={save} error={saveError}>
        <div className="app-form-grid">
          <TextField id="emergency-name" label="Name" rule="personName" maxLength={150} value={draft.name ?? ""} error={nameError} onChange={(e) => { setDraft({ ...draft, name: e.target.value }); setNameError(undefined); }} hint="A name and a mobile number go together. Leave all three empty to remove the contact." />
          <TextField id="emergency-relationship" label="Relationship" rule="personName" maxLength={60} value={draft.relationship ?? ""} onChange={(e) => setDraft({ ...draft, relationship: e.target.value })} placeholder="For example, Spouse" />
          <PhoneField id="emergency-mobile" label="Emergency mobile number" value={draft.mobile ?? ""} error={mobileError} onChange={(e) => { setDraft({ ...draft, mobile: e.target.value }); setMobileError(undefined); }} />
        </div>
      </FormModal>
    </Panel>
  );
}
