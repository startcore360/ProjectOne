import { Button, Modal } from "../../../design-system/components";

type Props = { open: boolean; reason: string; onClose: () => void };

export default function PublishGateBlockModal({ open, reason, onClose }: Props) {
  return (
    <Modal
      isOpen={open}
      onClose={onClose}
      size="sm"
      title="Report card publication blocked"
      description="Publication stays off until every required moderation and fee-clearance check passes."
    >
      <p className="app-publish-gate__reason">{reason}</p>
      <footer className="app-modal__footer">
        <Button type="button" onClick={onClose}>
          Close
        </Button>
      </footer>
    </Modal>
  );
}
