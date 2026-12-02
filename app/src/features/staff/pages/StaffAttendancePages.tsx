import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useParams } from "react-router-dom";
import {
  Button, EmptyState, ErrorState, MetricCard, Notice, PageHeader, Panel,
  PermissionDeniedState, Spinner, TextAreaField, TextField,
} from "../../../design-system/components";
import api from "../../../services/axios";
import { getApiErrorMessage, getPermissionDenialDetails } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { institutionService, type InstitutionType } from "../../institution-admin/api/institutionService";
import "./StaffAttendancePages.css";

type CheckInResult = { status: string; capturedAt?: string; approvalStatus?: string };
type RegisterPayload = {
  date: string;
  counts: { late: number; absent: number; onLeave: number; notYetIn: number };
  rows: { staffName: string; departmentOrClass: string; status: string; checkInAt: string | null; checkOutAt: string | null; workedMinutes: number }[];
};
type MonthlyRow = { staffName: string; presentDays: number; halfDays: number; leaveDays: number; absentDays: number };
type Policy = {
  graceMinutes: number; lateAfterMinutes: number; halfDayMinutes: number; minimumFullDayMinutes: number;
  weeklyOffDays: number[]; alternateSaturdayOff: boolean; alternateSaturdayAnchor: string | null;
  shiftStart: string; shiftEnd: string; timezone: string | null;
};
type AttendanceLocation = {
  latitude: number | null; longitude: number | null; radiusMeters: number;
  gpsAccuracyThresholdMeters: number; timezone: string; retentionDays: number;
};

function useInstitutionType(tenantId?: string, institutionId?: string) {
  const [type, setType] = useState<InstitutionType>("SCHOOL");
  useEffect(() => {
    let active = true;
    if (!tenantId || !institutionId) return () => { active = false; };
    institutionService.listInstitutions(tenantId).then((page) => {
      const item = page.items?.find((entry) => entry.institutionId === institutionId);
      if (active && item) setType(item.institutionType);
    }).catch(() => undefined);
    return () => { active = false; };
  }, [tenantId, institutionId]);
  return type;
}

function errorState(error: unknown, retry: () => void) {
  const denied = getPermissionDenialDetails(error);
  if (denied) return <PermissionDeniedState details={denied} variant="page" />;
  return <ErrorState message={getApiErrorMessage(error)} action={<Button variant="secondary" onClick={retry}>Try again</Button>} />;
}

function blobToBase64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result).split(",")[1] ?? "");
    reader.onerror = () => reject(new Error("The camera image could not be read."));
    reader.readAsDataURL(blob);
  });
}

