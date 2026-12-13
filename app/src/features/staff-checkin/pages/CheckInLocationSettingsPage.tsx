import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { Icon } from "../../../components/ui/Icon";
import {
  Form,
  Button,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  PermissionDeniedState,
  SelectField,
  TextField,
} from "../../../design-system/components";
import { getPermissionDenialDetails, type PermissionDenialDetails } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { useInstitutions } from "../../../hooks";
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
import { describePoint, searchPlaces, type Place } from "../lib/mapProvider";
import { LocationMap } from "../components/LocationMap";
import { LoadingBlock } from "../components/LoadingBlock";
import "../StaffCheckIn.css";

const EMPTY_FORM: LocationFormValues = {
  latitude: "",
  longitude: "",
  radiusMeters: "200",
  gpsAccuracyThresholdMeters: "50",
  timezone: "Asia/Kolkata",
  retentionDays: "180",
  approverForPrincipalRole: "",
  addressText: "",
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
    addressText: config.addressText ?? "",
  };
}

/** A number from the form, or null while it is empty or not a valid number in range. */
function asCoordinate(value: string, limit: number): number | null {
  if (!/^\s*-?\d+(\.\d+)?\s*$/.test(value)) return null;
  const number = Number(value);
  return Math.abs(number) <= limit ? number : null;
}

type LoadState = "idle" | "loading" | "ready" | "not-configured" | "error" | "denied";

