import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Icon } from "../../../components/ui/Icon";
import {
  Button,
  EmptyState,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  PermissionDeniedState,
} from "../../../design-system/components";
import { getPermissionDenialDetails, type PermissionDenialDetails } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { NoStaffProfileNotice } from "../../../components/feedback/NoStaffProfileNotice";
import { isSchoolRoleCode } from "../../../components/feedback/noStaffProfile";
import { staffCheckInApi, type CheckInConsentResponse, type CheckInStatusResponse } from "../api/staffCheckInApi";
import {
  CONSENT_TEXT_VERSION,
  consentPoints,
  formatDateTime,
  formatMeters,
  readServerProblem,
  statusPresentation,
  type ServerProblem,
} from "../lib/checkInPresentation";
import {
  CaptureError,
  captureFrames,
  detectDeviceType,
  getPosition,
  openCamera,
  stopStream,
  type CaptureFailureKind,
  type PositionFix,
} from "../lib/deviceCapture";
import { LoadingBlock } from "../components/LoadingBlock";
import { CheckInStatusBadge } from "../components/CheckInStatusBadge";
import { DayEndPanels } from "../components/DayEndPanels";
import "../StaffCheckIn.css";

type Phase = "idle" | "starting" | "live" | "capturing" | "uploading" | "submitting";

/** A location older than this is read again before submitting (a stale fix could be from elsewhere). */
const MAX_FIX_AGE_MS = 60_000;
const HISTORY_PAGE = 10;

const CAPTURE_HELP: Record<CaptureFailureKind, { title: string; help: string; steps?: string[] }> = {
  "camera-denied": {
    title: "Camera access is blocked",
    help: "To turn it back on:",
    steps: [
      "Select the lock or camera icon next to the web address.",
      "Set Camera to Allow.",
      "Press Try again below.",
    ],
  },
  "camera-missing": {
    title: "No camera found",
    help: "Use a phone, or a laptop with a working camera.",
  },
  "camera-busy": {
    title: "The camera is in use",
    help: "Close other apps or tabs that are using the camera, then press Try again.",
  },
  "camera-unsupported": {
    title: "The camera could not start",
    help: "Use a current version of Chrome, Edge, Safari or Firefox, then try again.",
  },
  "insecure-context": {
    title: "This address is not secure",
    help: "Open EDU 360 from its secure (https) address. Browsers only allow the camera and location there.",
  },
  "location-denied": {
    title: "Location access is blocked",
    help: "To turn it back on:",
    steps: [
      "Select the lock or location icon next to the web address.",
      "Set Location to Allow, and turn on precise location if your device asks.",
      "Press Try again below.",
    ],
  },
  "location-unavailable": {
    title: "Your location is not available",
    help: "Turn on location services on your device, then press Try again.",
  },
  "location-timeout": {
    title: "Finding your location took too long",
    help: "Move near a window or outdoors, then press Try again.",
  },
  "location-unsupported": {
    title: "This browser cannot share your location",
    help: "Use a current version of Chrome, Edge, Safari or Firefox, then try again.",
  },
};

function CaptureProblem({ kind }: { kind: CaptureFailureKind }) {
  const view = CAPTURE_HELP[kind];
  return (
    <Notice tone="danger" inline>
      <strong>{view.title}.</strong> {view.help}
      {view.steps && <ol className="checkin-steps">{view.steps.map((step) => <li key={step}>{step}</li>)}</ol>}
    </Notice>
  );
}

function asCaptureError(error: unknown, fallback: CaptureFailureKind): CaptureError {
  return error instanceof CaptureError ? error : new CaptureError(fallback, "Capture failed.");
}

function TodayStatus({ record }: { record: CheckInStatusResponse }) {
  const view = statusPresentation(record.status);
  const time = new Date(record.capturedAt);
  const timeText = Number.isNaN(time.getTime()) ? "today" : time.toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" });
  return (
    <div className="checkin-status-card" data-testid="today-status">
      <div className="checkin-status-card__top">
        <h3>Checked in at {timeText}</h3>
        <CheckInStatusBadge status={record.status} />
      </div>
      <p className="checkin-muted">{view.description}</p>
      {record.status === "REJECTED" && (
        <Notice tone="danger" inline>
          <strong>Reason:</strong> {record.reviewNote?.trim() || "No reason was recorded."}
        </Notice>
      )}
      <dl className="checkin-facts">
        <div><dt>Distance from campus point</dt><dd>{formatMeters(record.distanceFromInstitutionM)}</dd></div>
        <div><dt>Location accuracy</dt><dd>± {formatMeters(record.gpsAccuracyMeters)}</dd></div>
        {record.reviewedAt && <div><dt>Reviewed</dt><dd>{formatDateTime(record.reviewedAt)}</dd></div>}
        {record.status !== "REJECTED" && record.reviewNote && <div><dt>Reviewer note</dt><dd>{record.reviewNote}</dd></div>}
      </dl>
      <p className="checkin-muted">Only one check-in is allowed each day.</p>
    </div>
  );
}

