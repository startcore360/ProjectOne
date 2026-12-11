import { useState } from "react";
import Button from "../../../design-system/components/Button";
import Modal from "../../../design-system/components/Modal";
import TextAreaField from "../../../design-system/components/TextAreaField";

type HearingMinutesModalProps = {
  isOpen: boolean; onClose: () => void; onSave: (notes: string) => void;
  busy?: boolean; title?: string;
};

export default function HearingMinutesModal({ isOpen, onClose, onSave, busy = false,
  title = "Record hearing minutes" }: HearingMinutesModalProps) {
  const [notes, setNotes] = useState("");
  function close() { setNotes(""); onClose(); }
  return <Modal isOpen={isOpen} onClose={close} title={title} kicker="Confidential governance record"
    description="Record only the facts of the hearing. Once saved, the minutes cannot be edited or deleted, and only authorised committee members can see them."
    size="lg" footer={<><Button variant="secondary" onClick={close} disabled={busy}>Cancel</Button>
      <Button onClick={() => onSave(notes.trim())} busy={busy} disabled={!notes.trim()}>Save minutes</Button></>}>
    <TextAreaField id="hearing-minutes" label="Minutes" rows={10} maxLength={5000} value={notes}
      hint="Maximum 5,000 characters. Avoid unnecessary personal details." onChange={event => setNotes(event.target.value)} />
  </Modal>;
}