export default function CheckInLocationSettingsPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const activeInstitutionId = useActiveInstitutionId();
  const [pickedInstitutionId, setPickedInstitutionId] = useState("");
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
  const [searchText, setSearchText] = useState("");
  const [places, setPlaces] = useState<Place[]>([]);
  const [searching, setSearching] = useState(false);
  const [searchNote, setSearchNote] = useState("");
  const [addressBusy, setAddressBusy] = useState(false);
  const addressRequest = useRef<AbortController | null>(null);

  // A tenant-wide role has no institution of its own: offer a picker by name (shared, cached list).
  const institutionList = useInstitutions(tenantId, { enabled: !activeInstitutionId });
  const institutions = institutionList.institutions;

  /** Ask the map service what is at this point and put the answer in the address box. */
  const lookupAddress = useCallback(async (latitude: number, longitude: number) => {
    addressRequest.current?.abort();
    const controller = new AbortController();
    addressRequest.current = controller;
    setAddressBusy(true);
    try {
      const text = await describePoint(latitude, longitude, controller.signal);
      if (controller.signal.aborted) return;
      setForm((current) => ({ ...current, addressText: text ?? current.addressText }));
      if (!text) setSearchNote("No address was found for this spot. You can type a name for it.");
    } catch {
      if (!controller.signal.aborted) setSearchNote("The address could not be looked up. You can type a name for this place.");
    } finally {
      if (!controller.signal.aborted) setAddressBusy(false);
    }
  }, []);

  useEffect(() => () => addressRequest.current?.abort(), []);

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
      if (!config.addressText) void lookupAddress(config.latitude, config.longitude);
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
  }, [tenantId, institutionId, lookupAddress]);

  useEffect(() => { void load(); }, [load]);

  const update = (field: keyof LocationFormValues, value: string) => {
    setForm((current) => ({ ...current, [field]: value }));
    setErrors((current) => (current[field] ? { ...current, [field]: undefined } : current));
    setSuccess("");
  };

  /** The person clicked the map, dragged the pin, or chose a place: that becomes the campus point. */
  const setPoint = useCallback((latitude: number, longitude: number, address?: string) => {
    setForm((current) => ({
      ...current,
      latitude: latitude.toFixed(6),
      longitude: longitude.toFixed(6),
      addressText: address ?? current.addressText,
    }));
    setErrors((current) => ({ ...current, latitude: undefined, longitude: undefined }));
    setSuccess("");
    setSearchNote("");
    if (address === undefined) void lookupAddress(latitude, longitude);
  }, [lookupAddress]);

  const runSearch = async () => {
    if (searching) return; // FE-PERF-003: one place search at a time
    setSearchNote("");
    if (searchText.trim().length < 3) {
      setPlaces([]);
      setSearchNote("Type at least 3 letters of the school name or address.");
      return;
    }
    setSearching(true);
    try {
      const found = await searchPlaces(searchText);
      setPlaces(found);
      if (found.length === 0) setSearchNote("No place matched. Try the area or town name, or click the map.");
    } catch {
      setPlaces([]);
      setSearchNote("The place search is not available right now. Click the map to place the pin instead.");
    } finally {
      setSearching(false);
    }
  };

  const choosePlace = (place: Place) => {
    setPlaces([]);
    setSearchText("");
    setPoint(place.latitude, place.longitude, place.label);
  };

  const fillFromCurrentLocation = async () => {
    setLocating(true);
    setLocateMessage("");
    try {
      const fix = await getPosition();
      setPoint(fix.latitude, fix.longitude);
      setLocateMessage(`Pin moved to this device's location (accuracy ± ${Math.round(fix.accuracyMeters)} m). Stand at the centre of the campus for the best result.`);
    } catch (error) {
      setLocateMessage(error instanceof CaptureError && error.kind === "location-denied"
        ? "Location access is blocked. Allow location for this site in your browser settings, or click the map instead."
        : "Your location could not be read. Click the map or search for the place instead.");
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
      ) : institutionList.error ? (
        <ErrorState title="Could not load your institutions" message="Check your connection and try again." action={<Button variant="secondary" onClick={() => void institutionList.reload()}>Retry</Button>} />
      ) : institutionList.loading ? (
        <LoadingBlock label="Finding your institution…" lines={2} />
      ) : (
        <p className="checkin-muted">No institutions were found for your account.</p>
      );
    }
    if (loadState === "loading" || loadState === "idle") return <LoadingBlock label="Loading check-in settings…" />;
    if (loadState === "denied" && denial) return <PermissionDeniedState details={denial} />;
    if (loadState === "error") {
      return <ErrorState title="Could not load check-in settings" message={loadError} action={<Button variant="secondary" onClick={() => void load()}>Retry</Button>} />;
    }
    return (
      <Form className="checkin-stack" onSubmit={(event) => void submit(event)} noValidate>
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
        <section className="checkin-section" aria-labelledby="checkin-where">
          <h3 id="checkin-where" className="checkin-section__title">1. Where is the campus?</h3>
          <p className="checkin-muted">Search for the school, or click the map to drop the pin. Drag the pin to adjust it. The circle is the area staff can check in from.</p>
          <div className="checkin-search">
            <TextField id="checkin-search" label="Search school name or address" value={searchText} placeholder="For example: Sunrise School, Indiranagar, Bengaluru"
              onChange={(e) => setSearchText(e.target.value)}
              onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); void runSearch(); } }} />
            <Button variant="secondary" busy={searching} onClick={() => void runSearch()}>Search</Button>
          </div>
          {searchNote && <p className="checkin-muted" role="status">{searchNote}</p>}
          {places.length > 0 && (
            <ul className="checkin-results" aria-label="Matching places">
              {places.map((place) => (
                <li key={`${place.latitude},${place.longitude}`}>
                  <button type="button" className="checkin-result" onClick={() => choosePlace(place)}>
                    <Icon name="building" size={16} /> <span>{place.label}</span>
                  </button>
                </li>
              ))}
            </ul>
          )}
          <LocationMap
            label="Map: click to place the campus check-in point"
            latitude={asCoordinate(form.latitude, 90)}
            longitude={asCoordinate(form.longitude, 180)}
            radiusMeters={/^\s*\d+\s*$/.test(form.radiusMeters) ? Number(form.radiusMeters) : null}
            onPick={(latitude, longitude) => setPoint(latitude, longitude)}
          />
          <div className="checkin-actions">
            <Button variant="secondary" size="sm" busy={locating} onClick={() => void fillFromCurrentLocation()}>
              {locating ? "Reading location…" : "Use my current location"}
            </Button>
            {locateMessage && <span className="checkin-muted" role="status">{locateMessage}</span>}
          </div>
          <TextField id="checkin-address" label="Place name or address" value={form.addressText} error={errors.addressText}
            placeholder={addressBusy ? "Finding the address…" : "Shown to admins. You can edit it."}
            hint="This is only a label for people. Check-ins are measured from the pin."
            onChange={(e) => update("addressText", e.target.value)} />
          <details className="checkin-advanced">
            <summary>Enter exact coordinates</summary>
            <div className="checkin-form-grid">
              <TextField id="checkin-latitude" label="Latitude" inputMode="decimal" required value={form.latitude}
                error={errors.latitude} hint="Between -90 and 90." onChange={(e) => update("latitude", e.target.value)} />
              <TextField id="checkin-longitude" label="Longitude" inputMode="decimal" required value={form.longitude}
                error={errors.longitude} hint="Between -180 and 180." onChange={(e) => update("longitude", e.target.value)} />
            </div>
          </details>
          {(errors.latitude || errors.longitude) && !form.latitude && (
            <Notice tone="danger" inline>Choose the campus point: search for it, or click the map.</Notice>
          )}
        </section>
        <section className="checkin-section" aria-labelledby="checkin-rules">
          <h3 id="checkin-rules" className="checkin-section__title">2. Check-in rules</h3>
          <div className="checkin-form-grid">
            <TextField id="checkin-radius" label="Check-in radius (metres)" inputMode="numeric" required value={form.radiusMeters}
              error={errors.radiusMeters} hint={`Staff must be within this distance of the pin. 1 to ${CHECKIN_LIMITS.maxRadiusMeters} m.`}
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
        </section>
        <section className="checkin-section" aria-labelledby="checkin-review">
          <h3 id="checkin-review" className="checkin-section__title">3. Who reviews the Principal</h3>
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
        </section>
        <div className="checkin-actions">
          <Button type="submit" busy={saving} disabled={conflict}>{saving ? "Saving…" : "Save settings"}</Button>
          {saved && (
            <Button variant="tertiary" disabled={saving} onClick={() => { setForm(toForm(saved)); setErrors({}); setProblem(null); setSuccess(""); }}>
              Discard changes
            </Button>
          )}
        </div>
      </Form>
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Check-in location"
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
