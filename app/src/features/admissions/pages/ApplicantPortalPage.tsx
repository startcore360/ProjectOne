import { useEffect, useState, type FormEvent } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useConfirm, useFormErrors, useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import {
  Form,
  Panel,
  Button,
  TextField,
  DateField,
  DataTable,
  FileInput,
  Notice,
  PageHeader,
  SelectField,
  PhoneField,
  StatusBadge,
} from "../../../design-system/components";
import { formatDay } from "../../../utils/dateUtils";
import { KpiRow, type DashCard } from "../../dashboard/components/kit";

type Application = {
  id: string;
  institution_id?: string;
  application_number: string;
  status: string;
  verification_status: string;
  fee_status: string;
  admission_fee_status?: string;
  defect_notes?: string;
};
type Seat = {
  id: string;
  status: string;
  quota_code: string;
  offered_at: string;
  admission_fee_status?: string;
};
type Cycle = {
  id: string;
  cycle_name: string;
  start_date: string;
  end_date: string;
  application_fee: number;
  status: string;
  class_name?: string | null;
  program_name?: string | null;
};
const STATUS_TEXT: Record<string, string> = { SUBMITTED: "Submitted", SCRUTINIZED: "Checked", SHORTLISTED: "Shortlisted", ADMITTED: "Admitted", WITHDRAWN: "Withdrawn" };
const CHECK_TEXT: Record<string, [value: string, context: string]> = {
  PENDING: ["Being checked", "We are checking your application"], VERIFIED: ["Verified", "Your application is correct"],
  DEFECTIVE: ["Needs a fix", "See the note below and send it again"], REJECTED: ["Not accepted", "Contact the admission office"],
};
const FEE_TEXT: Record<string, [value: string, context: string]> = {
  PENDING: ["Not confirmed", "Upload your fee receipt below"], CONFIRMED: ["Paid", "Your payment is confirmed"],
  WAIVED: ["Not needed", "Your fee is waived"], FAILED: ["Failed", "Contact the admission office"],
};

/** The applicant's four cards (every role has exactly four, user decision 25 Dec 2026). */
function applicantCards(application: Application | null, seats: Seat[], status: DashCard["status"], onRetry: () => void): DashCard[] {
  const offered = seats.filter((seat) => seat.status === "OFFERED").length;
  const accepted = seats.some((seat) => seat.status === "ACCEPTED");
  const check = application ? CHECK_TEXT[application.verification_status] ?? [application.verification_status, ""] : ["Not started", "Starts after you apply"];
  const fee = application ? FEE_TEXT[application.fee_status] ?? [application.fee_status, ""] : ["Not due yet", "Shown after you apply"];
  const cards: DashCard[] = [
    { key: "application", label: "My application", icon: "file-text", value: application ? STATUS_TEXT[application.status] ?? application.status : "Not started", context: application?.application_number ?? "Fill in the form below" },
    { key: "check", label: "Application check", icon: "check-circle", value: check[0], context: check[1], tone: application?.verification_status === "DEFECTIVE" ? "urgent" : "neutral" },
    { key: "fee", label: "Application fee", icon: "wallet", value: fee[0], context: fee[1], tone: application && ["PENDING", "FAILED"].includes(application.fee_status) ? "warning" : "neutral" },
    { key: "seats", label: "Seat offers", icon: "calendar", value: offered, context: offered > 0 ? "Accept or decline below" : accepted ? "You accepted a seat" : "No offer waiting", tone: offered > 0 ? "warning" : "neutral" },
  ];
  return cards.map((card) => ({ ...card, status, onRetry }));
}

