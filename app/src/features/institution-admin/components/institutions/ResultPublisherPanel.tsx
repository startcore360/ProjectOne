import { useState } from "react";
import { Button, Form, Notice, Panel, RadioGroup } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  institutionService,
  type InstitutionItem,
  type ResultPublisher,
} from "../../api/institutionService";
import { effectivePublisher, RESULT_PUBLISHER_LABEL } from "../../lib/resultPublisher";

type Props = {
  tenantId: string;
  institution: Pick<
    InstitutionItem,
    "institutionId" | "externalUniversityMode" | "resultPublisher" | "rowVersion"
  >;
  /** False shows who publishes, with nothing to change. */
  canChoose: boolean;
  /** Reads the page again, after someone else changed this college. */
  onReload: () => void;
};

/** NB-16: a university chooses, per college, whether the College Admin or the Controller of Examinations publishes results. */
export function ResultPublisherPanel({ tenantId, institution, canChoose, onReload }: Props) {
  const [saved, setSaved] = useState({
    publisher: institution.resultPublisher,
    rowVersion: institution.rowVersion,
  });
  const [choice, setChoice] = useState<ResultPublisher>(institution.resultPublisher);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [done, setDone] = useState("");

  if (institution.externalUniversityMode || !canChoose) {
    return (
      <Panel title="Who publishes results">
        <div className="app-panel__body">
          <p>
            The {effectivePublisher(institution)} publishes the results of this college.
            {canChoose &&
              " This cannot be changed, because the college follows an outside university."}
          </p>
        </div>
      </Panel>
    );
  }

  async function save() {
    if (saving || choice === saved.publisher) return;
    setSaving(true);
    setError("");
    setDone("");
    try {
      const updated = await institutionService.setResultPublisher(
        tenantId,
        institution.institutionId,
        saved.rowVersion,
        choice,
      );
      setSaved({ publisher: updated.resultPublisher, rowVersion: updated.rowVersion });
      setChoice(updated.resultPublisher);
      setDone(
        `Saved. The ${RESULT_PUBLISHER_LABEL[updated.resultPublisher]} now publishes the results of this college.`,
      );
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Panel
      title="Who publishes results"
      description="Choose who publishes and withdraws the exam results of this college. Results already published stay as they are."
    >
      <Form
        onSubmit={(event) => {
          event.preventDefault();
          void save();
        }}
      >
        <RadioGroup
          name="result-publisher"
          label="Results are published by"
          value={choice}
          disabled={saving}
          onChange={(value) => {
            setChoice(value as ResultPublisher);
            setError("");
            setDone("");
          }}
          options={[
            {
              value: "COLLEGE_ADMIN",
              label: "College Admin",
              hint: "The college publishes its own results. The Principal must approve a withdrawal.",
            },
            {
              value: "CONTROLLER",
              label: "Controller of Examinations",
              hint: "The university publishes the results. The Controller can withdraw a result directly.",
            },
          ]}
        />
        {error && (
          <Notice tone="danger" inline title="Not saved.">
            {error}
          </Notice>
        )}
        {done && (
          <Notice tone="success" inline>
            {done}
          </Notice>
        )}
        <div className="app-inline-actions">
          <Button type="submit" busy={saving} disabled={saving || choice === saved.publisher}>
            Save choice
          </Button>
          {error && (
            <Button variant="secondary" onClick={onReload}>
              Reload this page
            </Button>
          )}
        </div>
      </Form>
    </Panel>
  );
}