function dataUrlToBlob(dataUrl: string): Blob {
  const [meta, encoded] = dataUrl.split(",");
  const binary = atob(encoded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  return new Blob([bytes], { type: meta.match(/data:(.*?);/)?.[1] ?? "image/jpeg" });
}

export function StaffAttendanceCheckInPage() {
  const { tenantId: tenantFromRoute, institutionId } = useParams<{ tenantId: string; institutionId: string }>();
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId) ?? tenantFromRoute;
  const facultyWord = useInstitutionType(tenantId, institutionId) === "COLLEGE" ? "Faculty" : "Staff";
  const videoRef = useRef<HTMLVideoElement>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [cameraReady, setCameraReady] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [feedback, setFeedback] = useState("");
  const [result, setResult] = useState<CheckInResult | null>(null);
  const [correctionDate, setCorrectionDate] = useState(new Date().toISOString().slice(0,10));
  const [correctionIn, setCorrectionIn] = useState("");
  const [correctionOut, setCorrectionOut] = useState("");
  const [correctionReason, setCorrectionReason] = useState("");

  const stopCamera = useCallback(() => {
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;
    setCameraReady(false);
  }, []);
  useEffect(() => () => stopCamera(), [stopCamera]);

  const startCamera = async () => {
    setError(null);
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "user" }, audio: false });
      streamRef.current = stream;
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play();
        setCameraReady(true);
      }
    } catch (e) { setError(e); }
  };

  const checkIn = async () => {
    if (!tenantId || !institutionId || !videoRef.current || !cameraReady || busy) return;
    setBusy(true); setError(null); setFeedback(""); setResult(null);
    try {
      const position = await new Promise<GeolocationPosition>((resolve, reject) => {
        navigator.geolocation.getCurrentPosition(resolve, reject, { enableHighAccuracy: true, timeout: 15000, maximumAge: 0 });
      });
      const video = videoRef.current;
      const canvas = document.createElement("canvas");
      canvas.width = 640; canvas.height = 480;
      const context = canvas.getContext("2d");
      if (!context) throw new Error("Camera capture is unavailable. Retry or contact EDU 360 support.");
      const frames: string[] = [];
      for (let frame = 0; frame < 3; frame += 1) {
        context.drawImage(video, 0, 0, canvas.width, canvas.height);
        frames.push(await blobToBase64(dataUrlToBlob(canvas.toDataURL("image/jpeg", 0.82))));
        if (frame < 2) await new Promise((resolve) => window.setTimeout(resolve, 350));
      }
      const selfie = dataUrlToBlob(canvas.toDataURL("image/jpeg", 0.9));
      const form = new FormData();
      form.append("file", new File([selfie], "staff-attendance-selfie.jpg", { type: "image/jpeg" }));
      form.append("purpose", "STAFF_ATTENDANCE_SELFIE");
      form.append("institutionId", institutionId);
      const upload = await api.post<{ fileId: string }>('/api/tenants/' + tenantId + '/files', form);
      const response = await api.post<CheckInResult>('/api/tenants/' + tenantId + '/me/attendance-checkins', {
        photoFileId: upload.data.fileId,
        latitude: position.coords.latitude,
        longitude: position.coords.longitude,
        gpsAccuracyMeters: position.coords.accuracy,
        deviceType: "WEB",
        livenessFrames: frames,
      });
      setResult(response.data);
      setFeedback(response.data.status === "PROVISIONAL"
        ? "Your check-in was captured and is waiting for approval."
        : `Your ${facultyWord === "Faculty" ? "College" : "School"} day check-in was recorded.`);
      stopCamera();
    } catch (e) { setError(e); }
    finally { setBusy(false); }
  };

  const requestCorrection = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || busy || (!correctionIn && !correctionOut) || !correctionReason.trim()) return;
    setBusy(true); setError(null); setFeedback("");
    try {
      await api.post('/api/tenants/' + tenantId + '/me/attendance-corrections', {
        institutionId,
        attendanceDate: correctionDate,
        checkInAt: correctionIn ? new Date(`${correctionDate}T${correctionIn}`).toISOString() : null,
        checkOutAt: correctionOut ? new Date(`${correctionDate}T${correctionOut}`).toISOString() : null,
        reason: correctionReason.trim(),
      });
      setFeedback("Attendance correction request submitted to the approval inbox.");
      setCorrectionReason("");
    } catch (e) { setError(e); }
    finally { setBusy(false); }
  };

  const checkOut = async () => {
    if (!tenantId || busy) return;
    setBusy(true); setError(null); setFeedback(""); setResult(null);
    try {
      const response = await api.post<{ workedMinutes: number; status: string }>(
        '/api/tenants/' + tenantId + '/me/attendance-checkouts');
      setFeedback(`Check-out recorded. Worked time: ${response.data.workedMinutes} minutes · ${response.data.status.replaceAll("_", " ")}.`);
    } catch (e) { setError(e); }
    finally { setBusy(false); }
  };

  const outsideArea = Boolean(error) && getApiErrorMessage(error).toLowerCase().includes("outside");
  return (
    <div className="page-container staff-attendance-page">
      <PageHeader title={`${facultyWord} check in / check out`}
        description={`Record your ${facultyWord === "Faculty" ? "College" : "School"} day attendance using the institution GPS area and a live camera photo.`} />
      {outsideArea && <Notice tone="warning" inline>You are outside the institution attendance area. Move inside the marked area and try again. If the location is wrong, contact your institution Admin.</Notice>}
      {Boolean(error) && !outsideArea && errorState(error, () => setError(null))}
      {feedback && <Notice tone="success" inline>{feedback}</Notice>}
      <div className="staff-attendance-two-column">
        <Panel title="Check in" description={`Allow location access and take a live selfie. A failed liveness check may require approval for this ${facultyWord === "Faculty" ? "College" : "School"} day.`}>
          <video ref={videoRef} className="staff-attendance-camera" playsInline muted aria-label="Live selfie camera" />
          {!cameraReady ? <EmptyState title="Camera not started" description="Start the camera before checking in. Allow camera and location access when prompted." icon="eye" /> : null}
          <div className="staff-attendance-actions">
            {!cameraReady
              ? <Button onClick={() => void startCamera()} disabled={busy}>Start camera</Button>
              : <Button onClick={() => void checkIn()} disabled={busy}>{busy ? "Checking in…" : "Capture and check in"}</Button>}
            {cameraReady && <Button variant="secondary" onClick={stopCamera} disabled={busy}>Stop camera</Button>}
          </div>
          {busy && <Spinner label="Submitting attendance" />}
          {result && <p className="staff-attendance-result">Current status: <strong>{result.status.replaceAll("_", " ")}</strong></p>}
        </Panel>
        <Panel title="Check out" description={`Check out once at the end of your ${facultyWord === "Faculty" ? "College" : "School"} day. Check-out is unavailable without a recorded check-in.`}>
          <p>Check-out saves your end time and worked minutes in the daily attendance record. Your original GPS/photo capture is not changed.</p>
          <Button variant="secondary" onClick={() => void checkOut()} disabled={busy}>{busy ? "Saving…" : "Check out"}</Button>
        </Panel>
      </div>
      <Panel title="Request an attendance correction" description={`If a ${facultyWord === "Faculty" ? "College" : "School"} day check-in or check-out is missing or incorrect, submit the corrected time and reason. The Principal or configured higher authority reviews it in the shared approval inbox.`}>
        <form className="staff-attendance-policy-grid" onSubmit={(event) => void requestCorrection(event)}>
          <TextField id="correctionDate" label="Attendance date" type="date" value={correctionDate} onChange={(e) => setCorrectionDate(e.target.value)} required />
          <TextField id="correctionCheckIn" label="Correct check-in time" type="time" value={correctionIn} onChange={(e) => setCorrectionIn(e.target.value)} />
          <TextField id="correctionCheckOut" label="Correct check-out time" type="time" value={correctionOut} onChange={(e) => setCorrectionOut(e.target.value)} />
          <TextAreaField id="correctionReason" label="Reason for correction" rows={3} value={correctionReason} onChange={(e) => setCorrectionReason(e.target.value)} required />
          <div className="staff-attendance-form-actions"><Button type="submit" disabled={busy || !correctionIn || correctionReason.trim().length < 10}>{busy ? "Submitting…" : "Submit correction request"}</Button></div>
        </form>
      </Panel>
      <p className="muted">If you are denied access, cannot use location services, or your institution area appears incorrect, contact your School Admin or College Admin.</p>
    </div>
  );
}

