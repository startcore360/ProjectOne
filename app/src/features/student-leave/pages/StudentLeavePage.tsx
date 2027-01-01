import { useCallback, useEffect, useState } from "react";
import {
  Button,
  DataTable,
  DateField,
  EmptyState,
  ErrorState,
  FormModal,
  Notice,
  PageHeader,
  PermissionDeniedState,
  RadioGroup,
  SelectField,
  SkeletonTable,
  StatusBadge,
  TextAreaField,
  useReasonDialog,
} from "../../../design-system/components";
import { useFeedback } from "../../../hooks";
import {
  getApiErrorMessage,
  getApiFieldErrors,
  getPermissionDenialDetails,
  type PermissionDenialDetails,
} from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { formatDay, getLocalDateString } from "../../../utils/dateUtils";
import {
  studentLeaveService,
  type LeaveApplicant,
  type LeaveUnit,
  type StudentLeave,
} from "../api/studentLeaveService";

const WHO_DECIDES: Record<LeaveApplicant["institutionType"], string> = {
  COLLEGE: "Up to 2 days: your mentor decides. 3–7 days: the HOD. Longer: the Principal.",
  SCHOOL: "Up to 3 days: the class teacher decides. Longer: the class teacher first, then the Principal.",
};

function dateRange(leave: StudentLeave): string {
  return leave.fromDate === leave.toDate
    ? formatDay(leave.fromDate)
    : `${formatDay(leave.fromDate)} to ${formatDay(leave.toDate)}`;
}

function duration(leave: StudentLeave): string {
  if (leave.unit === "HALF_DAY") return "Half day";
  return leave.days === 1 ? "1 day" : `${leave.days} days`;
}

type ApplyProps = {
  tenantId: string;
  applicants: LeaveApplicant[];
  isParent: boolean;
  onClose: () => void;
  onSubmitted: () => void;
};

function ApplyLeaveDialog({ tenantId, applicants, isParent, onClose, onSubmitted }: ApplyProps) {
  const [enrollmentId, setEnrollmentId] = useState(applicants[0].enrollmentId);
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [unit, setUnit] = useState<LeaveUnit>("FULL_DAY");
  const [reason, setReason] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [serverError, setServerError] = useState("");

  const today = getLocalDateString();
  const applicant = applicants.find((item) => item.enrollmentId === enrollmentId) ?? applicants[0];
  const oneDay = Boolean(fromDate) && fromDate === toDate;

  const clearError = (field: string) => setErrors((current) => ({ ...current, [field]: "" }));

  function validate(): Record<string, string> {
    const found: Record<string, string> = {};
    if (!fromDate) found.fromDate = "Choose the first day of leave.";
    else if (fromDate < today) found.fromDate = "Leave cannot start before today.";
    if (!toDate) found.toDate = "Choose the last day of leave.";
    else if (fromDate && toDate < fromDate) found.toDate = "The last day cannot be before the first day.";
    const length = reason.trim().length;
    if (length < 5 || length > 500) found.reason = "Write a reason of 5 to 500 characters.";
    return found;
  }

  async function submit() {
    setServerError("");
    const found = validate();
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    try {
      await studentLeaveService.apply(tenantId, {
        enrollmentId: applicant.enrollmentId,
        fromDate,
        toDate,
        unit: oneDay ? unit : "FULL_DAY",
        reason: reason.trim(),
      });
      onSubmitted();
    } catch (error) {
      setErrors(getApiFieldErrors(error));
      setServerError(getApiErrorMessage(error));
    }
  }

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title="Apply for leave"
      description={isParent ? "Send a leave request for your child for approval." : "Send your leave request for approval."}
      submitLabel="Send request"
      onSubmit={submit}
      error={serverError}
    >
      <SelectField
        id="leave-applicant"
        label="Child"
        autoSingle
        value={enrollmentId}
        onChange={(event) => setEnrollmentId(event.target.value)}
        options={applicants.map((item) => ({
          value: item.enrollmentId,
          label: `${item.studentName} · ${item.sectionLabel}`,
        }))}
      />
      <Notice tone="info" inline>{WHO_DECIDES[applicant.institutionType]}</Notice>
      <div className="app-form-grid">
        <DateField
          id="leave-from"
          label="From date"
          required
          min={today}
          value={fromDate}
          error={errors.fromDate}
          onChange={(event) => {
            setFromDate(event.target.value);
            clearError("fromDate");
          }}
        />
        <DateField
          id="leave-to"
          label="To date"
          required
          min={fromDate || today}
          value={toDate}
          error={errors.toDate}
          onChange={(event) => {
            setToDate(event.target.value);
            clearError("toDate");
          }}
        />
      </div>
      {oneDay && (
        <RadioGroup
          name="leave-unit"
          label="Length"
          orientation="horizontal"
          value={unit}
          onChange={(value) => setUnit(value as LeaveUnit)}
          options={[
            { value: "FULL_DAY", label: "Full day" },
            { value: "HALF_DAY", label: "Half day" },
          ]}
        />
      )}
      <TextAreaField
        id="leave-reason"
        label="Reason"
        required
        minLength={5}
        maxLength={500}
        value={reason}
        error={errors.reason}
        onChange={(event) => {
          setReason(event.target.value);
          clearError("reason");
        }}
      />
    </FormModal>
  );
}

