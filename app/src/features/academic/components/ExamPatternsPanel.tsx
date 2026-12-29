import { useCallback, useState } from "react";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  FormModal,
  Notice,
  Panel,
  PermissionDeniedState,
  SelectField,
  SkeletonTable,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import { feedback, useConfirm, useFormErrors, useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useInstitutionList } from "../../learning/api/useInstitutionList";
import {
  examSetupApi,
  internalShareText,
  patternTotals,
  type ActiveExamRule,
  type ExamPattern,
  type ExamPatternList,
} from "../api/examSetupApi";

type Row = { name: string; kind: "INTERNAL" | "EXTERNAL"; max: string; pass: string };
const EMPTY_ROW: Row = { name: "", kind: "EXTERNAL", max: "", pass: "" };
const MOST_PARTS = 20;

/** Exam patterns: the parts a paper is made of. A pattern is never edited; a change makes a new version. */
export function ExamPatternsPanel({
  tenantId,
  institutionId: ownInstitutionId,
}: {
  tenantId: string;
  /** The institution of the signed-in role. A role for the whole tenant picks one here. */
  institutionId?: string;
}) {
  const { institutions, loading: institutionsLoading } = useInstitutions(tenantId, {
    enabled: !ownInstitutionId,
  });
  const [picked, setPicked] = useState("");
  const institutionId = ownInstitutionId || picked || institutions[0]?.institutionId || "";
  const { confirm, dialog } = useConfirm();
  const [open, setOpen] = useState<{ from?: ExamPattern } | null>(null);
  const [savingId, setSavingId] = useState("");

  const {
    data: list,
    error: loadError,
    denied,
    reload: load,
  } = useInstitutionList<ExamPatternList>(
    institutionId,
    useCallback(
      () => examSetupApi.listPatterns(tenantId, institutionId),
      [tenantId, institutionId],
    ),
  );

  async function retire(pattern: ExamPattern) {
    const ok = await confirm({
      title: `Retire "${pattern.patternName}"?`,
      message:
        "It can no longer be chosen for a new paper. Papers that already use it keep it. This cannot be undone.",
      confirmLabel: "Retire pattern",
    });
    if (!ok) return;
    setSavingId(pattern.id);
    try {
      await examSetupApi.retirePattern(tenantId, pattern);
      feedback.success(`"${pattern.patternName}" was retired.`);
    } catch (cause) {
      feedback.error(getApiErrorMessage(cause));
    }
    await load();
    setSavingId("");
  }

  const rule = list?.activeRule ?? null;
  const canSet = Boolean(list?.canSet) && !denied;
  const patterns = list?.items ?? [];

  return (
    <Panel
      title="Exam patterns"
      description="The parts of a paper, such as Theory and Practical. A paper that uses a pattern takes its total and pass marks from the parts."
      action={
        canSet && rule ? (
          <Button type="button" size="sm" onClick={() => setOpen({})}>
            New pattern
          </Button>
        ) : undefined
      }
    >
      {!ownInstitutionId && institutions.length > 1 && (
        <InstitutionPicker
          id="exam-pattern-institution"
          institutions={institutions}
          value={institutionId}
          loading={institutionsLoading}
          onChange={setPicked}
        />
      )}
      {canSet && !rule && (
        <Notice tone="info">
          There is no active exam rule yet. A pattern can be made after an exam rule is active.
        </Notice>
      )}
      {rule && (
        <p className="app-hint">
          Active rule: {rule.name}. Internal share allowed: {internalShareText(rule)}.
        </p>
      )}
      {denied ? (
        <PermissionDeniedState details={denied} />
      ) : loadError ? (
        <ErrorState
          title="We could not load the exam patterns"
          message={loadError}
          action={
            <Button type="button" variant="secondary" onClick={() => void load()}>
              Try again
            </Button>
          }
        />
      ) : !institutionId && !institutionsLoading ? (
        <EmptyState
          title="No school or college yet"
          description="Exam patterns belong to a school or college. Add one first."
        />
      ) : list === null ? (
        <SkeletonTable rows={3} columns={6} />
      ) : patterns.length === 0 ? (
        <EmptyState
          title="No exam patterns yet"
          description={
            canSet && rule
              ? "Use New pattern to name the parts of a paper and their marks."
              : "Papers have one mark each until a pattern is made."
          }
        />
      ) : (
        <DataTable
          headers={[
            "Pattern",
            "Version",
            "Parts",
            "Maximum",
            "Pass",
            "Papers",
            "Status",
            ...(canSet ? ["Actions"] : []),
          ]}
          ariaLabel="Exam patterns"
        >
          {patterns.map((pattern) => {
            const totals = patternTotals(pattern.components);
            return (
              <tr key={pattern.id}>
                <td>{pattern.patternName}</td>
                <td>{pattern.versionNo}</td>
                <td>
                  {pattern.components
                    .map(
                      (part) =>
                        `${part.name} ${part.maxMarks}${part.isInternal ? " (internal)" : ""}`,
                    )
                    .join(", ")}
                </td>
                <td>{totals.maxMarks}</td>
                <td>{totals.passMarks}</td>
                <td>{pattern.paperCount}</td>
                <td>
                  <StatusBadge value={pattern.status} />
                </td>
                {canSet && (
                  <td>
                    {pattern.status === "ACTIVE" && (
                      <div className="app-inline-actions">
                        {rule && (
                          <Button
                            type="button"
                            size="sm"
                            variant="secondary"
                            aria-label={`New version of ${pattern.patternName}`}
                            onClick={() => setOpen({ from: pattern })}
                          >
                            New version
                          </Button>
                        )}
                        <Button
                          type="button"
                          size="sm"
                          variant="secondary"
                          aria-label={`Retire ${pattern.patternName}`}
                          busy={savingId === pattern.id}
                          onClick={() => void retire(pattern)}
                        >
                          Retire
                        </Button>
                      </div>
                    )}
                  </td>
                )}
              </tr>
            );
          })}
        </DataTable>
      )}
      {dialog}
      {open && rule && (
        <ExamPatternForm
          tenantId={tenantId}
          institutionId={institutionId}
          from={open.from}
          rule={rule}
          onClose={() => setOpen(null)}
          onSaved={(name) => {
            setOpen(null);
            feedback.success(`"${name}" is saved and can be used for papers.`);
            void load();
          }}
        />
      )}
    </Panel>
  );
}

