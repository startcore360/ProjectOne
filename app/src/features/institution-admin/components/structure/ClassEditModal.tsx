import { useState, type FormEvent } from "react";
import { Form, Button, Modal, Notice, TextField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type SchoolClassItem, type SectionItem } from "../../api/institutionService";
import { autoSectionNames, MAX_BULK_SECTIONS } from "./quickSetup";

type Props = {
  tenantId: string;
  institutionId: string;
  schoolClass: SchoolClassItem;
  /** This class's active sections in the current academic year. */
  sections: SectionItem[];
  academicSessionId: string;
  onClose: () => void;
  /** Reloads the page data, so this screen gets fresh sections and versions. */
  onChanged: () => Promise<void>;
};

type SectionDraft = { name: string; capacity: string };

/**
 * WHAT: one screen to fix a class: its name, and each of its sections (rename, change size, archive, add one).
 * HOW: "Save changes" saves the name and every changed section. "Add a section" and "Archive" both ask first
 * inside this screen, then act. Each save sends its own version (If-Match).
 * WHY: a mistake in a class or its sections should be fixable from the class's own Edit button.
 */
export function ClassEditModal({ tenantId, institutionId, schoolClass, sections, academicSessionId, onClose, onChanged }: Props) {
  const [className, setClassName] = useState(schoolClass.className);
  const [drafts, setDrafts] = useState<Record<string, SectionDraft>>({});
  const [confirmArchive, setConfirmArchive] = useState<SectionItem | null>(null);
  /** The section name waiting for "Yes, add". Null until the person presses "Add a section". */
  const [pendingAdd, setPendingAdd] = useState<string | null>(null);
  const [busy, setBusy] = useState<"" | "save" | "add" | "archive">("");
  const [error, setError] = useState("");
  /** The changes waiting for "Yes, save". Null until the person presses Save. */
  const [pendingChanges, setPendingChanges] = useState<string[] | null>(null);

  const draftOf = (section: SectionItem): SectionDraft =>
    drafts[section.sectionId] ?? { name: section.sectionName, capacity: section.capacity ? String(section.capacity) : "" };
  const setDraft = (section: SectionItem, change: Partial<SectionDraft>) =>
    setDrafts((current) => ({ ...current, [section.sectionId]: { ...draftOf(section), ...change } }));
  const changed = (section: SectionItem) => {
    const d = draftOf(section);
    return d.name.trim() !== section.sectionName || d.capacity.trim() !== (section.capacity ? String(section.capacity) : "");
  };

  /** First press: check the form and list the changes. Second press ("Yes, save"): save them. */
  const review = (event: FormEvent) => {
    event.preventDefault();
    const name = className.trim();
    if (!name) return setError("Enter a class name.");
    const names = sections.map((s) => draftOf(s).name.trim().toUpperCase());
    if (names.some((n) => !n)) return setError("Every section needs a name.");
    if (new Set(names).size !== names.length) return setError("Two sections have the same name. Give each one a different name.");
    for (const s of sections) {
      const cap = draftOf(s).capacity.trim();
      if (cap && (!Number.isInteger(Number(cap)) || Number(cap) < 1 || Number(cap) > 10000))
        return setError(`Students in section ${draftOf(s).name}: use a whole number from 1 to 10,000.`);
    }
    setError("");
    const lines: string[] = [];
    if (name !== schoolClass.className) lines.push(`Rename the class from ${schoolClass.className} to ${name}.`);
    for (const s of sections.filter(changed)) {
      const d = draftOf(s);
      if (d.name.trim() !== s.sectionName) lines.push(`Rename section ${s.sectionName} to ${d.name.trim()}.`);
      const before = s.capacity ? String(s.capacity) : "";
      if (d.capacity.trim() !== before)
        lines.push(`Section ${d.name.trim()}: ${before || "no limit"} → ${d.capacity.trim() || "no limit"} students.`);
    }
    if (lines.length === 0) return onClose();
    setPendingChanges(lines);
  };

  const save = async () => {
    const name = className.trim();
    setPendingChanges(null);
    setBusy("save");
    setError("");
    try {
      if (name !== schoolClass.className)
        await institutionService.updateSchoolClass(tenantId, institutionId, schoolClass.classId, schoolClass.rowVersion ?? 0, {
          className: name,
          displayOrder: schoolClass.displayOrder,
        });
      for (const s of sections.filter(changed)) {
        const d = draftOf(s);
        await institutionService.updateSection(tenantId, institutionId, s.sectionId, s.rowVersion ?? 0, {
          sectionName: d.name.trim(),
          classId: schoolClass.classId,
          academicSessionId: s.academicSessionId,
          semesterId: s.semesterId,
          capacity: d.capacity.trim() ? Number(d.capacity) : undefined,
        });
      }
      await onChanged();
      onClose();
    } catch (cause) {
      // Keep what was typed, so nothing has to be entered again; the refresh brings the latest versions.
      setError(getApiErrorMessage(cause));
      await onChanged();
    } finally {
      setBusy("");
    }
  };

  const newSectionCapacity = sections[sections.length - 1]?.capacity ?? 40;

  /** First press: work out the next name and ask. */
  const askToAdd = () => {
    if (!academicSessionId) return setError("Create the academic year first, then add sections.");
    const usesNumbers = sections.length > 0 && sections.every((s) => /^\d+$/.test(s.sectionName));
    const taken = new Set(sections.map((s) => s.sectionName.toUpperCase()));
    const next = autoSectionNames(MAX_BULK_SECTIONS, usesNumbers ? "numbers" : "letters").find((n) => !taken.has(n));
    if (!next) return setError(`A class can have at most ${MAX_BULK_SECTIONS} sections here.`);
    setError("");
    setPendingAdd(next);
  };

  const addSection = async (name: string) => {
    if (!academicSessionId) return;
    setBusy("add");
    setError("");
    try {
      await institutionService.createSection(tenantId, institutionId, {
        academicSessionId,
        classId: schoolClass.classId,
        sectionName: name,
        capacity: newSectionCapacity,
      });
      setPendingAdd(null);
      await onChanged();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy("");
    }
  };

  const archive = async (section: SectionItem) => {
    setBusy("archive");
    setError("");
    try {
      await institutionService.archiveSection(tenantId, institutionId, section.sectionId, section.rowVersion ?? 0);
      setConfirmArchive(null);
      await onChanged();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy("");
    }
  };

  return (
    <Modal
      isOpen
      onClose={() => !busy && onClose()}
      title={`Edit ${schoolClass.className}`}
      titleId="edit-class-title"
      description="Change the class name and its sections."
      size="md"
    >
      <Form onSubmit={review} className="app-stack">
        {error && <Notice tone="danger">{error}</Notice>}
        <TextField
          id="edit-class-name"
          label="Class or grade name"
          required
          maxLength={30}
          value={className}
          onChange={(event) => setClassName(event.target.value)}
        />

        <fieldset className="app-stack" disabled={Boolean(busy)}>
          <legend>Sections</legend>
          {sections.length === 0 && <p className="app-muted">No sections yet.</p>}
          {sections.map((section) => {
            const d = draftOf(section);
            return (
              <div key={section.sectionId} className="app-stack">
                <div className="app-form-grid">
                  <TextField
                    id={`edit-section-${section.sectionId}-name`}
                    label={`Section ${section.sectionName} name`}
                    required
                    maxLength={20}
                    value={d.name}
                    onChange={(event) => setDraft(section, { name: event.target.value })}
                  />
                  <TextField
                    id={`edit-section-${section.sectionId}-capacity`}
                    label={`Students in section ${section.sectionName}`}
                    type="number"
                    min={1}
                    max={10000}
                    step={1}
                    value={d.capacity}
                    onChange={(event) => setDraft(section, { capacity: event.target.value })}
                  />
                </div>
                {confirmArchive?.sectionId === section.sectionId ? (
                  <Notice tone="warning">
                    Archive section {section.sectionName} of {schoolClass.className}? It will no longer be used for new
                    students, timetables or teachers. It is kept in the records and is not deleted.{" "}
                    <span className="app-inline-actions">
                      <Button type="button" size="sm" variant="secondary" onClick={() => setConfirmArchive(null)}>
                        No, keep it
                      </Button>
                      <Button
                        type="button"
                        size="sm"
                        variant="danger"
                        busy={busy === "archive"}
                        onClick={() => void archive(section)}
                      >
                        Yes, archive
                      </Button>
                    </span>
                  </Notice>
                ) : (
                  <div className="app-inline-actions">
                    <Button
                      type="button"
                      size="sm"
                      variant="danger"
                      disabled={!section.rowVersion}
                      onClick={() => setConfirmArchive(section)}
                    >
                      Archive section {section.sectionName}
                    </Button>
                  </div>
                )}
              </div>
            );
          })}
          {schoolClass.status === "ACTIVE" &&
            (pendingAdd ? (
              <Notice tone="warning">
                Add section {pendingAdd} to {schoolClass.className}? It will allow {newSectionCapacity} students.{" "}
                <span className="app-inline-actions">
                  <Button type="button" size="sm" variant="secondary" onClick={() => setPendingAdd(null)}>
                    No, go back
                  </Button>
                  <Button type="button" size="sm" busy={busy === "add"} onClick={() => void addSection(pendingAdd)}>
                    Yes, add
                  </Button>
                </span>
              </Notice>
            ) : (
              <div className="app-inline-actions">
                <Button type="button" variant="secondary" onClick={askToAdd}>
                  Add a section
                </Button>
              </div>
            ))}
        </fieldset>

        {pendingChanges ? (
          <Notice tone="warning">
            <strong>Save these changes?</strong>
            <ul>
              {pendingChanges.map((line) => (
                <li key={line}>{line}</li>
              ))}
            </ul>
            <span className="app-inline-actions">
              <Button type="button" size="sm" variant="secondary" onClick={() => setPendingChanges(null)}>
                Go back
              </Button>
              <Button type="button" size="sm" onClick={() => void save()}>
                Yes, save
              </Button>
            </span>
          </Notice>
        ) : (
          <div className="app-inline-actions">
            <Button type="button" variant="secondary" disabled={Boolean(busy)} onClick={onClose}>
              Cancel
            </Button>
            <Button type="submit" busy={busy === "save"} disabled={Boolean(busy) && busy !== "save"}>
              Save changes
            </Button>
          </div>
        )}
      </Form>
    </Modal>
  );
}