export function StaffAttendanceRegisterPage() {
  const { tenantId: tenantFromRoute, institutionId } = useParams<{ tenantId: string; institutionId: string }>();
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId) ?? tenantFromRoute;
  const isCollege = useInstitutionType(tenantId, institutionId) === "COLLEGE";
  const staffLabel = isCollege ? "Faculty" : "Staff";
  const [date, setDate] = useState(new Date().toISOString().slice(0,10));
  const [data, setData] = useState<RegisterPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError(null);
    try { const res = await api.get<RegisterPayload>(`/api/tenants/${tenantId}/institutions/${institutionId}/staff-attendance/register`, { params: { date } }); setData(res.data); }
    catch (e) { setError(e); } finally { setLoading(false); }
  }, [tenantId,institutionId,date]);
  useEffect(() => { void load(); }, [load]);
  return (
    <div className="page-container staff-attendance-page">
      <PageHeader title={`Today's ${staffLabel.toLowerCase()} register`} description={`Daily attendance register for ${staffLabel.toLowerCase()} at this institution.`} />
      <TextField id="attendance-date" label={isCollege ? "College day" : "School day"} type="date" value={date} onChange={(e) => setDate(e.target.value)} />
      {Boolean(error) && errorState(error, () => void load())}
      {loading ? <Spinner label="Loading attendance register" /> : data ? <>
        <div className="staff-attendance-metrics">
          <MetricCard label="Late" value={data.counts.late} showSparkline={false} />
          <MetricCard label="Absent" value={data.counts.absent} showSparkline={false} />
          <MetricCard label="On leave" value={data.counts.onLeave} showSparkline={false} />
          <MetricCard label="Not yet in" value={data.counts.notYetIn} showSparkline={false} />
        </div>
        <Panel title={`${staffLabel} attendance`}>
          {data.rows.length === 0 ? <EmptyState title="No attendance rows yet" description="The register will show daily results after check-in or the end-of-day calculation." /> :
            <div className="table-responsive"><table><thead><tr><th>{staffLabel}</th><th>{isCollege ? "Department" : "Class"}</th><th>Status</th><th>Check in</th><th>Check out</th><th>Worked minutes</th></tr></thead>
              <tbody>{data.rows.map((row, index) => <tr key={index}><td>{row.staffName}</td><td>{row.departmentOrClass || "—"}</td><td>{row.status.replaceAll("_"," ")}</td>
                <td>{row.checkInAt ? new Date(row.checkInAt).toLocaleTimeString() : "—"}</td>
                <td>{row.checkOutAt ? new Date(row.checkOutAt).toLocaleTimeString() : "—"}</td><td>{row.workedMinutes}</td></tr>)}</tbody></table></div>}
        </Panel>
      </> : null}
    </div>
  );
}

