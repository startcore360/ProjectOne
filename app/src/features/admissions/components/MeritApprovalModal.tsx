import { Button, Modal, Notice } from "../../../design-system/components";

type Props = {
  open: boolean;
  busy?: boolean;
  onClose: () => void;
  onApprove: () => void;
  isSchool?: boolean;
};

export default function MeritApprovalModal({
  open,
  busy = false,
  onClose,
  onApprove,
  isSchool = false,
}: Props) {
  return (
    <Modal
      isOpen={open}
      onClose={onClose}
      title="Approve master merit list"
      description="Final approval is a controlled, individual action."
    >
      <Notice tone="warning" inline>
        Approval cannot be delegated or done in bulk. Only a substantive Principal, Vice-Chancellor
        or Product Owner may approve.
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
