import { useEffect, useState, type FormEvent } from "react";
import { FileDrop } from "../../../components/common/FileDrop";
import { getApiErrorMessage } from "../../../services/apiHelper";
import {
  Form,
  Button,
  DateField,
  EmptyState,
  Notice,
  SelectField,
  SkeletonText,
  TextAreaField,
} from "../../../design-system/components";
import { selfServiceApi, type LeaveBalanceItem, type StaffLeaveTypeItem } from "../api/selfServiceApi";

/** Inclusive whole-day span between two ISO dates (calendar days, not working days). */
function inclusiveDays(start: string, end: string): number {
  if (!start || !end) return 0;
  const s = new Date(`${start}T00:00:00`).getTime();
  const e = new Date(`${end}T00:00:00`).getTime();
  if (Number.isNaN(s) || Number.isNaN(e)) return 0;
  const days = Math.round((e - s) / 86_400_000) + 1;
  return days > 0 ? days : 0;
}

type Props = {
  tenantId: string;
  onSubmitted: () => void;
};

export default function StaffLeaveApplicationPanel({ tenantId, onSubmitted }: Props) {
  const [types, setTypes] = useState<StaffLeaveTypeItem[]>([]);
  const [balances, setBalances] = useState<LeaveBalanceItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [denied, setDenied] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [submitError, setSubmitError] = useState("");
  const [success, setSuccess] = useState("");
  const [leaveTypeId, setLeaveTypeId] = useState("");
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [unit, setUnit] = useState<"FULL_DAY" | "HALF_DAY">("FULL_DAY");
  const [halfDayPart, setHalfDayPart] = useState<"FIRST_HALF" | "SECOND_HALF">("FIRST_HALF");
  const [reason, setReason] = useState("");
  const [documentFile, setDocumentFile] = useState<File | null>(null);
  const [documentFileId, setDocumentFileId] = useState("");
  const [documentFilename, setDocumentFilename] = useState("");
  const [documentScanStatus, setDocumentScanStatus] = useState("");
  const [documentUploading, setDocumentUploading] = useState(false);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setDenied(false);
    setLoadError("");
    if (!tenantId) {
      setLoadError("Your account is not linked to a tenant. Sign in again or contact your Admin.");
      setLoading(false);
      return () => { active = false; };
    }
    // UX-24: paid-balance warning. Best-effort — a failure here must not block applying for leave.
    selfServiceApi.getLeaveBalances(tenantId)
      .then((items) => { if (active) setBalances(items); })
      .catch(() => { /* no balances shown; the warning simply won't appear */ });
    selfServiceApi.getStaffLeaveTypes(tenantId)
      .then((items) => {
        if (!active) return;
        setTypes(items);
        setLeaveTypeId(items[0]?.leaveTypeId ?? "");
      })
      .catch((error: unknown) => {
        if (!active) return;
        const status = (error as { response?: { status?: number } })?.response?.status;
        setDenied(status === 403);
        setLoadError(status === 403
          ? "Your current account cannot apply for staff leave. Ask your Admin if this access is expected, or contact EDU 360 support."
          : "Leave types could not be loaded. Refresh this section; if the problem continues, contact your Admin or EDU 360 support.");
      })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [tenantId]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitError("");
    setSuccess("");
    if (!leaveTypeId || !startDate || !endDate || !reason.trim()) {
      setSubmitError("Choose a leave type, both dates and a reason. Correct the missing fields and try again, or ask your Admin for help.");
      return;
    }
    if (endDate < startDate) {
      setSubmitError("The end date is before the start date. Correct the dates and try again, or contact your Admin if the dates are correct.");
      return;
    }
    if (unit === "HALF_DAY" && startDate !== endDate) {
      setSubmitError("A half-day request must cover one date. Correct the dates and try again, or contact your Admin for help.");
      return;
    }
    setSubmitting(true);
    let attachedDocumentId = documentFileId;
    let scanStatus = documentScanStatus;
    try {
      if (documentFile && !attachedDocumentId) {
        setDocumentUploading(true);
        const selectedType = types.find((item) => item.leaveTypeId === leaveTypeId);
        if (!selectedType?.institutionId) {
          setSubmitError("The selected leave type is not linked to an institution. Choose another type or contact your Admin.");
          return;
        }
        const uploaded = await selfServiceApi.uploadLeaveDocument(tenantId, selectedType.institutionId, documentFile);
        if (uploaded.status !== "ACTIVE" || !["CLEAN", "PENDING"].includes(uploaded.scanStatus)) {
          setSubmitError("The supporting document did not pass security checks. Choose another PDF, JPG or PNG file, or contact your Admin or EDU 360 support.");
          setDocumentFileId("");
          setDocumentScanStatus(uploaded.scanStatus);
          return;
        }
        attachedDocumentId = uploaded.fileId;
        scanStatus = uploaded.scanStatus;
        setDocumentFileId(uploaded.fileId);
        setDocumentFilename(uploaded.originalFilename);
        setDocumentScanStatus(uploaded.scanStatus);
      }
      await selfServiceApi.submitLeaveRequest(tenantId, {
        leaveTypeId,
        startDate,
        endDate,
        unit,
        ...(unit === "HALF_DAY" ? { halfDayPart } : {}),
        reason: reason.trim(),
        ...(attachedDocumentId ? { documentFileId: attachedDocumentId } : {}),
      });
      setSuccess(scanStatus === "PENDING"
        ? "Your leave request was submitted. The supporting document is attached and awaiting security scanning; the Admin or current approver can download it after the scan is clear. Check Leave Requests for updates or contact your Admin if the status does not change."
        : "Your leave request was submitted to the configured approver. Check Leave Requests for updates; contact your Admin if the status does not change.");
      setReason("");
      setDocumentFile(null);
      onSubmitted();
    } catch (error) {
      const status = (error as { response?: { status?: number } })?.response?.status;
      setSubmitError(status === 403
        ? "Your account is not allowed to submit this leave request. Ask your Admin to review your access, or contact EDU 360 support."
        : getApiErrorMessage(error) || "Your leave request could not be submitted. Check the dates and policy requirements, then try again; contact your Admin or EDU 360 support.");
    } finally {
      setDocumentUploading(false);
      setSubmitting(false);
    }
  }

  // UX-24: warn before submitting when the chosen leave has no paid balance left for the requested days.
  const selectedType = types.find((item) => item.leaveTypeId === leaveTypeId) ?? null;
  const requestedDays = unit === "HALF_DAY" ? 0.5 : inclusiveDays(startDate, endDate);
  const typeBalance = balances.find((item) => item.leaveTypeId === leaveTypeId) ?? null;
  const remainingDays = typeBalance?.remainingDays ?? null;
  let unpaidWarning = "";
  if (selectedType && requestedDays > 0) {
    if (selectedType.isLossOfPay) {
      unpaidWarning = `This leave type is unpaid (loss of pay). The whole request will be without pay.`;
    } else if (selectedType.tracksBalance && remainingDays != null) {
      if (remainingDays <= 0) {
        unpaidWarning = `You have no paid balance left for this leave type, so this request may be unpaid (loss of pay). Your approver's system confirms the exact unpaid days.`;
      } else if (requestedDays > remainingDays) {
        const estimate = Math.round((requestedDays - remainingDays) * 10) / 10;
        unpaidWarning = `You have ${remainingDays} paid day(s) left for this leave type, but this request is about ${requestedDays} day(s). Roughly ${estimate} day(s) may be unpaid (loss of pay). Weekly offs and holidays are not counted here, so your approver's system confirms the exact unpaid days.`;
      }
    }
  }

  return (
    <section className="app-card app-stack">
      <div>
        <h3 className="app-section-title">Apply for leave</h3>
        <p className="app-card__meta">Choose a leave type and dates. Your request follows the institution's existing approval chain.</p>
      </div>
      {loading ? (
        <div role="status" aria-busy="true"><SkeletonText lines={3} /></div>
      ) : denied ? (
        <Notice tone="danger" inline>{loadError}</Notice>
      ) : loadError ? (
        <Notice tone="danger" inline>{loadError}</Notice>
      ) : types.length === 0 ? (
        <EmptyState
          title="No staff leave types are available."
          description="Your Admin needs to configure staff leave types and policies before you can apply. Contact your Admin or EDU 360 support."
        />
      ) : (
        <Form className="app-stack" onSubmit={submit}>
          <SelectField
            id="staff-leave-type"
            label="Leave type"
            value={leaveTypeId}
            onChange={(event) => setLeaveTypeId(event.target.value)}
            options={types.map((item) => ({
              value: item.leaveTypeId,
              // Two types with one name are told apart by their code.
              label: types.filter((other) => other.leaveName === item.leaveName).length > 1 ? `${item.leaveName} (${item.leaveCode})` : item.leaveName,
            }))}
            required
          />
          <div className="app-form-grid">
            <DateField id="staff-leave-start" label="Start date" value={startDate}
              onChange={(event) => setStartDate(event.target.value)} required />
            <DateField id="staff-leave-end" label="End date" min={startDate || undefined} value={endDate}
              onChange={(event) => setEndDate(event.target.value)} required />
          </div>
          <div className="app-form-grid">
            <SelectField id="staff-leave-unit" label="Duration" value={unit}
              onChange={(event) => setUnit(event.target.value as "FULL_DAY" | "HALF_DAY")}
              options={[{ value: "FULL_DAY", label: "Full day(s)" }, { value: "HALF_DAY", label: "Half day" }]} />
            {unit === "HALF_DAY" && (
              <SelectField id="staff-leave-half-day" label="Half-day period" value={halfDayPart}
                onChange={(event) => setHalfDayPart(event.target.value as "FIRST_HALF" | "SECOND_HALF")}
                options={[{ value: "FIRST_HALF", label: "First half" }, { value: "SECOND_HALF", label: "Second half" }]} />
            )}
          </div>
          <TextAreaField id="staff-leave-reason" label="Reason" value={reason}
            onChange={(event) => setReason(event.target.value)} rows={3} required
            maxLength={1000} hint="Do not include sensitive medical details in the reason. Attach evidence here when the leave policy requires it." />
          <FileDrop label="Supporting document (optional)" onFile={(file) => {
            setDocumentFile(file);
            setDocumentFileId("");
            setDocumentFilename("");
            setDocumentScanStatus("");
            setSubmitError("");
          }} accept=".pdf,.jpg,.jpeg,.png" maxBytes={10_485_760}
            helpText="PDF, JPG or PNG. The file is scanned before it can be downloaded by an Admin or approver. Maximum 10 MiB." />
          {documentUploading && <Notice tone="info" inline>The supporting document is being uploaded and scanned. Keep this page open; contact your Admin if the upload does not finish.</Notice>}
          {documentFileId && documentScanStatus === "PENDING" && <Notice tone="info" inline>
            {documentFilename} is attached and awaiting security scanning. The Admin or current approver can download it after the scan is clear.
          </Notice>}
          {documentFileId && documentScanStatus === "CLEAN" && <Notice tone="success" inline>
            {documentFilename} passed the security scan and is ready to be attached to your leave request.
          </Notice>}
          {documentFileId && documentScanStatus !== "PENDING" && documentScanStatus !== "CLEAN" && <Notice tone="danger" inline>
            The supporting document is not available. Choose another file or contact your Admin or EDU 360 support.
          </Notice>}
          {unpaidWarning && <Notice tone="warning" inline>{unpaidWarning}</Notice>}
          {submitError && <Notice tone="danger" inline>{submitError}</Notice>}
          {success && <Notice tone="success" inline>{success}</Notice>}
          <div>
            <Button type="submit" disabled={submitting || documentUploading}>{documentUploading ? "Uploading document…" : submitting ? "Submitting…" : "Submit leave request"}</Button>
          </div>
        </Form>
      )}
    </section>
  );
}