export default function StudentLeavePage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const userType = useAppSelector((s) => s.auth.user?.userType);
  const isParent = userType === "GUARDIAN";
  const toast = useFeedback();
  const [applicants, setApplicants] = useState<LeaveApplicant[]>([]);
  const [leaves, setLeaves] = useState<StudentLeave[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [denied, setDenied] = useState<PermissionDenialDetails | null>(null);
  const [cancelError, setCancelError] = useState("");
  const [cancelling, setCancelling] = useState("");
  const [applying, setApplying] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const { ask, dialog } = useReasonDialog();

  useEffect(() => {
    if (!tenantId) return undefined;
    let active = true;
    Promise.all([studentLeaveService.applicants(tenantId), studentLeaveService.mine(tenantId)])
      .then(([people, requests]) => {
        if (!active) return;
        // School students may not apply for themselves; their parent applies.
        setApplicants(userType === "STUDENT" ? people.filter((p) => p.institutionType === "COLLEGE") : people);
        setLeaves(requests);
        setLoadError("");
        setDenied(null);
      })
      .catch((error: unknown) => {
        if (!active) return;
        const denial = getPermissionDenialDetails(error);
        setDenied(denial);
        setLoadError(denial ? "" : getApiErrorMessage(error));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId, userType, reloadKey]);

  const reload = useCallback(() => setReloadKey((key) => key + 1), []);

  async function cancel(leave: StudentLeave) {
    if (!tenantId) return;
    const why = await ask({
      title: "Cancel this leave request",
      description: `The request for ${dateRange(leave)} will be withdrawn and nobody will decide on it.`,
      label: "Reason for cancelling",
      confirmLabel: "Cancel request",
      confirmTone: "danger",
    });
    if (!why) return;
    setCancelError("");
    setCancelling(leave.leaveRequestId);
    try {
      await studentLeaveService.cancel(tenantId, leave.leaveRequestId, why);
      toast.success("The leave request was cancelled.");
    } catch (error) {
      setCancelError(getApiErrorMessage(error));
    } finally {
      setCancelling("");
      // Reload either way: a failed cancel often means the request was decided in the meantime.
      reload();
    }
  }

  const showStudent = applicants.length > 1;
  const headers = [...(showStudent ? ["Child"] : []), "Dates", "Length", "Reason", "Status", "Remark", "Actions"];
  const canApply = applicants.length > 0;

  return (
    <div className="app-page">
      <PageHeader
        title="Leave requests"
        description={isParent ? "Apply for your child's leave and follow the decision." : "Apply for leave and follow the decision."}
        actions={
          !loading && !loadError && !denied && canApply ? (
            <Button onClick={() => setApplying(true)}>Apply for leave</Button>
          ) : undefined
        }
      />
      <Notice tone="info">
        Approved leave is shown on the attendance register but still counts as absent for the attendance percentage.
      </Notice>
      {cancelError && <Notice tone="danger">{cancelError}</Notice>}
      {loading ? (
        <SkeletonTable />
      ) : denied ? (
        <PermissionDeniedState details={denied} />
      ) : loadError ? (
        <ErrorState
          title="Leave requests could not be loaded"
          message={loadError}
          action={
            <Button
              variant="secondary"
              onClick={() => {
                setLoading(true);
                setLoadError("");
                reload();
              }}
            >
              Try again
            </Button>
          }
        />
      ) : !canApply && leaves.length === 0 ? (
        <EmptyState
          icon="calendar"
          title="Leave cannot be applied from this account"
          description={
            isParent
              ? "No active enrolment was found for your child. Contact the school or college if this looks wrong."
              : "Only college students with an active enrolment can apply. School students ask a parent to apply."
          }
        />
      ) : leaves.length === 0 ? (
        <EmptyState
          icon="calendar"
          title="No leave requests yet"
          description="Requests you send appear here with their status."
        />
      ) : (
        <DataTable headers={headers} ariaLabel="Leave requests">
          {leaves.map((leave) => (
            <tr key={leave.leaveRequestId}>
              {showStudent && <td>{leave.studentName}</td>}
              <td>{dateRange(leave)}</td>
              <td>{duration(leave)}</td>
              <td>{leave.reason}</td>
              <td>
                <StatusBadge status={leave.status} />
                {leave.status === "PENDING" && leave.currentStepLabel && (
                  <p className="app-card__meta">{leave.currentStepLabel}</p>
                )}
              </td>
              <td>{leave.decisionRemark || "—"}</td>
              <td>
                {leave.status === "PENDING" ? (
                  <Button
                    variant="secondary"
                    size="sm"
                    busy={cancelling === leave.leaveRequestId}
                    onClick={() => void cancel(leave)}
                  >
                    Cancel request
                  </Button>
                ) : (
                  "—"
                )}
              </td>
            </tr>
          ))}
        </DataTable>
      )}
      {applying && tenantId && canApply && (
        <ApplyLeaveDialog
          tenantId={tenantId}
          applicants={applicants}
          isParent={isParent}
          onClose={() => setApplying(false)}
          onSubmitted={() => {
            setApplying(false);
            toast.success("Your leave request was sent for approval.");
            reload();
          }}
        />
      )}
      {dialog}
    </div>
  );
}
