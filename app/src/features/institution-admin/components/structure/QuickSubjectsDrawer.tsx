import { useMemo, useState } from "react";
import { Button, CheckboxField, Drawer, Notice, TextField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type SubjectItem } from "../../api/institutionService";
import { STANDARD_SUBJECTS, planSubjects } from "./quickSetup";
import "./QuickSetup.css";

type Props = {
  onClose: () => void;
  tenantId: string;
  institutionId: string;
  subjects: SubjectItem[];
  onDone: () => Promise<void>;
  /** Opens "choose subjects for classes" after the subjects are added. */
  onNext?: () => void;
};

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

/**
 * WHAT: add many subjects at once: tick the usual ones, type any others.
 * HOW: short codes (ENG, MATH) are made for you and kept unique; subjects that already exist are skipped.
 */
export function QuickSubjectsDrawer({ onClose, tenantId, institutionId, subjects, onDone, onNext }: Props) {
  const [ticked, setTicked] = useState<string[]>([]);
  const [custom, setCustom] = useState("");
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<{ made: number; failed: string[] } | null>(null);

  const have = useMemo(() => new Set(subjects.filter((s) => s.status === "ACTIVE").map((s) => s.subjectName.toLowerCase())), [subjects]);
  const { toCreate, skipped } = planSubjects(ticked, custom, subjects);

  const create = async () => {
    setBusy(true);
    const failed: string[] = [];
    let made = 0;
    try {
      for (const item of toCreate) {
        try {
          await institutionService.createSubject(tenantId, institutionId, { subjectCode: item.code, subjectName: item.name, credits: 0, isElective: false });
          made += 1;
        } catch (cause: unknown) {
          failed.push(`${item.name}: ${getApiErrorMessage(cause)}`);
        }
      }
      await onDone();
    } finally {
      setResult({ made, failed });
      setBusy(false);
    }
  };

  return (
    <Drawer
      isOpen
      onClose={onClose}
      title="Add subjects quickly"
      description="Tick the subjects your school teaches. You can add your own below."
      size="md"
      footer={
        <div className="qs__footer">
          <Button type="button" variant="secondary" onClick={onClose} disabled={busy}>
            {result ? "Close" : "Cancel"}
          </Button>
          {result && onNext && result.made > 0 && (
            <Button type="button" onClick={onNext}>
              Next: choose classes
            </Button>
          )}
          {!result && (
            <Button type="button" busy={busy} disabled={toCreate.length === 0} onClick={() => void create()}>
              {`Add ${plural(toCreate.length, "subject")}`}
            </Button>
          )}
        </div>
      }
    >
      <div className="qs">
        {result && (
          <Notice tone={result.failed.length ? "warning" : "success"}>
            Added {plural(result.made, "subject")}.
            {result.failed.length > 0 && (
              <ul>
                {result.failed.map((line) => (
                  <li key={line}>{line}</li>
                ))}
              </ul>
            )}
          </Notice>
        )}
        <fieldset className="qs__group" disabled={busy || Boolean(result)}>
          <legend>Usual subjects</legend>
          <div className="qs__checks">
            {STANDARD_SUBJECTS.map((item) => {
              const added = have.has(item.name.toLowerCase());
              return (
                <CheckboxField
                  key={item.code}
                  id={`qs-subject-${item.code}`}
                  label={added ? `${item.name} (added)` : item.name}
                  checked={added || ticked.includes(item.name)}
                  disabled={added}
                  onChange={(e) => setTicked((current) => (e.target.checked ? [...current, item.name] : current.filter((n) => n !== item.name)))}
                />
              );
            })}
          </div>
        </fieldset>
        <fieldset className="qs__group" disabled={busy || Boolean(result)}>
          <legend>Your own subjects (optional)</legend>
          <TextField
            id="qs-custom"
            label="Subject names"
            value={custom}
            onChange={(e) => setCustom(e.target.value)}
            hint="Separate with commas, for example Drawing, Moral Science, Yoga."
          />
        </fieldset>
        {(toCreate.length > 0 || skipped.length > 0) && !result && (
          <section className="qs__preview" aria-label="Preview">
            <h3>
              Preview <span>{plural(toCreate.length, "new subject")}</span>
            </h3>
            <ul>
              {toCreate.map((item) => (
                <li key={item.code}>
                  <strong>{item.name}</strong>
                  <span>code {item.code}</span>
                </li>
              ))}
              {skipped.map((name) => (
                <li key={name} data-exists>
                  <strong>{name}</strong>
                  <em>already added</em>
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>
    </Drawer>
  );
}
