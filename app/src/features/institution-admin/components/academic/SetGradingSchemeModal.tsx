import { useState } from "react";
import {
  Button,
  CheckboxField,
  DateField,
  FormModal,
  Notice,
  TextField,
} from "../../../../design-system/components";
import { getLocalDateString } from "../../../../utils/dateUtils";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import type { GradeBandInput } from "../../api/academicService";
import { DEFAULT_BANDS, gradeBandProblem, type BandRow } from "./gradeBands";

export interface SetGradingSchemeModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (schemeName: string, effectiveFrom: string, bands: GradeBandInput[]) => Promise<void>;
  saving: boolean;
}

export function SetGradingSchemeModal({
  isOpen,
  onClose,
  onSubmit,
  saving,
}: SetGradingSchemeModalProps) {
  const [schemeName, setSchemeName] = useState("Standard 10-Point CGPA Scale");
  const [schemeEffectiveFrom, setSchemeEffectiveFrom] = useState(getLocalDateString());
  const [bands, setBands] = useState<BandRow[]>(DEFAULT_BANDS);
  const [modalError, setModalError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<{ name?: string; from?: string; bands?: string }>({});

  const handleClose = () => {
    setModalError("");
    setFieldErrors({});
    setBands(DEFAULT_BANDS);
    onClose();
  };

  const updateBand = (index: number, patch: Partial<BandRow>) =>
    setBands((rows) => rows.map((row, i) => (i === index ? { ...row, ...patch } : row)));

  const handleSubmit = async () => {
    setModalError("");
    const next: typeof fieldErrors = {};
    if (!schemeName.trim()) next.name = "Enter a name for the grading scheme.";
    if (!schemeEffectiveFrom) next.from = "Choose when the scheme takes effect.";
    const bandProblem = gradeBandProblem(bands);
    if (bandProblem) next.bands = bandProblem;
    setFieldErrors(next);
    if (next.name || next.from || next.bands) return;
    try {
      await onSubmit(
        schemeName.trim(),
        schemeEffectiveFrom,
        bands.map((row) => ({
          label: row.label.trim(),
          lowerPercent: Number(row.lowerPercent),
          gradePoints: Number(row.gradePoints),
          pass: row.pass,
        })),
      );
      handleClose();
    } catch (err: unknown) {
      setModalError(getApiErrorMessage(err));
    }
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={handleClose}
      kicker="ACADEMIC GOVERNANCE"
      title="Set the grading scheme"
      description="Choose how marks turn into grades. The scheme is saved as a draft; make it active when it is right."
      onSubmit={handleSubmit}
      submitLabel="Save scheme"
      busy={saving}
      error={modalError}
      size="lg"
    >
      <TextField
        id="scheme-name"
        label="Scheme name"
        type="text"
        value={schemeName}
        onChange={(e) => setSchemeName(e.target.value)}
        error={fieldErrors.name}
        required
      />
      <DateField
        id="scheme-effective-from"
        label="Effective from"
        value={schemeEffectiveFrom}
        onChange={(e) => setSchemeEffectiveFrom(e.target.value)}
        error={fieldErrors.from}
        required
      />
      <fieldset className="app-stack">
        <legend>Grade bands</legend>
        <p className="app-hint">
          A mark gets the grade whose start it reaches. One grade must start at 0%. Tick Pass for the passing grades.
        </p>
        {fieldErrors.bands && <Notice tone="danger">{fieldErrors.bands}</Notice>}
        <table className="app-table">
          <thead>
            <tr>
              <th scope="col">Grade</th>
              <th scope="col">Starts at (%)</th>
              <th scope="col">Grade points</th>
              <th scope="col">Pass</th>
              <th scope="col">
                <span className="visually-hidden">Remove</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {bands.map((row, index) => (
              <tr key={index}>
                <td>
                  <TextField
                    id={`band-label-${index}`}
                    label={`Grade, row ${index + 1}`}
                    value={row.label}
                    maxLength={5}
                    onChange={(e) => updateBand(index, { label: e.target.value })}
                  />
                </td>
                <td>
                  <TextField
                    id={`band-start-${index}`}
                    label={`Starts at, row ${index + 1}`}
                    type="number"
                    min="0"
                    max="100"
                    step="0.01"
                    value={row.lowerPercent}
                    onChange={(e) => updateBand(index, { lowerPercent: e.target.value })}
                  />
                </td>
                <td>
                  <TextField
                    id={`band-points-${index}`}
                    label={`Grade points, row ${index + 1}`}
                    type="number"
                    min="0"
                    step="0.01"
                    value={row.gradePoints}
                    onChange={(e) => updateBand(index, { gradePoints: e.target.value })}
                  />
                </td>
                <td>
                  <CheckboxField
                    id={`band-pass-${index}`}
                    label={`Pass, row ${index + 1}`}
                    checked={row.pass}
                    onChange={(e) => updateBand(index, { pass: e.target.checked })}
                  />
                </td>
                <td>
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    disabled={bands.length <= 1}
                    onClick={() => setBands((rows) => rows.filter((_, i) => i !== index))}
                  >
                    Remove
                  </Button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        <div className="app-inline-actions">
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={bands.length >= 20}
            onClick={() =>
              setBands((rows) => [...rows, { label: "", lowerPercent: "", gradePoints: "", pass: true }])
            }
          >
            Add a grade
          </Button>
        </div>
      </fieldset>
    </FormModal>
  );
}

export default SetGradingSchemeModal;