function ExamPatternForm({
  tenantId,
  institutionId,
  from,
  rule,
  onClose,
  onSaved,
}: {
  tenantId: string;
  institutionId: string;
  from?: ExamPattern;
  rule: ActiveExamRule;
  onClose: () => void;
  onSaved: (name: string) => void;
}) {
  const [name, setName] = useState(from?.patternName ?? "");
  const [rows, setRows] = useState<Row[]>(
    from
      ? from.components.map((part) => ({
          name: part.name,
          kind: part.isInternal ? "INTERNAL" : "EXTERNAL",
          max: String(part.maxMarks),
          pass: String(part.passMarks ?? 0),
        }))
      : [{ ...EMPTY_ROW, kind: "INTERNAL" }, EMPTY_ROW],
  );
  const errors = useFormErrors();

  const change = (index: number, patch: Partial<Row>) => {
    setRows((old) => old.map((row, i) => (i === index ? { ...row, ...patch } : row)));
    errors.clearFieldError("components");
  };
  const parts = rows.map((row) => ({
    componentName: row.name.trim(),
    isInternal: row.kind === "INTERNAL",
    maxMarks: Number(row.max),
    passMarks: Number(row.pass),
  }));
  const totals = patternTotals(parts);
  const internal = patternTotals(parts.filter((part) => part.isInternal)).maxMarks;
  const share = totals.maxMarks > 0 ? Math.round((internal / totals.maxMarks) * 10000) / 100 : 0;

  async function save() {
    errors.clearAll();
    const wrong = parts.find((part) => part.passMarks > part.maxMarks);
    if (wrong) {
      errors.setFieldError(
        "components",
        `The pass marks of "${wrong.componentName}" cannot be more than its maximum marks.`,
      );
      return;
    }
    try {
      const saved = from
        ? await examSetupApi.newPatternVersion(tenantId, from, parts)
        : await examSetupApi.createPattern(tenantId, {
            institutionId,
            patternName: name.trim(),
            components: parts,
          });
      onSaved(saved.patternName);
    } catch (cause) {
      errors.handleApiError(cause);
    }
  }

  return (
    <FormModal
      isOpen
      onClose={onClose}
      size="lg"
      title={from ? `New version of ${from.patternName}` : "New exam pattern"}
      description={
        from
          ? "The version in use now is retired. Papers that already use it keep it."
          : "Name each part of the paper and its marks."
      }
      submitLabel={from ? "Save new version" : "Save pattern"}
      error={errors.formError}
      onSubmit={save}
    >
      {!from && (
        <TextField
          id="exam-pattern-name"
          label="Pattern name"
          required
          minLength={2}
          maxLength={100}
          placeholder="e.g. Theory with test"
          value={name}
          error={errors.fieldErrors.patternName}
          onChange={(e) => {
            setName(e.target.value);
            errors.clearFieldError("patternName");
          }}
        />
      )}
      <fieldset className="app-stack">
        <legend>Parts</legend>
        {errors.fieldErrors.components && (
          <Notice tone="danger">{errors.fieldErrors.components}</Notice>
        )}
        {rows.map((row, index) => (
          <div key={index} className="app-stack" role="group" aria-label={`Part ${index + 1}`}>
            <div className="app-form-grid">
              <TextField
                id={`part-name-${index}`}
                label={`Name, part ${index + 1}`}
                required
                maxLength={60}
                value={row.name}
                onChange={(e) => change(index, { name: e.target.value })}
              />
              <SelectField
                id={`part-kind-${index}`}
                label={`Kind, part ${index + 1}`}
                value={row.kind}
                options={[
                  { value: "INTERNAL", label: "Internal" },
                  { value: "EXTERNAL", label: "External" },
                ]}
                onChange={(e) => change(index, { kind: e.target.value as Row["kind"] })}
              />
              <TextField
                id={`part-max-${index}`}
                label={`Maximum marks, part ${index + 1}`}
                type="number"
                required
                min="0.01"
                step="0.01"
                value={row.max}
                onChange={(e) => change(index, { max: e.target.value })}
              />
              <TextField
                id={`part-pass-${index}`}
                label={`Pass marks, part ${index + 1}`}
                type="number"
                required
                min="0"
                step="0.01"
                value={row.pass}
                onChange={(e) => change(index, { pass: e.target.value })}
              />
            </div>
            {rows.length > 1 && (
              <div className="app-inline-actions">
                <Button
                  type="button"
                  size="sm"
                  variant="secondary"
                  onClick={() => setRows((old) => old.filter((_, i) => i !== index))}
                >
                  {`Remove part ${index + 1}`}
                </Button>
              </div>
            )}
          </div>
        ))}
        <div className="app-inline-actions">
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={rows.length >= MOST_PARTS}
            onClick={() => setRows((old) => [...old, EMPTY_ROW])}
          >
            Add a part
          </Button>
        </div>
        <p className="app-hint" aria-live="polite">
          Total {totals.maxMarks || 0}, pass {totals.passMarks || 0}. Internal share {share || 0}%.
          The rule allows: {internalShareText(rule)}.
        </p>
      </fieldset>
    </FormModal>
  );
}
