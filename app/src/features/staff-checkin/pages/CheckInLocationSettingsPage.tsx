import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Icon } from "../../../components/ui/Icon";
import {
  Button,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  PermissionDeniedState,
  SelectField,
  Spinner,
  TextField,
} from "../../../design-system/components";
import { getPermissionDenialDetails, type PermissionDenialDetails } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";
import { CHECKIN_LIMITS, staffCheckInApi, type LocationConfigResponse } from "../api/staffCheckInApi";
import {
  readServerProblem,
  toLocationRequest,
  validateLocationForm,
  type LocationFormErrors,
  type LocationFormValues,
  type ServerProblem,
} from "../lib/checkInPresentation";
import { CaptureError, getPosition } from "../lib/deviceCapture";
import "../StaffCheckIn.css";

const EMPTY_FORM: LocationFormValues = {
  latitude: "",
  longitude: "",
  radiusMeters: "200",
  gpsAccuracyThresholdMeters: "50",
  timezone: "Asia/Kolkata",
  retentionDays: "180",
  approverForPrincipalRole: "",
};

/** Roles that hold STAFF_ATTENDANCE_CHECKIN_REVIEW above a Principal (sql/76 grants). The server re-checks. */
const APPROVER_ROLE_OPTIONS = [
  { value: "", label: "Not set" },
  { value: "MANAGEMENT", label: "Management" },
  { value: "GOVERNING_BODY_APPROVER", label: "Governing body approver" },
];

function toForm(config: LocationConfigResponse): LocationFormValues {
  return {
    latitude: String(config.latitude ?? ""),
    longitude: String(config.longitude ?? ""),
    radiusMeters: String(config.radiusMeters ?? ""),
    gpsAccuracyThresholdMeters: String(config.gpsAccuracyThresholdMeters ?? ""),
    timezone: config.timezone ?? "",
    retentionDays: String(config.retentionDays ?? ""),
    approverForPrincipalRole: config.approverForPrincipalRole ?? "",
  };
}

type LoadState = "idle" | "loading" | "ready" | "not-configured" | "error" | "denied";