export function StaffAttendanceMonthlyReportPage() {
  const { tenantId: tenantFromRoute, institutionId } = useParams<{ tenantId: string; institutionId: string }>();
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId) ?? tenantFromRoute;
  const isCollege = useInstitutionType(tenantId, institutionId) === "COLLEGE";
  const [month, setMonth] = useState(new Date().toISOString().slice(0,7));
  const [rows, setRows] = useState<MonthlyRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [feedback, setFeedback] = useState("");
  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError(null);
    try { const res = await api.get<MonthlyRow[]>(`/api/tenants/${tenantId}/institutions/${institutionId}/staff-attendance/report`, { params: { month } }); setRows(res.data ?? []); }
    catch (e) { setError(e); } finally { setLoading(false); }
  }, [tenantId,institutionId,month]);
  useEffect(() => { void load(); }, [load]);
  const exportCsv = async () => {
    if (!tenantId || !institutionId) return;
    try {
      const response = await api.get(`/api/tenants/${tenantId}/institutions/${institutionId}/staff-attendance/report.csv`, { params: { month }, responseType: "blob" });
      const url = URL.createObjectURL(response.data); const anchor = document.createElement("a");
      anchor.href = url; anchor.download = `staff-attendance-${month}.csv`; anchor.click(); URL.revokeObjectURL(url);
      setFeedback("CSV export prepared.");
    } catch (e) { setError(e); }
  };
  return (
    <div className="page-container staff-attendance-page">
      <PageHeader title="Monthly attendance report" description={`Monthly attendance summary for ${isCollege ? "Faculty" : "Staff"}.`} />
      <div className="staff-attendance-toolbar"><TextField id="attendance-month" label="Month" type="month" value={month} onChange={(e) => setMonth(e.target.value)} />
        <Button variant="secondary" onClick={() => void exportCsv()} disabled={loading}>Export CSV</Button></div>
      {feedback && <Notice tone="success" inline>{feedback}</Notice>}
      {Boolean(error) && errorState(error, () => void load())}
      {loading ? <Spinner label="Loading monthly report" /> : rows.length === 0 ? <EmptyState title="No monthly attendance yet" description="Attendance totals will appear when daily records are available." /> :
        <Panel title="Monthly totals"><div className="table-responsive"><table><thead><tr><th>{isCollege ? "Faculty" : "Staff"}</th><th>Present days</th><th>Half days</th><th>Approved leave</th><th>Absent without leave</th></tr></thead>
          <tbody>{rows.map((row,index) => <tr key={index}><td>{row.staffName}</td><td>{row.presentDays}</td><td>{row.halfDays}</td><td>{row.leaveDays}</td><td>{row.absentDays}</td></tr>)}</tbody></table></div></Panel>}
    </div>
  );
}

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
    setSaving(true); setError(null); setFeedback("");
    try {
      const weeklyOffDays = weeklyDays.split(",").map((v) => Number(v.trim())).filter((v) => Number.isInteger(v) && v >= 1 && v <= 7);
      // The time zone is set with the attendance location, not here, so it is not sent with the rules.
      const policyRequest: Partial<Policy> = { ...policy };
      delete policyRequest.timezone;
      const res = await api.put<Policy>("/api/tenants/" + tenantId + "/institutions/" + institutionId + "/attendance-policy", { ...policyRequest, weeklyOffDays });
      if (!isCurrent()) return;
      setPolicy(res.data); setWeeklyDays(res.data.weeklyOffDays.join(",")); setFeedback("Attendance rules saved.");
    } catch (e) { if (isCurrent()) setError(e); } finally { if (isCurrent()) setSaving(false); }
  };
  return (
    <div className="page-container staff-attendance-page">
      <PageHeader title="Attendance rules" description={`Configure the ${isCollege ? "Faculty" : "Staff"} working day and attendance thresholds. C2 bell schedule remains the default unless this institution saves a shift override.`} />
      {Boolean(error) && errorState(error, () => void load())}
      {feedback && <Notice tone="success" inline>{feedback}</Notice>}
      {loading ? <Spinner label="Loading attendance rules" /> : policy ? <Panel title="Institution attendance policy">
        <form className="staff-attendance-policy-grid" onSubmit={(event) => void save(event)}>
          <TextField id="shiftStart" label="Shift starts" type="time" value={policy.shiftStart ?? ""} onChange={(e) => update("shiftStart",e.target.value)} required />
          <TextField id="shiftEnd" label="Shift ends" type="time" value={policy.shiftEnd ?? ""} onChange={(e) => update("shiftEnd",e.target.value)} required />
          <TextField id="timezone" label="Institution time zone (from attendance location)" value={policy.timezone ?? ""} disabled />
          <TextField id="graceMinutes" label="Grace minutes" type="number" min="0" max="240" value={String(policy.graceMinutes)} onChange={(e) => update("graceMinutes",Number(e.target.value))} />
          <TextField id="lateAfterMinutes" label="Late-after minutes" type="number" min="0" max="720" value={String(policy.lateAfterMinutes)} onChange={(e) => update("lateAfterMinutes",Number(e.target.value))} />
          <TextField id="halfDayMinutes" label="Half-day minimum minutes" type="number" min="1" max="1440" value={String(policy.halfDayMinutes)} onChange={(e) => update("halfDayMinutes",Number(e.target.value))} />
          <TextField id="minimumFullDayMinutes" label="Minimum full-day minutes" type="number" min="1" max="1440" value={String(policy.minimumFullDayMinutes)} onChange={(e) => update("minimumFullDayMinutes",Number(e.target.value))} />
          <TextField id="weeklyOffDays" label="Weekly off ISO days (1=Mon…7=Sun)" value={weeklyDays} onChange={(e) => setWeeklyDays(e.target.value)} />
          <TextField id="alternateSaturdayAnchor" label="Alternate Saturday anchor" type="date" value={policy.alternateSaturdayAnchor ?? ""} onChange={(e) => update("alternateSaturdayAnchor",e.target.value || null)} />
          <label className="staff-attendance-check"><input type="checkbox" checked={policy.alternateSaturdayOff} onChange={(e) => update("alternateSaturdayOff",e.target.checked)} /> Alternate Saturdays off</label>
          <div className="staff-attendance-form-actions"><Button type="submit" disabled={saving}>{saving ? "Saving…" : "Save attendance rules"}</Button></div>
        </form>
        <Notice tone="info" inline>Holidays are read from the academic calendar. Do not add a separate holiday list here. School terminology uses Staff and Class; College terminology uses Faculty and Department.</Notice>
      </Panel> : null}
      {!loading && location && (
        <Panel title="Attendance location" description="Set the GPS check-in area, accuracy threshold and local time zone for this institution.">
          {locationError && <Notice tone="danger" inline>{locationError} {!locationAccessDenied && <Button type="button" size="sm" variant="secondary" onClick={() => void load()}>Try again</Button>}</Notice>}
          {locationFeedback && <Notice tone="success" inline>{locationFeedback}</Notice>}
          {!locationError && (
            <Notice tone={locationAccessDenied ? "warning" : locationConfigured ? "success" : "warning"} inline>
              {locationAccessDenied ? "Your role cannot view or change this setting. Contact your Admin." : locationConfigured ? "Attendance location is configured." : "Attendance location is not set. Complete this before enabling staff GPS check-in."}
            </Notice>
          )}
          <form className="staff-attendance-policy-grid" onSubmit={(event) => void saveLocation(event)}>
            <TextField id="locationLatitude" label="Latitude" type="number" disabled={locationAccessDenied} value={location.latitude == null ? "" : String(location.latitude)} onChange={(e) => setLocation((current) => current ? { ...current, latitude: e.target.value === "" ? null : Number(e.target.value) } : current)} required />
            <TextField id="locationLongitude" label="Longitude" type="number" disabled={locationAccessDenied} value={location.longitude == null ? "" : String(location.longitude)} onChange={(e) => setLocation((current) => current ? { ...current, longitude: e.target.value === "" ? null : Number(e.target.value) } : current)} required />
            <TextField id="locationRadius" label="Geofence radius (metres)" type="number" min="1" disabled={locationAccessDenied} value={String(location.radiusMeters)} onChange={(e) => setLocation((current) => current ? { ...current, radiusMeters: Number(e.target.value) } : current)} required />
            <TextField id="locationAccuracy" label="GPS accuracy threshold (metres)" type="number" min="1" disabled={locationAccessDenied} value={String(location.gpsAccuracyThresholdMeters)} onChange={(e) => setLocation((current) => current ? { ...current, gpsAccuracyThresholdMeters: Number(e.target.value) } : current)} required />
            <TextField id="locationTimezone" label="Institution time zone" disabled={locationAccessDenied} value={location.timezone} onChange={(e) => setLocation((current) => current ? { ...current, timezone: e.target.value } : current)} required />
            <TextField id="locationRetention" label="Location evidence retention (days)" type="number" min="1" disabled={locationAccessDenied} value={String(location.retentionDays)} onChange={(e) => setLocation((current) => current ? { ...current, retentionDays: Number(e.target.value) } : current)} required />
            <div className="staff-attendance-form-actions"><Button type="submit" disabled={locationSaving || locationAccessDenied}>{locationSaving ? "Saving…" : "Save attendance location"}</Button></div>
          </form>
        </Panel>
      )}
      <Panel title="Principal leave approver" description="C7 provides a separate institution-level setting for who approves the Principal’s own leave.">
        <p>Choose an eligible Management or Governing Body approver in the institution settings. If the option is unavailable to your role, contact your University Admin.</p>
        <Link to="/university/institutions">Open institution settings</Link>
      </Panel>
    </div>
  );
}
