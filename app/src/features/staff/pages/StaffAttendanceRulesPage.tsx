import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useParams } from "react-router-dom";
import { Form, Button, Notice, PageHeader, Panel, SkeletonPage, TextField } from "../../../design-system/components";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { errorState, useInstitutionType } from "./staffAttendanceShared";
import "./StaffAttendancePages.css";

type Policy = {
  graceMinutes: number; lateAfterMinutes: number; halfDayMinutes: number; minimumFullDayMinutes: number;
  weeklyOffDays: number[]; alternateSaturdayOff: boolean; alternateSaturdayAnchor: string | null;
  shiftStart: string; shiftEnd: string; timezone: string | null;
};
type AttendanceLocation = {
  latitude: number | null; longitude: number | null; radiusMeters: number;
  gpsAccuracyThresholdMeters: number; timezone: string; retentionDays: number;
};

export function StaffAttendanceRulesPage() {
  const { tenantId: tenantFromRoute, institutionId } = useParams<{ tenantId: string; institutionId: string }>();
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId) ?? tenantFromRoute;
  const isCollege = useInstitutionType(tenantId, institutionId) === "COLLEGE";
  const requestVersionRef = useRef(0);
  const [policy, setPolicy] = useState<Policy | null>(null);
  const [location, setLocation] = useState<AttendanceLocation | null>(null);
  const [locationConfigured, setLocationConfigured] = useState(false);
  const [locationSaving, setLocationSaving] = useState(false);
  const [locationAccessDenied, setLocationAccessDenied] = useState(false);
  const [locationError, setLocationError] = useState<string | null>(null);
  const [locationFeedback, setLocationFeedback] = useState("");
  const [weeklyDays, setWeeklyDays] = useState("7");
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [feedback, setFeedback] = useState("");
  // A failed save stays beside the button and keeps what was typed.
  const [saveError, setSaveError] = useState("");
  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    const requestVersion = ++requestVersionRef.current;
    const isCurrent = () => requestVersionRef.current === requestVersion;
    setLoading(true); setError(null); setPolicy(null); setFeedback(""); setLocationError(null);
    setLocationAccessDenied(false); setLocation(null); setLocationConfigured(false); setLocationFeedback(""); setLocationSaving(false); setSaving(false);
    try {
      const policyRes = await api.get<Policy>("/api/tenants/" + tenantId + "/institutions/" + institutionId + "/attendance-policy");
      if (!isCurrent()) return;
      setPolicy(policyRes.data); setWeeklyDays((policyRes.data.weeklyOffDays ?? [7]).join(","));
      try {
        const locationRes = await api.get<AttendanceLocation | null>("/api/tenants/" + tenantId + "/institutions/" + institutionId + "/attendance-location");
        if (!isCurrent()) return;
        setLocationConfigured(!!locationRes.data);
        setLocation(locationRes.data ?? { latitude: null, longitude: null, radiusMeters: 200, gpsAccuracyThresholdMeters: 50, timezone: "Asia/Kolkata", retentionDays: 180 });
        setLocationError(null); setLocationAccessDenied(false);
      } catch (locationLoadError) {
        if (!isCurrent()) return;
        const status = (locationLoadError as { response?: { status?: number } })?.response?.status;
        setLocationAccessDenied(status === 403);
        setLocationError(status === 403 ? "You don't have access to manage this attendance location. Contact your Admin." : "Could not load this. Try again, or contact your Admin.");
        setLocationConfigured(false);
        setLocation({ latitude: null, longitude: null, radiusMeters: 200, gpsAccuracyThresholdMeters: 50, timezone: "Asia/Kolkata", retentionDays: 180 });
      }
    } catch (e) { if (isCurrent()) setError(e); } finally { if (isCurrent()) setLoading(false); }
  }, [tenantId,institutionId]);
  useEffect(() => {
    void load();
    return () => { requestVersionRef.current += 1; };
  }, [load]);
  const update = <K extends keyof Policy>(key: K, value: Policy[K]) => setPolicy((current) => current ? { ...current, [key]: value } : current);
  const saveLocation = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !institutionId || !location) return;
    const requestVersion = requestVersionRef.current;
    const isCurrent = () => requestVersionRef.current === requestVersion;
    setLocationSaving(true); setLocationError(null); setLocationFeedback("");
    try {
      const res = await api.put<AttendanceLocation>("/api/tenants/" + tenantId + "/institutions/" + institutionId + "/attendance-location", location);
      if (!isCurrent()) return;
      setLocation(res.data); setLocationConfigured(true); setLocationAccessDenied(false);
      setLocationFeedback("Attendance location saved. Staff check-in now uses this GPS area.");
    } catch (e) {
      if (!isCurrent()) return;
      const status = (e as { response?: { status?: number } })?.response?.status;
      setLocationAccessDenied(status === 403);
      setLocationError(status === 403 ? "You don't have access to save this attendance location. Contact your Admin." : getApiErrorMessage(e) || "Could not save this. Try again, or contact your Admin.");
    } finally { if (isCurrent()) setLocationSaving(false); }
  };
  const save = async (event: FormEvent) => {
    event.preventDefault(); if (!tenantId || !institutionId || !policy) return;
    const requestVersion = requestVersionRef.current;
    const isCurrent = () => requestVersionRef.current === requestVersion;
    setSaving(true); setError(null); setSaveError(""); setFeedback("");
    try {
      const weeklyOffDays = weeklyDays.split(",").map((v) => Number(v.trim())).filter((v) => Number.isInteger(v) && v >= 1 && v <= 7);
      // The time zone is set with the attendance location, not here, so it is not sent with the rules.
      const policyRequest: Partial<Policy> = { ...policy };
      delete policyRequest.timezone;
      const res = await api.put<Policy>("/api/tenants/" + tenantId + "/institutions/" + institutionId + "/attendance-policy", { ...policyRequest, weeklyOffDays });
      if (!isCurrent()) return;
      setPolicy(res.data); setWeeklyDays(res.data.weeklyOffDays.join(",")); setFeedback("Attendance rules saved.");
    } catch (e) { if (isCurrent()) setSaveError(getApiErrorMessage(e)); } finally { if (isCurrent()) setSaving(false); }
  };
  return (
    <div className="page-container staff-attendance-page">
      <PageHeader title="Attendance rules" description={`Configure the ${isCollege ? "Faculty" : "Staff"} working day and attendance thresholds. The school or college bell timings are used unless you set shift times here.`} />
      {Boolean(error) && errorState(error, () => void load())}
      {feedback && <Notice tone="success" onDismiss={() => setFeedback("")}>{feedback}</Notice>}
      {loading ? <SkeletonPage title="Loading attendance rules" /> : policy ? <Panel title="Institution attendance policy">
        <Form className="staff-attendance-policy-grid" onSubmit={(event) => void save(event)}>
          <TextField id="shiftStart" label="Shift starts" type="time" value={policy.shiftStart ?? ""} onChange={(e) => update("shiftStart",e.target.value)} required />
          <TextField id="shiftEnd" label="Shift ends" type="time" value={policy.shiftEnd ?? ""} onChange={(e) => update("shiftEnd",e.target.value)} required />
          <TextField id="timezone" label="Institution time zone (from attendance location)" value={policy.timezone ?? ""} disabled />
          <TextField id="graceMinutes" label="Grace minutes" type="number" min="0" max="240" value={String(policy.graceMinutes)} onChange={(e) => update("graceMinutes",Number(e.target.value))} />
          <TextField id="lateAfterMinutes" label="Late-after minutes" type="number" min="0" max="720" value={String(policy.lateAfterMinutes)} onChange={(e) => update("lateAfterMinutes",Number(e.target.value))} />
          <TextField id="halfDayMinutes" label="Half-day minimum minutes" type="number" min="1" max="1440" value={String(policy.halfDayMinutes)} onChange={(e) => update("halfDayMinutes",Number(e.target.value))} />
          <TextField id="minimumFullDayMinutes" label="Minimum full-day minutes" type="number" min="1" max="1440" value={String(policy.minimumFullDayMinutes)} onChange={(e) => update("minimumFullDayMinutes",Number(e.target.value))} />
          <TextField id="weeklyOffDays" label="Weekly off days (1 = Monday … 7 = Sunday)" value={weeklyDays} onChange={(e) => setWeeklyDays(e.target.value)} />
          <TextField id="alternateSaturdayAnchor" label="Alternate Saturday anchor" type="date" value={policy.alternateSaturdayAnchor ?? ""} onChange={(e) => update("alternateSaturdayAnchor",e.target.value || null)} />
          <label className="staff-attendance-check"><input type="checkbox" checked={policy.alternateSaturdayOff} onChange={(e) => update("alternateSaturdayOff",e.target.checked)} /> Alternate Saturdays off</label>
          {saveError && <div className="staff-attendance-form-actions"><Notice tone="danger" inline>{saveError}</Notice></div>}
          <div className="staff-attendance-form-actions"><Button type="submit" disabled={saving}>{saving ? "Saving…" : "Save attendance rules"}</Button></div>
        </Form>
        <Notice tone="info" inline>Holidays are read from the academic calendar. Do not add a separate holiday list here. School terminology uses Staff and Class; College terminology uses Faculty and Department.</Notice>
      </Panel> : null}
      {!loading && location && (
        <Panel title="Attendance location" description="Set the GPS check-in area, accuracy threshold and local time zone for this institution.">
          <p>This is the same setting as <Link to="/admin/setup/check-in-location">Check-in location</Link>, which also has a map. A change in either place applies to both.</p>
          {locationError && <Notice tone="danger" inline>{locationError} {!locationAccessDenied && <Button type="button" size="sm" variant="secondary" onClick={() => void load()}>Try again</Button>}</Notice>}
          {!locationError && (
            <Notice tone={locationAccessDenied ? "warning" : locationConfigured ? "success" : "warning"} inline>
              {locationAccessDenied ? "Your role cannot view or change this setting. Contact your Admin." : locationConfigured ? "Attendance location is configured." : "Attendance location is not set. Complete this before enabling staff GPS check-in."}
            </Notice>
          )}
          <Form className="staff-attendance-policy-grid" onSubmit={(event) => void saveLocation(event)}>
            <TextField id="locationLatitude" label="Latitude" type="number" disabled={locationAccessDenied} value={location.latitude == null ? "" : String(location.latitude)} onChange={(e) => setLocation((current) => current ? { ...current, latitude: e.target.value === "" ? null : Number(e.target.value) } : current)} required />
            <TextField id="locationLongitude" label="Longitude" type="number" disabled={locationAccessDenied} value={location.longitude == null ? "" : String(location.longitude)} onChange={(e) => setLocation((current) => current ? { ...current, longitude: e.target.value === "" ? null : Number(e.target.value) } : current)} required />
            <TextField id="locationRadius" label="Geofence radius (metres)" type="number" min="1" disabled={locationAccessDenied} value={String(location.radiusMeters)} onChange={(e) => setLocation((current) => current ? { ...current, radiusMeters: Number(e.target.value) } : current)} required />
            <TextField id="locationAccuracy" label="GPS accuracy threshold (metres)" type="number" min="1" disabled={locationAccessDenied} value={String(location.gpsAccuracyThresholdMeters)} onChange={(e) => setLocation((current) => current ? { ...current, gpsAccuracyThresholdMeters: Number(e.target.value) } : current)} required />
            <TextField id="locationTimezone" label="Institution time zone" disabled={locationAccessDenied} value={location.timezone} onChange={(e) => setLocation((current) => current ? { ...current, timezone: e.target.value } : current)} required />
            <TextField id="locationRetention" label="Location evidence retention (days)" type="number" min="1" disabled={locationAccessDenied} value={String(location.retentionDays)} onChange={(e) => setLocation((current) => current ? { ...current, retentionDays: Number(e.target.value) } : current)} required />
            {locationFeedback && <div className="staff-attendance-form-actions"><Notice tone="success" inline>{locationFeedback}</Notice></div>}
            <div className="staff-attendance-form-actions"><Button type="submit" disabled={locationSaving || locationAccessDenied}>{locationSaving ? "Saving…" : "Save attendance location"}</Button></div>
          </Form>
        </Panel>
      )}
      <Panel title="Principal leave approver" description="A separate setting decides who approves the Principal’s own leave.">
        <p>Choose an eligible Management or Governing Body approver in the institution settings. If the option is unavailable to your role, contact your University Admin.</p>
        <Link to="/admin/institutions">Open institution settings</Link>
      </Panel>
    </div>
  );
}