export default function StaffCheckInPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const roleCode = useAppSelector((state) => state.auth.user?.roleCode);

  const [history, setHistory] = useState<CheckInStatusResponse[]>([]);
  const [historyState, setHistoryState] = useState<"loading" | "ready" | "error" | "denied" | "noProfile">("loading");
  const [historyError, setHistoryError] = useState("");
  const [denial, setDenial] = useState<PermissionDenialDetails | null>(null);
  const [visibleCount, setVisibleCount] = useState(HISTORY_PAGE);

  // Consent lives on the server (per institution and notice version); the submit is refused without it.
  const [consent, setConsent] = useState<CheckInConsentResponse | null>(null);
  const [consentState, setConsentState] = useState<"loading" | "ready" | "error">("loading");
  const [consentError, setConsentError] = useState<ServerProblem | null>(null);
  const [savingConsent, setSavingConsent] = useState(false);
  const consented = Boolean(consent?.consented && consent.consentTextVersion === CONSENT_TEXT_VERSION);
  const [phase, setPhase] = useState<Phase>("idle");
  const [captureError, setCaptureError] = useState<CaptureError | null>(null);
  const [fix, setFix] = useState<PositionFix | null>(null);
  const [locating, setLocating] = useState(false);
  const [locationError, setLocationError] = useState<CaptureError | null>(null);
  const [problem, setProblem] = useState<ServerProblem | null>(null);
  const [alreadyMessage, setAlreadyMessage] = useState("");
  const [justSubmitted, setJustSubmitted] = useState<CheckInStatusResponse | null>(null);

  const streamRef = useRef<MediaStream | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);

  const loadHistory = useCallback(async () => {
    if (!tenantId) {
      setHistoryState("error");
      setHistoryError("Your account is not linked to an institution. Contact your administrator.");
      return;
    }
    setHistoryState("loading");
    setHistoryError("");
    try {
      setHistory(await staffCheckInApi.listOwn(tenantId));
      setHistoryState("ready");
    } catch (error) {
      const details = getPermissionDenialDetails(error);
      if (details) {
        setDenial(details);
        setHistoryState("denied");
      } else if (readServerProblem(error).status === 404) {
        // No staff profile yet: a friendly info message, not an error.
        setHistoryState("noProfile");
      } else {
        setHistoryError(readServerProblem(error).message);
        setHistoryState("error");
      }
    }
  }, [tenantId]);

  useEffect(() => { void loadHistory(); }, [loadHistory]);

  const loadConsent = useCallback(async () => {
    if (!tenantId) return;
    setConsentState("loading");
    setConsentError(null);
    try {
      setConsent(await staffCheckInApi.getConsent(tenantId));
      setConsentState("ready");
    } catch (error) {
      setConsentError(readServerProblem(error));
      setConsentState("error");
    }
  }, [tenantId]);

  useEffect(() => { void loadConsent(); }, [loadConsent]);

  const acceptConsent = async () => {
    if (!tenantId || savingConsent) return;
    setSavingConsent(true);
    setConsentError(null);
    try {
      setConsent(await staffCheckInApi.recordConsent(tenantId, CONSENT_TEXT_VERSION));
    } catch (error) {
      setConsentError(readServerProblem(error));
    } finally {
      setSavingConsent(false);
    }
  };

  const stopCamera = useCallback(() => {
    stopStream(streamRef.current);
    streamRef.current = null;
  }, []);

  // Always release the camera when leaving the page.
  const unmountedRef = useRef(false);
  useEffect(() => {
    unmountedRef.current = false;
    return () => { unmountedRef.current = true; stopCamera(); };
  }, [stopCamera]);

  // Attach the live stream once the <video> is on screen (autoPlay starts it).
  useEffect(() => {
    if ((phase === "live" || phase === "capturing") && videoRef.current && streamRef.current
      && videoRef.current.srcObject !== streamRef.current) {
      videoRef.current.srcObject = streamRef.current;
    }
  }, [phase]);

  const readLocation = useCallback(async (): Promise<PositionFix | null> => {
    setLocating(true);
    setLocationError(null);
    try {
      const next = await getPosition();
      setFix(next);
      return next;
    } catch (error) {
      setFix(null);
      setLocationError(asCaptureError(error, "location-unavailable"));
      return null;
    } finally {
      setLocating(false);
    }
  }, []);

  const startCapture = useCallback(async () => {
    setPhase("starting");
    setCaptureError(null);
    setProblem(null);
    try {
      const stream = await openCamera();
      if (unmountedRef.current) { stopStream(stream); return; } // FE-SEC-011: page closed while camera was opening
      streamRef.current = stream;
    } catch (error) {
      setCaptureError(asCaptureError(error, "camera-unsupported"));
      setPhase("idle");
      return;
    }
    setPhase("live");
    void readLocation();
  }, [readLocation]);

  const cancelCapture = () => {
    stopCamera();
    setPhase("idle");
    setProblem(null);
  };

  const submit = async () => {
    if (!tenantId || !videoRef.current) return;
    setProblem(null);
    let position = fix;
    if (!position || Date.now() - position.takenAt > MAX_FIX_AGE_MS) {
      position = await readLocation();
      if (!position) return;
    }
    try {
      setPhase("capturing");
      const frames = await captureFrames(videoRef.current);
      setPhase("uploading");
      const upload = await staffCheckInApi.uploadSelfie(tenantId, frames.photo);
      setPhase("submitting");
      const result = await staffCheckInApi.submit(tenantId, {
        photoFileId: upload.fileId,
        latitude: position.latitude,
        longitude: position.longitude,
        gpsAccuracyMeters: Math.round(position.accuracyMeters * 100) / 100,
        deviceType: detectDeviceType(),
        livenessFrames: frames.framesBase64,
      });
      stopCamera();
      setPhase("idle");
      setJustSubmitted(result);
      void loadHistory();
    } catch (error) {
      const next = readServerProblem(error);
      if (next.status === 409 && next.code === "DUPLICATE_RESOURCE") {
        stopCamera();
        setPhase("idle");
        setAlreadyMessage(next.message);
        void loadHistory();
        return;
      }
      if (next.code === "CHECKIN_CONSENT_REQUIRED") {
        // The server has no consent on record (e.g. the notice changed): ask again.
        stopCamera();
        setPhase("idle");
        void loadConsent();
        return;
      }
      setProblem(next);
      setPhase("live");
    }
  };

  const today = useMemo(
    // "Today" is the institution's day, decided by the server - never the browser clock.
    () => justSubmitted ?? history.find((record) => record.today) ?? null,
    [history, justSubmitted],
  );

  const institutionId = consent?.institutionId ?? history[0]?.institutionId ?? "";
  const busy = phase === "capturing" || phase === "uploading" || phase === "submitting";
  const busyLabel = phase === "capturing" ? "Taking photos…" : phase === "uploading" ? "Sending photo…" : "Checking in…";

  const renderCapture = () => (
    <div className="checkin-stack">
      <div className="checkin-camera">
        {phase === "live" || busy ? (
          <video ref={videoRef} autoPlay playsInline muted aria-label="Live camera preview" />
        ) : (
          <div className="checkin-camera__placeholder">
            <Icon name="user" size={32} />
            <span>{phase === "starting" ? "Starting the camera…" : "The camera is off."}</span>
          </div>
        )}
      </div>

      {captureError && <CaptureProblem kind={captureError.kind} />}

      {(phase === "live" || busy) && (
        <dl className="checkin-facts" aria-live="polite">
          <div>
            <dt>Your location</dt>
            <dd>{locating ? "Finding your location…" : fix ? "Found" : "Not available"}</dd>
          </div>
          <div>
            <dt>Location accuracy</dt>
            <dd>{fix && !locating ? `± ${formatMeters(fix.accuracyMeters)}` : "—"}</dd>
          </div>
        </dl>
      )}

      {locationError && <CaptureProblem kind={locationError.kind} />}

      {problem && (
        <Notice tone="danger" inline>
          <strong>Check-in was not accepted.</strong> {problem.message}
          {problem.hint && <> {problem.hint}</>}
        </Notice>
      )}

      {(phase === "idle" || phase === "starting") && !captureError && (
        <Notice tone="info" inline>We use your camera and location only to confirm you are at school. Your browser will ask for permission when you press Start camera.</Notice>
      )}
      <div className="checkin-actions">
        {phase === "idle" || phase === "starting" ? (
          <Button onClick={() => void startCapture()} busy={phase === "starting"}>
            {phase === "starting" ? "Starting camera…" : captureError ? "Try again" : "Start camera"}
          </Button>
        ) : (
          <>
            <Button onClick={() => void submit()} busy={busy} disabled={locating || !fix}>
              {busy ? busyLabel : "Check in now"}
            </Button>
            <Button variant="secondary" onClick={() => void readLocation()} disabled={busy || locating}>
              {locationError ? "Try again" : "Refresh location"}
            </Button>
            <Button variant="tertiary" onClick={cancelCapture} disabled={busy}>Stop camera</Button>
          </>
        )}
      </div>
      <p className="checkin-muted">
        {phase === "live" || busy
          ? "Look at the camera and hold still. We take three quick photos over about one second."
          : "Nothing is sent until you press Check in now."}
      </p>
    </div>
  );

  const renderConsent = () => (
    <div className="checkin-stack checkin-consent">
      <h3 className="checkin-section-title">Before your first check-in</h3>
      <ul>
        {consentPoints(consent?.retentionDays ?? null).map((point) => <li key={point}>{point}</li>)}
      </ul>
      {consentError && (
        <Notice tone="danger" inline>
          <strong>Your answer was not saved.</strong> {consentError.message}
          {consentError.hint && <> {consentError.hint}</>}
        </Notice>
      )}
      <div className="checkin-actions">
        <Button onClick={() => void acceptConsent()} busy={savingConsent}>
          {savingConsent ? "Saving…" : "I understand, continue"}
        </Button>
      </div>
    </div>
  );

  const renderToday = () => {
    if (historyState === "loading") return <LoadingBlock label="Loading today's check-in…" />;
    if (historyState === "denied" && denial) return <PermissionDeniedState details={denial} />;
    if (historyState === "noProfile" || consentError?.status === 404) {
      return <NoStaffProfileNotice school={isSchoolRoleCode(roleCode)} feature="Daily check-in" />;
    }
    if (historyState === "error") {
      return (
        <ErrorState
          title="Could not load your check-ins"
          message={historyError}
          action={<Button variant="secondary" onClick={() => void loadHistory()}>Retry</Button>}
        />
      );
    }
    if (today) return <TodayStatus record={today} />;
    if (alreadyMessage) {
      return (
        <Notice tone="info" inline>
          <strong>{alreadyMessage}</strong> Your check-in for today is already recorded. You can see it in Recent check-ins.
        </Notice>
      );
    }
    if (consentState === "loading") return <LoadingBlock label="Loading…" />;
    if (consentState === "error") {
      return (
        <ErrorState
          title="Could not check your consent"
          message={consentError?.message ?? "Please try again."}
          action={<Button variant="secondary" onClick={() => void loadConsent()}>Retry</Button>}
        />
      );
    }
    if (!consented) return renderConsent();
    return renderCapture();
  };

  return (
    <div className="app-page">
      <PageHeader
        title="My check-in"
        description="Check in for the day with a photo from your camera and your current location. You must be on campus."
      />
      <div className="checkin-layout">
        <Panel title="Today" description="One check-in each day.">
          {renderToday()}
        </Panel>
        <Panel
          title="Recent check-ins"
          action={historyState === "ready" ? (
            <Button variant="tertiary" size="sm" onClick={() => void loadHistory()}>
              <Icon name="refresh" size={14} /> Refresh
            </Button>
          ) : undefined}
        >
          {historyState === "loading" ? (
            <LoadingBlock label="Loading your check-ins…" />
          ) : historyState !== "ready" ? (
            <p className="checkin-muted">Your history is not available.</p>
          ) : history.length === 0 ? (
            <EmptyState icon="clock" title="No check-ins yet" description="Your check-ins will appear here." />
          ) : (
            <div className="checkin-stack">
              <ul className="checkin-history" aria-label="Recent check-ins">
                {history.slice(0, visibleCount).map((record) => (
                  <li key={record.staffAttendanceCheckinId}>
                    <span className="checkin-history__top">
                      <span>{formatDateTime(record.capturedAt)}</span>
                      <CheckInStatusBadge status={record.status} />
                    </span>
                    <span className="checkin-history__meta">
                      Distance {formatMeters(record.distanceFromInstitutionM)} · Accuracy ± {formatMeters(record.gpsAccuracyMeters)}
                    </span>
                    {record.status === "REJECTED" && (
                      <span className="checkin-history__meta">Reason: {record.reviewNote?.trim() || "No reason was recorded."}</span>
                    )}
                    {record.photoPurged && (
                      <span className="checkin-history__meta">Photo deleted after the retention period. The attendance record is kept.</span>
                    )}
                  </li>
                ))}
              </ul>
              {history.length > visibleCount && (
                <Button variant="secondary" size="sm" onClick={() => setVisibleCount((n) => n + HISTORY_PAGE)}>
                  Show more
                </Button>
              )}
            </div>
          )}
        </Panel>
      </div>
      {historyState === "ready" && institutionId && (
        <div className="checkin-layout">
          <DayEndPanels
            tenantId={tenantId}
            institutionId={institutionId}
            waitingForApproval={today?.status === "PROVISIONAL" || today?.status === "CHECK_IN_ONLY"}
          />
        </div>
      )}
    </div>
  );
}
