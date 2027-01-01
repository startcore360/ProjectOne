import { Button, Modal, Notice } from "../../../design-system/components";

type Props = {
  open: boolean;
  busy?: boolean;
  onClose: () => void;
  onApprove: () => void;
  isSchool?: boolean;
  /** Which list is being approved, for example "BSc intake · round 1". */
  summary?: string;
};

export default function MeritApprovalModal({
  open,
  busy = false,
  onClose,
  onApprove,
  isSchool = false,
  summary,
}: Props) {
  return (
    <Modal
      isOpen={open}
      onClose={onClose}
      title="Approve merit list"
      description={summary || "Check the list before you approve it."}
    >
      <Notice tone="warning" inline>
        You must approve this yourself, one list at a time. Only the Principal, Vice-Chancellor or
        Product Owner can do it.
      </Notice>
      <p>
        Confirm that you have reviewed the provisional ranking and{" "}
        {isSchool ? "reserved seat" : "quota"} allocations.
      </p>
      <footer className="app-modal__footer">
        <Button variant="secondary" onClick={onClose} disabled={busy}>
          Cancel
        </Button>
        <Button busy={busy} onClick={onApprove}>
          Approve merit list
        </Button>
      </footer>
    </Modal>
  );
}
