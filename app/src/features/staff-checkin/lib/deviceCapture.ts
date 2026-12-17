/**
 * Browser camera + location helpers for staff self check-in. Kept in one module so pages stay
 * testable (tests mock this file; jsdom has no camera, geolocation or canvas encoding).
 *
 * Same rules on phone and laptop: the live front camera only (no file picker, so no gallery photo),
 * and the browser's own geolocation with its reported accuracy.
 */

export type CaptureFailureKind =
  | "camera-denied"
  | "camera-missing"
  | "camera-busy"
  | "camera-unsupported"
  | "location-denied"
  | "location-unavailable"
  | "location-timeout"
  | "location-unsupported"
  | "insecure-context";

export class CaptureError extends Error {
  readonly kind: CaptureFailureKind;
  constructor(kind: CaptureFailureKind, message: string) {
    super(message);
    this.kind = kind;
    this.name = "CaptureError";
  }
}

export type PositionFix = { latitude: number; longitude: number; accuracyMeters: number; takenAt: number };

export type CapturedFrames = {
  /** The selfie uploaded as the check-in photo (the last frame). */
  photo: Blob;
  /** All frames as base64 (no data: prefix), for the server's basic liveness score. */
  framesBase64: string[];
};

function insecure(): boolean {
  return typeof window !== "undefined" && window.isSecureContext === false;
}

export async function openCamera(): Promise<MediaStream> {
  if (insecure()) {
    throw new CaptureError("insecure-context", "The camera only works on a secure (https) address.");
  }
  if (typeof navigator === "undefined" || !navigator.mediaDevices?.getUserMedia) {
    throw new CaptureError("camera-unsupported", "This browser cannot open the camera.");
  }
  try {
    return await navigator.mediaDevices.getUserMedia({
      video: { facingMode: "user", width: { ideal: 1280 }, height: { ideal: 720 } },
      audio: false,
    });
  } catch (cause) {
    const name = cause instanceof DOMException || cause instanceof Error ? cause.name : "";
    if (name === "NotAllowedError" || name === "SecurityError" || name === "PermissionDeniedError") {
      throw new CaptureError("camera-denied", "Camera permission was blocked.");
    }
    if (name === "NotFoundError" || name === "OverconstrainedError" || name === "DevicesNotFoundError") {
      throw new CaptureError("camera-missing", "No camera was found on this device.");
    }
    if (name === "NotReadableError" || name === "TrackStartError" || name === "AbortError") {
      throw new CaptureError("camera-busy", "The camera is being used by another app.");
    }
    throw new CaptureError("camera-unsupported", "The camera could not be started.");
  }
}

export function stopStream(stream: MediaStream | null | undefined): void {
  stream?.getTracks().forEach((track) => track.stop());
}

export function getPosition(timeoutMs = 20_000): Promise<PositionFix> {
  if (insecure()) {
    return Promise.reject(new CaptureError("insecure-context", "Location only works on a secure (https) address."));
  }
  if (typeof navigator === "undefined" || !navigator.geolocation) {
    return Promise.reject(new CaptureError("location-unsupported", "This browser cannot share your location."));
  }
  return new Promise((resolve, reject) => {
    navigator.geolocation.getCurrentPosition(
      (pos) => resolve({
        latitude: pos.coords.latitude,
        longitude: pos.coords.longitude,
        accuracyMeters: pos.coords.accuracy,
        takenAt: pos.timestamp || Date.now(),
      }),
      (err) => {
        if (err.code === 1) reject(new CaptureError("location-denied", "Location permission was blocked."));
        else if (err.code === 3) reject(new CaptureError("location-timeout", "Finding your location took too long."));
        else reject(new CaptureError("location-unavailable", "Your location is not available right now."));
      },
      // Fresh, high-accuracy fix only: a cached position could be from somewhere else.
      { enableHighAccuracy: true, timeout: timeoutMs, maximumAge: 0 },
    );
  });
}

function canvasToBlob(canvas: HTMLCanvasElement, quality: number): Promise<Blob> {
  return new Promise((resolve, reject) => {
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("Could not read a camera frame."))), "image/jpeg", quality);
  });
}

export function blobToBase64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const result = String(reader.result ?? "");
      resolve(result.slice(result.indexOf(",") + 1));
    };
    reader.onerror = () => reject(reader.error ?? new Error("Could not read a camera frame."));
    reader.readAsDataURL(blob);
  });
}

/**
 * Takes `count` JPEG frames `gapMs` apart from the live video (default 3 frames over ~1.2 s).
 * Frames are scaled to at most 960 px wide so each stays well under the 2 MiB frame limit and the
 * selfie under the 5 MiB upload limit.
 */
export async function captureFrames(video: HTMLVideoElement, count = 3, gapMs = 600): Promise<CapturedFrames> {
  const width = video.videoWidth;
  const height = video.videoHeight;
  if (!width || !height) throw new Error("The camera is not ready yet. Wait a moment and try again.");
  const scale = Math.min(1, 960 / width);
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(width * scale);
  canvas.height = Math.round(height * scale);
  const context = canvas.getContext("2d");
  if (!context) throw new Error("This browser cannot read camera frames.");

  const blobs: Blob[] = [];
  for (let i = 0; i < count; i += 1) {
    if (i > 0) await new Promise((resolve) => window.setTimeout(resolve, gapMs));
    context.drawImage(video, 0, 0, canvas.width, canvas.height);
    blobs.push(await canvasToBlob(canvas, 0.85));
  }
  const framesBase64 = await Promise.all(blobs.map(blobToBase64));
  return { photo: blobs[blobs.length - 1], framesBase64 };
}

/** Informational only; the server never makes a security decision from it. */
export function detectDeviceType(userAgent = typeof navigator === "undefined" ? "" : navigator.userAgent): string {
  if (/android/i.test(userAgent)) return "ANDROID";
  if (/iphone|ipad|ipod/i.test(userAgent)) return "IOS";
  return "WEB";
}
