import { useMemo, useState } from "react";
import { Button, Drawer, EmptyState, Notice, SelectField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  institutionService,
  type AcademicSessionItem,
  type CourseOfferingItem,
  type SchoolClassItem,
  type SubjectItem,
} from "../../api/institutionService";
import { existingOfferingKeys, offeringKey } from "./quickSetup";
import "./QuickSetup.css";

type Props = {
  onClose: () => void;
  tenantId: string;
  institutionId: string;
  sessions: AcademicSessionItem[];
  classes: SchoolClassItem[];
  subjects: SubjectItem[];
  offerings: CourseOfferingItem[];
  onDone: () => Promise<void>;
};

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

/**
 * WHAT: one table to choose which subjects each class studies.
 * HOW: rows are classes, columns are subjects. Tick a box to add the subject to that class; the column and row
 * buttons tick a whole line. Boxes that are already saved stay ticked and cannot be changed here.
 */
export function SubjectClassGridDrawer({ onClose, tenantId, institutionId, sessions, classes, subjects, offerings, onDone }: Props) {
  const [sessionId, setSessionId] = useState(() => sessions.find((s) => s.status === "ACTIVE")?.academicSessionId ?? sessions[0]?.academicSessionId ?? "");
  const activeClasses = useMemo(() => [...classes].filter((c) => c.status === "ACTIVE").sort((a, b) => a.displayOrder - b.displayOrder), [classes]);
  const activeSubjects = useMemo(() => subjects.filter((s) => s.status === "ACTIVE"), [subjects]);
  const have = useMemo(() => existingOfferingKeys(offerings, sessionId), [offerings, sessionId]);
  const [picked, setPicked] = useState<Set<string>>(new Set());
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<{ made: number; failed: string[] } | null>(null);

  const isOn = (classId: string, subjectId: string) => have.has(offeringKey(classId, subjectId)) || picked.has(offeringKey(classId, subjectId));
  const toggle = (classId: string, subjectId: string) =>
    setPicked((current) => {
      const next = new Set(current);
      const key = offeringKey(classId, subjectId);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });
  const setLine = (keys: string[], on: boolean) =>
    setPicked((current) => {
      const next = new Set(current);
      keys.filter((key) => !have.has(key)).forEach((key) => (on ? next.add(key) : next.delete(key)));
      return next;
    });
  const columnKeys = (subjectId: string) => activeClasses.map((c) => offeringKey(c.classId, subjectId));
  const rowKeys = (classId: string) => activeSubjects.map((s) => offeringKey(classId, s.subjectId));
  const allOn = (keys: string[]) => keys.every((key) => have.has(key) || picked.has(key));

  const save = async () => {
    setBusy(true);
    const failed: string[] = [];
    let made = 0;
    try {
      for (const key of picked) {
        const [classId, subjectId] = key.split("|");
        try {
          await institutionService.createCourseOffering(tenantId, institutionId, { classId, subjectId, academicSessionId: sessionId });
          made += 1;
        } catch (cause: unknown) {
          const c = activeClasses.find((x) => x.classId === classId)?.className ?? "class";
          const s = activeSubjects.find((x) => x.subjectId === subjectId)?.subjectName ?? "subject";
          failed.push(`${s} in ${c}: ${getApiErrorMessage(cause)}`);
        }
      }
      await onDone();
    } finally {
      setResult({ made, failed });
      setPicked(new Set());
      setBusy(false);
    }
  };

  return (
    <Drawer
      isOpen
      onClose={onClose}
      title="Choose subjects for each class"
      description="Tick the subjects each class studies. Exams, the timetable and teachers use this."
      size="lg"
      footer={
        <div className="qs__footer">
          <Button type="button" variant="secondary" onClick={onClose} disabled={busy}>
            {result ? "Close" : "Cancel"}
          </Button>
          <Button type="button" busy={busy} disabled={picked.size === 0} onClick={() => void save()}>
            {picked.size === 0 ? "Save" : `Save ${plural(picked.size, "change")}`}
          </Button>
        </div>
      }
    >
      <div className="qs">
        {result && (
          <Notice tone={result.failed.length ? "warning" : "success"}>
            Saved {plural(result.made, "subject choice")}.
            {result.failed.length > 0 && (
              <ul>
                {result.failed.map((line) => (
                  <li key={line}>{line}</li>
                ))}
              </ul>
            )}
          </Notice>
        )}
        {sessions.length > 1 && (
          <SelectField
            id="qg-session"
            label="Academic year"
            value={sessionId}
            onChange={(e) => {
              setSessionId(e.target.value);
              setPicked(new Set());
            }}
            options={sessions.map((s) => ({ value: s.academicSessionId, label: s.sessionLabel }))}
          />
        )}
        {!sessionId ? (
          <EmptyState title="Create the academic year first" description="Subjects are chosen for one academic year." />
        ) : activeClasses.length === 0 || activeSubjects.length === 0 ? (
          <EmptyState
            title={activeClasses.length === 0 ? "Add your classes first" : "Add your subjects first"}
            description="You need at least one class and one subject to fill this table."
          />
        ) : (
          <div className="qs__table-wrap" tabIndex={0} role="region" aria-label="Subjects for each class">
            <table className="qs__table">
              <thead>
                <tr>
                  <th scope="col">Class</th>
                  {activeSubjects.map((subject) => {
                    const keys = columnKeys(subject.subjectId);
                    return (
                      <th scope="col" key={subject.subjectId}>
                        <span>{subject.subjectName}</span>
                        <button type="button" onClick={() => setLine(keys, !allOn(keys))}>
                          {allOn(keys) ? "None" : "All"}
                        </button>
                      </th>
                    );
                  })}
                </tr>
              </thead>
              <tbody>
                {activeClasses.map((item) => {
                  const keys = rowKeys(item.classId);
                  return (
                    <tr key={item.classId}>
                      <th scope="row">
                        <span>{item.className}</span>
                        <button type="button" onClick={() => setLine(keys, !allOn(keys))}>
                          {allOn(keys) ? "None" : "All"}
                        </button>
                      </th>
                      {activeSubjects.map((subject) => {
                        const saved = have.has(offeringKey(item.classId, subject.subjectId));
                        return (
                          <td key={subject.subjectId}>
                            <input
                              type="checkbox"
                              aria-label={`${subject.subjectName} in ${item.className}${saved ? " (saved)" : ""}`}
                              checked={isOn(item.classId, subject.subjectId)}
                              disabled={saved || busy}
                              onChange={() => toggle(item.classId, subject.subjectId)}
                            />
                          </td>
                        );
                      })}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </Drawer>
  );
}
