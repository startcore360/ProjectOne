import { useCallback, useEffect, useState } from "react";
import {
  Button,
  DataTable,
  DateField,
  EmptyState,
  ErrorState,
  FormModal,
  Panel,
  PermissionDeniedState,
  SelectField,
  SkeletonTable,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import { feedback, useConfirm, useFormErrors } from "../../../hooks";
import {
  getApiErrorMessage,
  getPermissionDenialDetails,
  type PermissionDenialDetails,
} from "../../../services/apiHelper";
import { formatDay, getLocalDateString } from "../../../utils/dateUtils";
import {
  examSetupApi,
  internalShareText,
  type ExamRule,
  type ExamRuleList,
} from "../api/examSetupApi";

/** Edit a draft rule, or start a new one. With `from`, the new draft is the next version of that rule. */
type Open = { draft?: ExamRule; from?: ExamRule };

/** Exam rules: the internal share a paper may have, and the grading scheme. Used by exam patterns. */
export function ExamRulesPanel({
  tenantId,
  institutionId,
}: {
  tenantId: string;
  institutionId?: string;
}) {
  const { confirm, dialog } = useConfirm();
  const [list, setList] = useState<ExamRuleList | null>(null);
  const [loadError, setLoadError] = useState("");
  const [denied, setDenied] = useState<PermissionDenialDetails | null>(null);
  const [open, setOpen] = useState<Open | null>(null);
  const [savingId, setSavingId] = useState("");

  const load = useCallback(
    () =>
      examSetupApi
        .listRules(tenantId, institutionId)
        .then((answer) => {
          setList(answer);
          setLoadError("");
          setDenied(null);
        })
        .catch((cause: unknown) => {
          setDenied(getPermissionDenialDetails(cause));
          setLoadError(getApiErrorMessage(cause));
        }),
    [tenantId, institutionId],
  );
  useEffect(() => {
    void load();
  }, [load]);

  async function activate(rule: ExamRule) {
    const ok = await confirm({
      title: `Make "${rule.ruleName}" active?`,
      message:
        "New exam patterns must follow this rule from now on. The rule that is active now is retired. An active rule cannot be edited, only replaced by a new version.",
      confirmLabel: "Make active",
      confirmTone: "primary",
    });
    if (!ok) return;
    setSavingId(rule.id);
    try {
      await examSetupApi.activateRule(tenantId, rule);
      feedback.success(`"${rule.ruleName}" is now the active exam rule.`);
    } catch (cause) {
      feedback.error(getApiErrorMessage(cause));
    }
    await load();
    setSavingId("");
  }

  const canSet = Boolean(list?.canSet) && !denied;
  const rules = list?.items ?? [];
  const hasDraft = (rule: ExamRule) =>
    rules.some((item) => item.status === "DRAFT" && item.ruleName === rule.ruleName);

  return (
    <Panel
      title="Exam rules"
      description={
        list?.wholeUniversity
          ? "How much of a paper may be internal marks. One rule covers every college of the university."
          : "How much of a paper may be internal marks, and the grading scheme that goes with it."
      }
      action={
        canSet ? (
          <Button type="button" size="sm" onClick={() => setOpen({})}>
            New rule
          </Button>
        ) : undefined
      }
    >
      {denied ? (
        <PermissionDeniedState details={denied} />
      ) : loadError ? (
        <ErrorState
          title="We could not load the exam rules"
          message={loadError}
          action={
            <Button type="button" variant="secondary" onClick={() => void load()}>
              Try again
            </Button>
          }
        />
      ) : list === null ? (
        <SkeletonTable rows={3} columns={6} />
      ) : rules.length === 0 ? (
        <EmptyState
          title="No exam rule yet"
          description={
            canSet
              ? "Use New rule to set the share of internal marks. Exam patterns can be made after a rule is active."
              : "No exam rule has been set yet."
          }
        />
      ) : (
        <DataTable
          headers={[
            "Rule",
            "Version",
            "Internal share",
            "Grading scheme",
            "Starts on",
            "Status",
            ...(canSet ? ["Actions"] : []),
          ]}
          ariaLabel="Exam rules"
        >
          {rules.map((rule) => (
            <tr key={rule.id}>
              <td>{rule.ruleName}</td>
              <td>{rule.versionNo}</td>
              <td>{internalShareText(rule)}</td>
              <td>{rule.gradingSchemeName}</td>
              <td>{formatDay(rule.effectiveFrom)}</td>
              <td>
                <StatusBadge value={rule.status} />
              </td>
              {canSet && (
                <td>
                  <div className="app-inline-actions">
                    {rule.status === "DRAFT" && (
                      <>
                        <Button
                          type="button"
                          size="sm"
                          aria-label={`Make ${rule.ruleName} active`}
                          busy={savingId === rule.id}
                          onClick={() => void activate(rule)}
                        >
                          Make active
                        </Button>
                        <Button
                          type="button"
                          size="sm"
                          variant="secondary"
                          aria-label={`Edit the draft of ${rule.ruleName}`}
                          onClick={() => setOpen({ draft: rule })}
                        >
                          Edit
                        </Button>
                      </>
                    )}
                    {rule.status === "ACTIVE" && !hasDraft(rule) && (
                      <Button
                        type="button"
                        size="sm"
                        variant="secondary"
                        aria-label={`New version of ${rule.ruleName}`}
                        onClick={() => setOpen({ from: rule })}
                      >
                        New version
                      </Button>
                    )}
                  </div>
                </td>
              )}
            </tr>
          ))}
        </DataTable>
      )}
      {dialog}
      {open && list && (
        <ExamRuleForm
          tenantId={tenantId}
          open={open}
          schemes={list.gradingSchemes}
          onClose={() => setOpen(null)}
          onSaved={() => {
            setOpen(null);
            feedback.success("The rule is saved as a draft. Make it active when it is right.");
            void load();
          }}
        />
      )}
    </Panel>
  );
}

function ExamRuleForm({
  tenantId,
  open,
  schemes,
  onClose,
  onSaved,
}: {
  tenantId: string;
  open: Open;
  schemes: ExamRuleList["gradingSchemes"];
  onClose: () => void;
  onSaved: () => void;
}) {
  const start = open.draft ?? open.from;
  const [ruleName, setRuleName] = useState(start?.ruleName ?? "");
  const [min, setMin] = useState(String(start?.internalMinPercent ?? ""));
  const [max, setMax] = useState(String(start?.internalMaxPercent ?? ""));
  const [scheme, setScheme] = useState(
    start && schemes.some((item) => item.id === start.gradingSchemeVersionId)
      ? start.gradingSchemeVersionId
      : (schemes.find((item) => item.status === "ACTIVE")?.id ?? ""),
  );
  const [from, setFrom] = useState(open.draft?.effectiveFrom ?? getLocalDateString());
  const errors = useFormErrors();
  // The name ties the versions of one rule together.
  const nameFixed = Boolean(open.from) || (open.draft?.versionNo ?? 1) > 1;

  async function save() {
    errors.clearAll();
    const input = {
      ruleName: ruleName.trim(),
      internalMinPercent: min.trim() === "" ? null : Number(min),
      internalMaxPercent: max.trim() === "" ? null : Number(max),
      gradingSchemeVersionId: scheme,
      effectiveFrom: from,
    };
    if (
      input.internalMinPercent !== null &&
      input.internalMaxPercent !== null &&
      input.internalMaxPercent < input.internalMinPercent
    ) {
      errors.setFieldError(
        "internalMaxPercent",
        "The highest percentage cannot be below the lowest.",
      );
      return;
    }
    try {
      if (open.draft) await examSetupApi.updateRule(tenantId, open.draft, input);
      else await examSetupApi.createRule(tenantId, input);
      onSaved();
    } catch (cause) {
      errors.handleApiError(cause);
    }
  }

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title={
        open.draft ? "Edit the draft rule" : open.from ? "New version of the rule" : "New exam rule"
      }
      description="It is saved as a draft. Nothing changes until you make it active."
      submitLabel="Save draft"
      submitDisabled={schemes.length === 0}
      error={errors.formError}
      onSubmit={save}
    >
      <TextField
        id="exam-rule-name"
        label="Rule name"
        required
        minLength={2}
        maxLength={150}
        value={ruleName}
        disabled={nameFixed}
        hint={nameFixed ? "A new version keeps the name." : undefined}
        error={errors.fieldErrors.ruleName}
        onChange={(e) => {
          setRuleName(e.target.value);
          errors.clearFieldError("ruleName");
        }}
      />
      <div className="app-form-grid">
        <TextField
          id="exam-rule-min"
          label="Lowest internal share (%)"
          type="number"
          min="0"
          max="100"
          step="0.01"
          value={min}
          hint="Leave empty for no lowest share."
          error={errors.fieldErrors.internalMinPercent}
          onChange={(e) => {
            setMin(e.target.value);
            errors.clearFieldError("internalMinPercent");
          }}
        />
        <TextField
          id="exam-rule-max"
          label="Highest internal share (%)"
          type="number"
          min="0"
          max="100"
          step="0.01"
          value={max}
          hint="Leave empty for no highest share."
          error={errors.fieldErrors.internalMaxPercent}
          onChange={(e) => {
            setMax(e.target.value);
            errors.clearFieldError("internalMaxPercent");
          }}
        />
        <SelectField
          id="exam-rule-scheme"
          label="Grading scheme"
          required
          value={scheme}
          disabled={schemes.length === 0}
          hint={
            schemes.length === 0
              ? "Set a grading scheme first, in the Grading schemes tab."
              : undefined
          }
          error={errors.fieldErrors.gradingSchemeVersionId}
          onChange={(e) => {
            setScheme(e.target.value);
            errors.clearFieldError("gradingSchemeVersionId");
          }}
        >
          <option value="">Choose a grading scheme</option>
          {schemes.map((item) => (
            <option key={item.id} value={item.id}>
              {item.name}
              {item.status === "DRAFT" ? " (draft)" : ""}
            </option>
          ))}
        </SelectField>
        <DateField
          id="exam-rule-from"
          label="Starts on"
          required
          value={from}
          error={errors.fieldErrors.effectiveFrom}
          onChange={(e) => {
            setFrom(e.target.value);
            errors.clearFieldError("effectiveFrom");
          }}
        />
      </div>
    </FormModal>
  );
}
