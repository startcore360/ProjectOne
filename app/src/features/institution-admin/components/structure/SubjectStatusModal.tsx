import { useState } from "react";
import { Button, Modal, Notice } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type SubjectItem } from "../../api/institutionService";

type Props = {
  tenantId: string;
  institutionId: string;
  subject: SubjectItem;
  /** "archive" takes the subject out of use; "restore" brings an archived one back. */
  action: "archive" | "restore";
  onClose: () => void;
  onDone: () => void | Promise<void>;
};

/**
 * WHAT: confirm archiving or restoring one subject. Same dialog as archiving a class.
 * HOW: sends the subject's row version. The server refuses archiving (409 SUBJECT_IN_USE) while a class still
 * learns the subject this year and names those classes; that sentence is shown here as it is.
 * WHY: subjects are never deleted (marks and past timetables keep pointing at them); archiving only hides them
 * from the lists used to plan new work.
 */
export function SubjectStatusModal({ tenantId, institutionId, subject, action, onClose, onDone }: Props) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const archiving = action === "archive";

  const run = async () => {
    if (!subject.rowVersion) {
      setError("The current version of this subject is unavailable. Reload the page and try again.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      if (archiving) await institutionService.archiveSubject(tenantId, institutionId, subject.subjectId, subject.rowVersion);
      else await institutionService.restoreSubject(tenantId, institutionId, subject.subjectId, subject.rowVersion);
      await onDone();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      isOpen
      onClose={() => {
        if (!busy) onClose();
      }}
      title={archiving ? "Archive subject?" : "Restore subject?"}
      titleId="subject-status-title"
      description={
        archiving
          ? `Are you sure you want to archive “${subject.subjectName}”? It will no longer be offered for classes, timetables or teachers. It is kept in the records and is not deleted.`
          : `Restore “${subject.subjectName}”? It will be offered again for classes, timetables and teachers.`
      }
      size="sm"
    >
      {error && <Notice tone="danger">{error}</Notice>}
      <div className="app-inline-actions">
        <Button type="button" variant="secondary" disabled={busy} onClick={onClose}>
          Cancel
        </Button>
        <Button type="button" variant={archiving ? "danger" : "primary"} busy={busy} onClick={() => void run()}>
          {archiving ? "Archive subject" : "Restore subject"}
        </Button>
      </div>
    </Modal>
  );
}

export default SubjectStatusModal;