export default function CheckInLocationSettingsPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const activeInstitutionId = useActiveInstitutionId();
  const [pickedInstitutionId, setPickedInstitutionId] = useState("");
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const institutionId = activeInstitutionId || pickedInstitutionId;

  const [loadState, setLoadState] = useState<LoadState>("idle");
  const [loadError, setLoadError] = useState("");
  const [denial, setDenial] = useState<PermissionDenialDetails | null>(null);
  const [saved, setSaved] = useState<LocationConfigResponse | null>(null);
  const [form, setForm] = useState<LocationFormValues>(EMPTY_FORM);
  const [errors, setErrors] = useState<LocationFormErrors>({});
  const [saving, setSaving] = useState(false);
  const [problem, setProblem] = useState<ServerProblem | null>(null);
  const [success, setSuccess] = useState("");
  const [locating, setLocating] = useState(false);
  const [locateMessage, setLocateMessage] = useState("");

  // A tenant-wide role has no institution of its own: offer a picker by name.
  useEffect(() => {
    if (activeInstitutionId || !tenantId) return undefined;
    let active = true;
    institutionService.listInstitutions(tenantId)
      .then((res) => { if (active) setInstitutions(res?.items ?? []); })
      .catch(() => { if (active) setInstitutions([]); });
    return () => { active = false; };
  }, [activeInstitutionId, tenantId]);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoadState("loading");
    setLoadError("");
    setProblem(null);
    setSuccess("");
    try {
      const config = await staffCheckInApi.getLocationConfig(tenantId, institutionId);
      setSaved(config);
      setForm(toForm(config));
      setErrors({});
      setLoadState("ready");
    } catch (error) {
      const details = getPermissionDenialDetails(error);
      if (details) {
        setDenial(details);
        setLoadState("denied");
        return;
      }
      const next = readServerProblem(error);
      if (next.status === 404) {
        // Nothing saved yet: start a new configuration.
        setSaved(null);
        setForm(EMPTY_FORM);
        setErrors({});
        setLoadState("not-configured");
        return;
      }
      setLoadError(next.message);
      setLoadState("error");
    }
  }, [tenantId, institutionId]);

  useEffect(() => { void load(); }, [load]);

  const update = (field: keyof LocationFormValues, value: string) => {
    setForm((current) => ({ ...current, [field]: value }));
    setErrors((current) => (current[field] ? { ...current, [field]: undefined } : current));
    setSuccess("");
  };

  const fillFromCurrentLocation = async () => {
    setLocating(true);
    setLocateMessage("");
    try {
      const fix = await getPosition();
      setForm((current) => ({ ...current, latitude: fix.latitude.toFixed(6), longitude: fix.longitude.toFixed(6) }));
      setErrors((current) => ({ ...current, latitude: undefined, longitude: undefined }));
      setLocateMessage(`Filled from this device's location (accuracy ± ${Math.round(fix.accuracyMeters)} m). Stand at the centre of the campus for the best result.`);
    } catch (error) {
      setLocateMessage(error instanceof CaptureError && error.kind === "location-denied"
        ? "Location access is blocked. Allow location for this site in your browser settings, or type the coordinates."
        : "Your location could not be read. Type the coordinates instead.");
    } finally {
      setLocating(false);
    }
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !institutionId || saving) return;
    const nextErrors = validateLocationForm(form);
    setErrors(nextErrors);
    setProblem(null);
    setSuccess("");
    if (Object.values(nextErrors).some(Boolean)) return;
    setSaving(true);
    try {
      const result = await staffCheckInApi.saveLocationConfig(
        tenantId,
        institutionId,
        toLocationRequest(form, saved ? saved.rowVersion : null),
      );
      setSaved(result);
      setForm(toForm(result));
      setLoadState("ready");
      setSuccess("Check-in location saved. Staff check-ins use it from now on.");
    } catch (error) {
      const details = getPermissionDenialDetails(error);
      setProblem(details
        ? { status: 403, code: details.reasonCode, message: details.message, hint: null }
        : readServerProblem(error));
    } finally {
      setSaving(false);
    }
  };

  const approverOptions = form.approverForPrincipalRole && !APPROVER_ROLE_OPTIONS.some((o) => o.value === form.approverForPrincipalRole)
    ? [...APPROVER_ROLE_OPTIONS, { value: form.approverForPrincipalRole, label: form.approverForPrincipalRole }]
    : APPROVER_ROLE_OPTIONS;
  const conflict = problem?.code === "VERSION_CONFLICT";
  const blockedCount = saved?.blockedReviewCount ?? 0;

  const renderBody = () => {
    if (!institutionId) {
      return institutions.length > 0 ? (
        <InstitutionPicker id="checkin-location-institution" institutions={institutions} value={pickedInstitutionId} onChange={setPickedInstitutionId} />
      ) : (
        <p className="checkin-muted">Finding your institution…</p>
      );
    }
    if (loadState === "loading" || loadState === "idle") return <Spinner label="Loading check-in settings…" />;
    if (loadState === "denied" && denial) return <PermissionDeniedState details={denial} />;
    if (loadState === "error") {
      return <ErrorState title="Could not load check-in settings" message={loadError} action={<Button variant="secondary" onClick={() => void load()}>Retry</Button>} />;
    }
    return (
      <form className="checkin-stack" onSubmit={(event) => void submit(event)} noValidate>
        {loadState === "not-configured" && (
          <Notice tone="info" inline>
            Check-in is not set up for this institution yet. Staff cannot check in until you save a location.
          </Notice>
        )}
        {success && <Notice tone="success" inline>{success}</Notice>}
        {problem && (
          <Notice tone={conflict ? "warning" : "danger"} inline>
            <strong>{conflict ? "These settings changed while you were editing." : "Settings were not saved."}</strong>{" "}
            {conflict ? problem.hint : <>{problem.message}{problem.hint && <> {problem.hint}</>}</>}
            {conflict && (
              <div className="checkin-actions">
                <Button variant="secondary" size="sm" onClick={() => void load()}>Reload settings</Button>
              </div>
            )}
          </Notice>
        )}
        <div className="checkin-form-grid">
          <TextField id="checkin-latitude" label="Latitude" inputMode="decimal" required value={form.latitude}
            error={errors.latitude} hint="Between -90 and 90." onChange={(e) => update("latitude", e.target.value)} />
          <TextField id="checkin-longitude" label="Longitude" inputMode="decimal" required value={form.longitude}
            error={errors.longitude} hint="Between -180 and 180." onChange={(e) => update("longitude", e.target.value)} />
        </div>
        <div className="checkin-actions">
          <Button variant="secondary" size="sm" busy={locating} onClick={() => void fillFromCurrentLocation()}>
            {locating ? "Reading location…" : "Use my current location"}
          </Button>
          {locateMessage && <span className="checkin-muted" role="status">{locateMessage}</span>}
        </div>
        <div className="checkin-form-grid">
          <TextField id="checkin-radius" label="Check-in radius (metres)" inputMode="numeric" required value={form.radiusMeters}
            error={errors.radiusMeters} hint={`Staff must be within this distance of the point above. 1 to ${CHECKIN_LIMITS.maxRadiusMeters} m.`}
            onChange={(e) => update("radiusMeters", e.target.value)} />
          <TextField id="checkin-accuracy" label="Worst allowed location accuracy (metres)" inputMode="numeric" required
            value={form.gpsAccuracyThresholdMeters} error={errors.gpsAccuracyThresholdMeters}
            hint={`Check-ins with a less accurate location are refused. 1 to ${CHECKIN_LIMITS.maxAccuracyThresholdMeters} m.`}
            onChange={(e) => update("gpsAccuracyThresholdMeters", e.target.value)} />
          <TextField id="checkin-timezone" label="Time zone" required value={form.timezone} error={errors.timezone}
            hint="For example Asia/Kolkata. Sets when each check-in day starts and ends."
            onChange={(e) => update("timezone", e.target.value)} />
          <TextField id="checkin-retention" label="Keep check-in photos for (days)" inputMode="numeric" required value={form.retentionDays}
            error={errors.retentionDays}
            hint="Photos are deleted automatically this many days after check-in, once decided (not while under a legal hold). Attendance records are kept."
            onChange={(e) => update("retentionDays", e.target.value)} />
        </div>
        {!form.approverForPrincipalRole && (
          <Notice tone="warning" inline>
            <strong>No one is set to review the Principal's check-ins.</strong>{" "}
            If a Principal's check-in needs a review, it waits and nobody can approve it until you choose a reviewer below and save.
            {blockedCount > 0 && (
              <> {blockedCount === 1 ? "1 check-in is" : `${blockedCount} check-ins are`} waiting for a reviewer now.</>
            )}
          </Notice>
        )}
        {form.approverForPrincipalRole && blockedCount > 0 && (
          <Notice tone="info" inline>
            {blockedCount === 1 ? "1 check-in is" : `${blockedCount} check-ins are`} waiting for a reviewer.
            {" "}Save to send {blockedCount === 1 ? "it" : "them"} to the reviewer you chose.
          </Notice>
        )}
        <SelectField
          id="checkin-principal-approver"
          label="Who reviews the Principal's check-ins"
          value={form.approverForPrincipalRole}
          options={approverOptions}
          hint="Used when a Principal's check-in needs a person to review it. Waiting check-ins are sent to this reviewer as soon as you save."
          onChange={(e) => update("approverForPrincipalRole", e.target.value)}
        />
        <div className="checkin-actions">
          <Button type="submit" busy={saving} disabled={conflict}>{saving ? "Saving…" : "Save settings"}</Button>
          {saved && (
            <Button variant="tertiary" disabled={saving} onClick={() => { setForm(toForm(saved)); setErrors({}); setProblem(null); setSuccess(""); }}>
              Discard changes
            </Button>
          )}
        </div>
      </form>
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Staff check-in location"
        description="Set the campus point and distance staff must be within to check in, and how accurate their location must be."
      />
      <Panel
        title="Campus check-in area"
        action={institutionId && loadState !== "loading" ? (
          <Button variant="tertiary" size="sm" onClick={() => void load()} disabled={saving}>
            <Icon name="refresh" size={14} /> Reload
          </Button>
        ) : undefined}
      >
        {renderBody()}
      </Panel>
    </div>
  );
}