export default function ApplicantPortalPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [cycleId, setCycleId] = useState("");
  const [cycles, setCycles] = useState<Cycle[]>([]);
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [phone, setPhone] = useState("");
  const [dob, setDob] = useState("");
  const [marks, setMarks] = useState("");
  const [category, setCategory] = useState("GENERAL");
  const [application, setApplication] = useState<Application | null>(null);
  const [seats, setSeats] = useState<Seat[]>([]);
  const [files, setFiles] = useState<File[]>([]);
  const [photo, setPhoto] = useState<File | null>(null);
  const [feeReceipt, setFeeReceipt] = useState<File | null>(null);
  const [admissionFeeReceipt, setAdmissionFeeReceipt] = useState<File | null>(null);
  const [loadStatus, setLoadStatus] = useState<DashCard["status"]>("loading");
  const [loadAttempt, setLoadAttempt] = useState(0);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [busy, setBusy] = useState(false);
  const { fieldErrors, setFieldError, clearFieldError, clearAll, handleApiError } = useFormErrors();
  const [cyclesLoading, setCyclesLoading] = useState(false);
  const { confirm, dialog } = useConfirm();
  // The open cycles fill in by themselves as soon as the institution is chosen.
  useEffect(() => {
    if (!tenantId || !institutionId) return;
    let active = true;
    setCycles([]);
    setCycleId("");
    setCyclesLoading(true);
    setError("");
    api
      .get(`/tenants/${tenantId}/admissions/cycles`, { params: { institutionId } })
      .then((r) => { if (active) setCycles((r.data ?? []).filter((x: Cycle) => x.status === "OPEN")); })
      .catch((e) => { if (active) setError(getApiErrorMessage(e)); })
      .finally(() => { if (active) setCyclesLoading(false); });
    return () => { active = false; };
  }, [tenantId, institutionId]);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError("");
    clearAll();
    try {
      const r = await api.post(`/tenants/${tenantId}/admissions/cycles/${cycleId}/applications`, {
        applicantName: name,
        email,
        phone,
        dateOfBirth: dob || null,
        qualifyingMarksPercent: Number(marks),
        category,
      });
      setApplication(r.data);
      setLoadStatus("ready");
      await loadSeats(r.data.id);
      setMessage(
        "Application registered. Upload the required supporting documents and application-fee receipt.",
      );
    } catch (e) {
      handleApiError(e);
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  const upload = async (file: File, type: string) => {
    if (file.size > 5 * 1024 * 1024) throw new Error("Each file must be 5 MB or smaller.");
    const ext = file.name.split(".").pop()?.toLowerCase();
    if (!["pdf", "jpg", "jpeg", "png"].includes(ext ?? ""))
      throw new Error("Only PDF, JPG and PNG files are accepted.");
    if (type === "PHOTO" && !["jpg", "jpeg", "png"].includes(ext ?? ""))
      throw new Error("Applicant photos must be JPG or PNG.");
    const body = new FormData();
    body.append("file", file);
    body.append("documentType", type);
    await api.post(
      `/tenants/${tenantId}/admissions/applications/${application?.id}/documents`,
      body,
      { headers: { "Content-Type": "multipart/form-data" } },
    );
  };
  const uploadAll = async () => {
    if (!application) return;
    setBusy(true);
    setError("");
    try {
      if (photo) await upload(photo, "PHOTO");
      for (const f of files) await upload(f, "SUPPORTING_DOCUMENT");
      if (feeReceipt) await upload(feeReceipt, "APPLICATION_FEE_RECEIPT");
      if (admissionFeeReceipt) await upload(admissionFeeReceipt, "ADMISSION_FEE_RECEIPT");
      setMessage(
        "Documents uploaded. Files are security-scanned before they can be reviewed or used for fee confirmation.",
      );
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  const loadSeats = async (id: string) => {
    try {
      const r = await api.get(`/tenants/${tenantId}/admissions/applications/${id}/seat-allotments`);
      setSeats(r.data);
    } catch (e) {
      setError(getApiErrorMessage(e));
    }
  };
  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    api
      .get(`/tenants/${tenantId}/admissions/applications/mine`)
      .then(async (r) => {
        const latest = r.data?.[0];
        if (!active) return;
        if (!latest) {
          setLoadStatus("ready");
          return;
        }
        setApplication(latest);
        const seatResponse = await api.get(
          `/tenants/${tenantId}/admissions/applications/${latest.id}/seat-allotments`,
        );
        if (!active) return;
        setSeats(seatResponse.data);
        setLoadStatus("ready");
      })
      .catch((e) => {
        if (!active) return;
        setError(getApiErrorMessage(e));
        setLoadStatus("error");
      });
    return () => {
      active = false;
    };
  }, [tenantId, loadAttempt]);
  const retryLoad = () => {
    setError("");
    setLoadStatus("loading");
    setLoadAttempt((attempt) => attempt + 1);
  };
  const refresh = async () => {
    if (!application) return;
    setBusy(true);
    try {
      const r = await api.get(`/tenants/${tenantId}/admissions/applications/${application.id}`);
      setApplication(r.data);
      await loadSeats(application.id);
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  const decideSeat = async (id: string, decision: string) => {
    if (decision === "DECLINED" && !(await confirm({
      title: "Decline this seat?",
      message: "The seat offer is given up and cannot be taken back.",
      confirmLabel: "Yes, decline the seat",
    }))) return;
    setBusy(true);
    setError("");
    try {
      await api.post(`/tenants/${tenantId}/admissions/seat-allotments/${id}/decision`, {
        decision,
      });
      await refresh();
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  const resubmit = async () => {
    if (!application) return;
    setBusy(true);
    try {
      const r = await api.post(
        `/tenants/${tenantId}/admissions/applications/${application.id}/corrections/resubmit`,
      );
      setApplication(r.data);
      setMessage("Corrected application resubmitted.");
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  // A school admits by class and calls its quota seats reserved seats.
  const isSchool =
    institutions.find((i) => i.institutionId === (application?.institution_id ?? institutionId))
      ?.institutionType === "SCHOOL";
  return (
    <div className="app-page dash">
      <PageHeader
        title="Applicant portal"
        description="Apply for admission online. Fill in your application, upload the required documents, and check the progress of your verification and fee payment here."
      />
      {dialog}
      {error && <Notice tone="danger">{error}</Notice>}
      {message && <Notice tone="success">{message}</Notice>}
      <KpiRow cards={applicantCards(application, seats, loadStatus, retryLoad)} />
      {!application ? (
        <Panel title="Application registration" description="Keep ready: your photo (JPG or PNG), your supporting documents and your application fee receipt. You upload them after registering.">
          <Form onSubmit={submit} className="app-form-grid">
            <SelectField
              autoSingle
              id="applicant-institution"
              label="Institution"
              required
              value={institutionId}
              onChange={(e) => {
                setInstitutionId(e.target.value);
                setCycleId("");
                setCycles([]);
              }}
            >
              <option value="">Select an institution</option>
              {institutions.map((inst) => (
                <option key={inst.institutionId} value={inst.institutionId}>
                  {inst.institutionName} ({inst.institutionCode})
                </option>
              ))}
            </SelectField>
            <div className="app-form">
              <SelectField
                id="applicant-admission-cycle"
                label="Admission cycle"
                value={cycleId}
                onChange={(e) => setCycleId(e.target.value)}
                required
                hint={institutionId && !cyclesLoading && cycles.length === 0 ? "No admission is open at this institution now." : undefined}
              >
                <option value="">{cyclesLoading ? "Loading…" : "Select an open admission cycle"}</option>
                {cycles.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.cycle_name}
                    {c.class_name
                      ? ` · Class: ${c.class_name}`
                      : c.program_name
                        ? ` · ${c.program_name}`
                        : ""}{" "}
                    · {formatDay(c.start_date)} to {formatDay(c.end_date)} · Fee ₹{Number(c.application_fee).toLocaleString("en-IN")}
                  </option>
                ))}
              </SelectField>
            </div>
            <TextField
              id="applicant-name"
              label="Full name"
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              fieldName="name"
              error={fieldErrors.name}
              setFieldError={setFieldError}
              clearFieldError={clearFieldError}
            />
            <TextField
              id="applicant-email"
              label="Email"
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              fieldName="email"
              error={fieldErrors.email}
              setFieldError={setFieldError}
              clearFieldError={clearFieldError}
            />
            <PhoneField
              id="applicant-phone"
              label="Mobile number"
              required
              value={phone}
              onChange={(e) => {
                setPhone(e.target.value);
                clearFieldError("phone");
              }}
              fieldName="phone"
              error={fieldErrors.phone}
              setFieldError={setFieldError}
              clearFieldError={clearFieldError}
            />
            <DateField
              id="applicant-dob"
              label="Date of birth"
              value={dob}
              onChange={(e) => setDob(e.target.value)}
            />
            <TextField
              id="applicant-marks"
              label="Qualifying marks (%)"
              type="number"
              required
              min={0}
              max={100}
              value={marks}
              onChange={(e) => setMarks(e.target.value)}
            />
            <SelectField
              id="applicant-category"
              label={isSchool ? "Reserved seat category" : "Quota category"}
              value={category}
              onChange={(e) => setCategory(e.target.value)}
            >
              <option value="GENERAL">General</option>
              <option value="MERIT">Merit</option>
              <option value="SPORTS">Sports</option>
              <option value="MANAGEMENT">Management</option>
            </SelectField>
            <Button
              type="submit"
              busy={busy}
              disabled={
                !tenantId || !institutionId || !cycleId || !name || !email || !phone || !marks
              }
            >
              Register application
            </Button>
          </Form>
        </Panel>
      ) : (
        <>
          <Panel title="Application status">
            <p>
              <strong>{application.application_number}</strong> ·{" "}
              <StatusBadge status={application.status} />
            </p>
            <p>
              Verification: <StatusBadge status={application.verification_status} /> · Application
              fee: <StatusBadge status={application.fee_status} /> · Admission fee:{" "}
              <StatusBadge status={application.admission_fee_status ?? "PENDING"} />
            </p>
            {application.defect_notes && <Notice tone="warning">{application.defect_notes}</Notice>}
            <div className="app-inline-actions">
              <Button variant="secondary" onClick={() => void refresh()} busy={busy}>
                Refresh status
              </Button>
              {application.verification_status === "DEFECTIVE" && (
                <Button onClick={() => void resubmit()} busy={busy}>
                  Resubmit corrections
                </Button>
              )}
            </div>
          </Panel>
          <Panel title="Seat offers">
            <DataTable
              headers={["Seat", "Status", "Admission fee", "Actions"]}
              pagination={false}
              empty={seats.length === 0}
              emptyMessage="No seat offer is available yet."
            >
              {seats.map((seat) => (
                <tr key={seat.id}>
                  <td>
                    <strong>
                      {seat.quota_code.charAt(0) + seat.quota_code.slice(1).toLowerCase()} {isSchool ? "reserved seat" : "quota"}
                    </strong>
                  </td>
                  <td>
                    <StatusBadge status={seat.status} />
                  </td>
                  <td>
                    {seat.admission_fee_status ? (
                      <StatusBadge status={seat.admission_fee_status} />
                    ) : (
                      "Pending"
                    )}
                  </td>
                  <td>
                    {seat.status === "OFFERED" && (
                      <div className="app-inline-actions">
                        <Button
                          size="sm"
                          onClick={() => void decideSeat(seat.id, "ACCEPTED")}
                          busy={busy}
                        >
                          Accept seat
                        </Button>
                        <Button
                          size="sm"
                          variant="secondary"
                          onClick={() => void decideSeat(seat.id, "DECLINED")}
                          busy={busy}
                        >
                          Decline
                        </Button>
                      </div>
                    )}
                  </td>
                </tr>
              ))}
            </DataTable>
          </Panel>
          <Panel title="Supporting documents">
            <p>
              PDF, JPG or PNG only. Maximum 5 MB per file. Files are virus-scanned before review.
            </p>
            <div className="app-form">
              <FileInput
                id="applicant-photo"
                label="Applicant photo (JPG or PNG)"
                accept=".jpg,.jpeg,.png"
                maxSizeBytes={5 * 1024 * 1024}
                onChange={(f) => setPhoto(f[0] ?? null)}
              />
              <FileInput
                id="applicant-documents"
                label="Supporting documents"
                accept=".pdf,.jpg,.jpeg,.png"
                multiple
                maxSizeBytes={5 * 1024 * 1024}
                onChange={setFiles}
              />
              <FileInput
                id="applicant-fee-receipt"
                label="Application fee receipt"
                accept=".pdf,.jpg,.jpeg,.png"
                maxSizeBytes={5 * 1024 * 1024}
                onChange={(f) => setFeeReceipt(f[0] ?? null)}
              />
              {seats.some((seat) => seat.status === "ACCEPTED") && (
                <FileInput
                  id="admission-fee-receipt"
                  label="Admission fee receipt (after accepting a seat)"
                  accept=".pdf,.jpg,.jpeg,.png"
                  maxSizeBytes={5 * 1024 * 1024}
                  onChange={(f) => setAdmissionFeeReceipt(f[0] ?? null)}
                />
              )}
            </div>
            <Button
              onClick={() => void uploadAll()}
              busy={busy}
              disabled={!photo && !files.length && !feeReceipt && !admissionFeeReceipt}
            >
              Upload documents
            </Button>
          </Panel>
        </>
      )}
    </div>
  );
}
