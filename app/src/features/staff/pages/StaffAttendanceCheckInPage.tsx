import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useParams } from "react-router-dom";
import { Form, Button, EmptyState, Notice, PageHeader, Panel, TextAreaField, TextField } from "../../../design-system/components";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { errorState, useInstitutionType } from "./staffAttendanceShared";
import "./StaffAttendancePages.css";

type CheckInResult = { status: string; capturedAt?: string; approvalStatus?: string };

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

type PermissionHelp = { title: string; steps: string[] };

/** Plain steps when the browser blocked the camera or location (instead of showing a raw error). */
function permissionHelp(error: unknown): PermissionHelp | null {
  const name = (error as { name?: string } | null)?.name;
  const code = (error as { code?: number } | null)?.code;
  if (name === "NotAllowedError" || name === "SecurityError" || name === "PermissionDeniedError") {
    return { title: "Camera access is blocked", steps: [
      "Select the lock or camera icon next to the web address.",
      "Set Camera to Allow.",
      "Press Start camera again.",
    ] };
  }
  if (code === 1 && typeof (error as { PERMISSION_DENIED?: number }).PERMISSION_DENIED === "number") {
    return { title: "Location access is blocked", steps: [
      "Select the lock or location icon next to the web address.",
      "Set Location to Allow.",
      "Press Capture and check in again.",
    ] };
  }
  return null;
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

  const help = error ? permissionHelp(error) : null;
  const outsideArea = Boolean(error) && getApiErrorMessage(error).toLowerCase().includes("outside");
  return (
    <div className="page-container staff-attendance-page">
      <PageHeader title={`${facultyWord} check in / check out`}
        description={`Record your ${facultyWord === "Faculty" ? "College" : "School"} day attendance using the institution GPS area and a live camera photo.`} />
      {outsideArea && <Notice tone="warning" inline>You are outside the institution attendance area. Move inside the marked area and try again. If the location is wrong, contact your institution Admin.</Notice>}
      {help && (
        <Notice tone="danger" inline>
          <strong>{help.title}.</strong> To turn it back on:
          <ol>{help.steps.map((step) => <li key={step}>{step}</li>)}</ol>
        </Notice>
      )}
      {Boolean(error) && !outsideArea && !help && errorState(error, () => setError(null))}
      {feedback && <Notice tone="success" inline>{feedback}</Notice>}
      <div className="staff-attendance-two-column">
        <Panel title="Check in" description={`Allow location access and take a live selfie. A failed liveness check may require approval for this ${facultyWord === "Faculty" ? "College" : "School"} day.`}>
          <video ref={videoRef} className="staff-attendance-camera" playsInline muted aria-label="Live selfie camera" />
          {!cameraReady ? <EmptyState title="Camera not started" description="We use your camera and location only to confirm you are at school. Your browser will ask for permission when you press Start camera." icon="eye" /> : null}
          <div className="staff-attendance-actions">
            {!cameraReady
              ? <Button onClick={() => void startCamera()} disabled={busy}>Start camera</Button>
              : <Button onClick={() => void checkIn()} busy={busy}>{busy ? "Checking in…" : "Capture and check in"}</Button>}
            {cameraReady && <Button variant="secondary" onClick={stopCamera} disabled={busy}>Stop camera</Button>}
          </div>
          {result && <p className="staff-attendance-result">Current status: <strong>{result.status.replaceAll("_", " ")}</strong></p>}
        </Panel>
        <Panel title="Check out" description={`Check out once at the end of your ${facultyWord === "Faculty" ? "College" : "School"} day. Check-out is unavailable without a recorded check-in.`}>
          <p>Check-out saves your end time and worked minutes in the daily attendance record. Your original GPS/photo capture is not changed.</p>
          <Button variant="secondary" onClick={() => void checkOut()} disabled={busy}>{busy ? "Saving…" : "Check out"}</Button>
        </Panel>
      </div>
      <Panel title="Request an attendance correction" description={`If a ${facultyWord === "Faculty" ? "College" : "School"} day check-in or check-out is missing or incorrect, submit the corrected time and reason. The Principal or configured higher authority reviews it in the shared approval inbox.`}>
        <Form className="staff-attendance-policy-grid" onSubmit={(event) => void requestCorrection(event)}>
          <TextField id="correctionDate" label="Attendance date" type="date" value={correctionDate} onChange={(e) => setCorrectionDate(e.target.value)} required />
          <TextField id="correctionCheckIn" label="Correct check-in time" type="time" value={correctionIn} onChange={(e) => setCorrectionIn(e.target.value)} />
          <TextField id="correctionCheckOut" label="Correct check-out time" type="time" value={correctionOut} onChange={(e) => setCorrectionOut(e.target.value)} />
          <TextAreaField id="correctionReason" label="Reason for correction" rows={3} value={correctionReason} onChange={(e) => setCorrectionReason(e.target.value)} required />
          <div className="staff-attendance-form-actions">
            <Button type="submit" disabled={busy || !correctionIn || correctionReason.trim().length < 10}>{busy ? "Submitting…" : "Submit correction request"}</Button>
            {!busy && (!correctionIn || correctionReason.trim().length < 10) && (
              <span className="eds-field__hint">{!correctionIn ? "Enter the correct check-in time." : "Write a reason of at least 10 characters."}</span>
            )}
          </div>
        </Form>
      </Panel>
      <p>If your check-in is still waiting for approval, check-out opens after it is approved. You can also see your check-ins and check out on <Link to="/attendance/check-in">My check-in</Link>.</p>
      <p className="muted">If you are denied access, cannot use location services, or your institution area appears incorrect, contact your School Admin or College Admin.</p>
    </div>
  );
}
