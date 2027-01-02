import { useEffect, useState } from "react";
import {
  Button,
  FormModal,
  Notice,
  SelectField,
  TextField,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import {
  loadSubjectChoices,
  subjectGroupsApi,
  type SubjectChoice,
  type SubjectGroupItem,
} from "./SubjectGroupsApi";

type Props = {
  tenantId: string;
  institutionId: string;
  /** The group to rename. Without it the form creates a new group. */
  group?: SubjectGroupItem;
  onClose: () => void;
  onSaved: (message: string) => void;
  /** The server says this record changed: the list behind the form must be read again. */
  onStale: () => void;
};

export function SubjectGroupsForm({
  tenantId,
  institutionId,
  group,
  onClose,
  onSaved,
  onStale,
}: Props) {
  const [choices, setChoices] = useState<SubjectChoice[] | null>(null);
  const [loadError, setLoadError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [offeringId, setOfferingId] = useState("");
  const [name, setName] = useState(group?.groupName ?? "");
  const [tried, setTried] = useState(false);
  const [error, setError] = useState("");
  const creating = !group;

  useEffect(() => {
    if (!creating) return undefined;
    let active = true;
    loadSubjectChoices(tenantId, institutionId)
      .then((rows) => active && setChoices(rows))
      .catch((cause: unknown) => active && setLoadError(getApiErrorMessage(cause)));
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, creating, attempt]);

  const save = async () => {
    setTried(true);
    setError("");
    const groupName = name.trim();
    if (!groupName || (creating && !offeringId)) return;
    try {
      if (group) await subjectGroupsApi.update(tenantId, group, { groupName });
      else
        await subjectGroupsApi.create(tenantId, {
          institutionId,
          courseOfferingId: offeringId,
          groupName,
        });
      onSaved(
        group ? `The group is now called "${groupName}".` : `Group "${groupName}" was created.`,
      );
    } catch (cause) {
      setError(getApiErrorMessage(cause));
      if (group) onStale();
    }
  };

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title={group ? "Rename group" : "New subject group"}
      description={
        group
          ? "Change the name of this group. Its students and teachers stay."
          : "Make a group for one subject. You can add students and teachers next."
      }
      onSubmit={save}
      submitLabel={group ? "Save name" : "Create group"}
      submitDisabled={creating && !choices?.length}
      error={error || null}
      size="sm"
    >
      {creating && loadError && (
        <Notice tone="danger" inline>
          {loadError}{" "}
          <Button
            type="button"
            size="sm"
            variant="secondary"
            onClick={() => {
              setLoadError("");
              setAttempt((value) => value + 1);
            }}
          >
            Try again
          </Button>
        </Notice>
      )}
      {creating && (
        <SelectField
          id="subject-group-subject"
          label="Subject"
          required
          value={offeringId}
          disabled={!choices?.length}
          error={tried && !offeringId ? "Choose a subject." : undefined}
          onChange={(event) => setOfferingId(event.target.value)}
        >
          <option value="">
            {choices === null && !loadError ? "Loading subjects…" : "Choose a subject"}
          </option>
          {(choices ?? []).map((item) => (
            <option key={item.id} value={item.id}>
              {item.label}
            </option>
          ))}
        </SelectField>
      )}
      {creating && choices?.length === 0 && (
        <Notice tone="warning">
          No subject is taught in an open year. Add one first, then make the group.
        </Notice>
      )}
      <TextField
        id="subject-group-name"
        label="Group name"
        required
        maxLength={100}
        value={name}
        error={tried && !name.trim() ? "Enter a group name." : undefined}
        onChange={(event) => setName(event.target.value)}
      />
    </FormModal>
  );
}
export default SubjectGroupsForm;
