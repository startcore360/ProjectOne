import { useMemo, useState } from "react";
import { Button, Drawer, Notice, SelectField, TextField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  institutionService,
  type AcademicSessionItem,
  type SchoolClassItem,
  type SectionItem,
} from "../../api/institutionService";
import { classNames, planClassesAndSections, planTotals, sectionNames } from "./quickSetup";
import "./QuickSetup.css";

type Props = {
  onClose: () => void;
  tenantId: string;
  institutionId: string;
  sessions: AcademicSessionItem[];
  classes: SchoolClassItem[];
  sections: SectionItem[];
  onDone: () => Promise<void>;
};

const num = (value: string) => (value.trim() === "" ? Number.NaN : Number(value));
const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

/**
 * WHAT: add many classes, and their sections, in one go ("Class 1 to Class 10", sections A, B, C).
 * HOW: type the pattern, read the preview, press Create. Names that already exist are skipped and never changed,
 * so it is safe to run again. Each class and section is created with the same checks as adding one by hand.
 * WHY: a school with ten classes and four sections each would otherwise need fifty separate forms.
 */
export function QuickClassesDrawer({ onClose, tenantId, institutionId, sessions, classes, sections, onDone }: Props) {
  const [sessionId, setSessionId] = useState(() => sessions.find((s) => s.status === "ACTIVE")?.academicSessionId ?? sessions[0]?.academicSessionId ?? "");
  const [prefix, setPrefix] = useState("Class ");
  const [from, setFrom] = useState("1");
  const [to, setTo] = useState("10");
  const [extras, setExtras] = useState("");
  const [sectionText, setSectionText] = useState("A, B, C");
  const [capacity, setCapacity] = useState("40");
  const [busy, setBusy] = useState(false);
  const [progress, setProgress] = useState("");
  const [result, setResult] = useState<{ classes: number; sections: number; failed: string[] } | null>(null);

  const classResult = classNames({ prefix, from: num(from), to: num(to), extras });
  const sectionResult = sectionNames(sectionText);
  const wantsSections = sectionResult.names.length > 0;
  const capacityNumber = num(capacity);
  const capacityProblem = wantsSections && (!Number.isInteger(capacityNumber) || capacityNumber < 1 || capacityNumber > 10000)
    ? "Use a whole number from 1 to 10,000." : "";
  const sessionProblem = wantsSections && !sessionId ? "Create the academic year first, then add sections." : "";
  const plan = useMemo(
    () => planClassesAndSections(classResult.names, sectionResult.names, classes, sections, sessionId),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [classResult.names.join("|"), sectionResult.names.join("|"), classes, sections, sessionId],
  );
  const totals = planTotals(plan);
  const nothingToDo = totals.newClasses === 0 && totals.newSections === 0;
  const blocked = Boolean(classResult.problem || sectionResult.problem || capacityProblem || sessionProblem) || classResult.names.length === 0;

  const create = async () => {
    setBusy(true);
    setResult(null);
    const failed: string[] = [];
    let madeClasses = 0;
    let madeSections = 0;
    const total = totals.newClasses + totals.newSections;
    let done = 0;
    const tick = () => setProgress(`Creating… ${(done += 1)} of ${total}`);
    try {
      for (const item of plan) {
        let classId = item.classId;
        if (!item.exists) {
          try {
            const created = await institutionService.createSchoolClass(tenantId, institutionId, { className: item.name, displayOrder: item.displayOrder });
            classId = created.classId;
            madeClasses += 1;
          } catch (cause: unknown) {
            failed.push(`${item.name}: ${getApiErrorMessage(cause)}`);
            done += item.sections.filter((s) => !s.exists).length;
            continue;
          } finally {
            tick();
          }
        }
        for (const section of item.sections) {
          if (section.exists) continue;
          try {
            await institutionService.createSection(tenantId, institutionId, {
              academicSessionId: sessionId,
              classId,
              sectionName: section.name,
              capacity: capacityNumber,
            });
            madeSections += 1;
          } catch (cause: unknown) {
            failed.push(`${item.name} ${section.name}: ${getApiErrorMessage(cause)}`);
          } finally {
            tick();
          }
        }
      }
      await onDone();
    } finally {
      setResult({ classes: madeClasses, sections: madeSections, failed });
      setProgress("");
      setBusy(false);
    }
  };

  return (
    <Drawer
      isOpen
      onClose={onClose}
      title="Add many classes"
      description="Type a pattern, check the preview, then create. Anything that already exists is skipped."
      size="md"
      footer={
        <div className="qs__footer">
          <Button type="button" variant="secondary" onClick={onClose} disabled={busy}>
            {result ? "Close" : "Cancel"}
          </Button>
          {!result && (
            <Button type="button" busy={busy} disabled={blocked || nothingToDo} onClick={() => void create()}>
              {busy ? progress || "Creating…" : `Create ${plural(totals.newClasses, "class", "classes")}${wantsSections ? ` and ${plural(totals.newSections, "section")}` : ""}`}
            </Button>
          )}
        </div>
      }
    >
      <div className="qs">
        {result && (
          <Notice tone={result.failed.length ? "warning" : "success"}>
            Added {plural(result.classes, "class", "classes")} and {plural(result.sections, "section")}.
            {result.failed.length > 0 && (
              <>
                {" "}
                {result.failed.length} could not be added:
                <ul>
                  {result.failed.map((line) => (
                    <li key={line}>{line}</li>
                  ))}
                </ul>
              </>
            )}
          </Notice>
        )}
        <fieldset className="qs__group" disabled={busy || Boolean(result)}>
          <legend>Classes</legend>
          <div className="qs__grid">
            <TextField id="qc-prefix" label="Name starts with" value={prefix} onChange={(e) => setPrefix(e.target.value)} hint="For example “Class ” or “Grade ”." />
            <TextField id="qc-from" label="First number" type="number" min={0} max={99} value={from} onChange={(e) => setFrom(e.target.value)} />
            <TextField id="qc-to" label="Last number" type="number" min={0} max={99} value={to} onChange={(e) => setTo(e.target.value)} />
          </div>
          <TextField
            id="qc-extras"
            label="Other classes (optional)"
            value={extras}
            onChange={(e) => setExtras(e.target.value)}
            hint="Nursery, LKG, UKG. Separate with commas. They are added before the numbered classes."
          />
          {classResult.problem && (
            <p className="eds-field__error" role="alert">
              {classResult.problem}
            </p>
          )}
        </fieldset>

        <fieldset className="qs__group" disabled={busy || Boolean(result)}>
          <legend>Sections in every class</legend>
          <div className="qs__grid">
            <TextField
              id="qc-sections"
              label="Sections"
              value={sectionText}
              onChange={(e) => setSectionText(e.target.value)}
              error={sectionResult.problem ?? undefined}
              hint="A, B, C or A-D. Leave empty to add classes only."
            />
            <TextField
              id="qc-capacity"
              label="Students per section"
              type="number"
              min={1}
              max={10000}
              value={capacity}
              onChange={(e) => setCapacity(e.target.value)}
              error={capacityProblem || undefined}
            />
            {sessions.length > 1 && (
              <SelectField
                id="qc-session"
                label="Academic year"
                value={sessionId}
                onChange={(e) => setSessionId(e.target.value)}
                options={sessions.map((s) => ({ value: s.academicSessionId, label: s.sessionLabel }))}
              />
            )}
          </div>
          {sessionProblem && (
            <p className="eds-field__error" role="alert">
              {sessionProblem}
            </p>
          )}
        </fieldset>

        {!blocked && (
          <section className="qs__preview" aria-label="Preview">
            <h3>
              Preview{" "}
              <span>
                {plural(totals.newClasses, "new class", "new classes")}
                {wantsSections ? `, ${plural(totals.newSections, "new section")}` : ""}
              </span>
            </h3>
            <ul>
              {plan.map((item) => (
                <li key={item.name} data-exists={item.exists || undefined}>
                  <strong>{item.name}</strong>
                  <span>
                    {item.sections.length > 0 ? item.sections.map((s) => s.name).join(" · ") : "no sections"}
                  </span>
                  {item.exists && <em>already added</em>}
                </li>
              ))}
            </ul>
            {nothingToDo && <p className="qs__muted">Everything here already exists, so there is nothing to add.</p>}
          </section>
        )}
      </div>
    </Drawer>
  );
}
