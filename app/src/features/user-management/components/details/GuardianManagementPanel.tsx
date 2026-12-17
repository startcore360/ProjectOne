import { useCallback, useEffect, useState } from "react";
import {
  Badge,
  Button,
  CheckboxField,
  DataTable,
  ErrorState,
  FormModal,
  Panel,
  PhoneField,
  RadioGroup,
  SelectField,
  SkeletonTable,
  StatusBadge,
  TextAreaField,
  TextField,
  validatePhoneNumber,
  validateRequired,
} from "../../../../design-system/components";
import { useFeedback, useFormErrors } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  guardianService,
  type GuardianLinkItem,
} from "../../api/guardianService";
import { humanizeCode, relationshipLabel } from "../../labels";
import "../../userManagement.css";

export interface GuardianManagementPanelProps {
  tenantId?: string;
  studentId: string;
  institutionId?: string;
}

export function GuardianManagementPanel({
  tenantId,
  studentId,
  institutionId,
}: GuardianManagementPanelProps) {
  const currentTenantId = tenantId ?? "";
  const notify = useFeedback();
  const [links, setLinks] = useState<GuardianLinkItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");

  // Link modal state
  const [showLinkModal, setShowLinkModal] = useState(false);
  const [fullName, setFullName] = useState("");
  const [mobile, setMobile] = useState("+91");
  const [email, setEmail] = useState("");
  const [relationship, setRelationship] = useState("FATHER");
  const [isPrimary, setIsPrimary] = useState(true);
  const [linkError, setLinkError] = useState<string | null>(null);
  const { fieldErrors, setFieldErrors, setFieldError, clearFieldError, clearAll, handleApiError } = useFormErrors();

  // Change request modal state
  const [changeModalItem, setChangeModalItem] = useState<GuardianLinkItem | null>(null);
  const [changeReason, setChangeReason] = useState("");
  const [changeError, setChangeError] = useState<string | null>(null);
  const [changeReasonError, setChangeReasonError] = useState<string | null>(null);

  // Decision review modal state
  const [decideModalItem, setDecideModalItem] = useState<GuardianLinkItem | null>(null);
  const [decisionApproved, setDecisionApproved] = useState(true);
  const [decideError, setDecideError] = useState<string | null>(null);

  const fetchLinks = useCallback(async () => {
    if (!currentTenantId || !studentId) {
      setLoadError("We could not tell which school and student to load. Reload the page and try again.");
      setLoading(false);
      return;
    }
    setLoading(true);
    setLoadError("");
    try {
      const data = await guardianService.listGuardianLinks(currentTenantId, studentId);
      setLinks(data || []);
    } catch (err) {
      setLoadError(getApiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [currentTenantId, studentId]);

  useEffect(() => {
    void fetchLinks();
  }, [fetchLinks]);

  const resetLinkForm = () => {
    setFullName("");
    setMobile("+91");
    setEmail("");
    setRelationship("FATHER");
    setIsPrimary(true);
    setLinkError(null);
    clearAll();
  };

  const closeLinkModal = () => {
    setShowLinkModal(false);
    resetLinkForm();
  };

  const closeChangeModal = () => {
    setChangeModalItem(null);
    setChangeReason("");
    setChangeError(null);
    setChangeReasonError(null);
  };

  const closeDecideModal = () => {
    setDecideModalItem(null);
    setDecisionApproved(true);
    setDecideError(null);
  };

  const handleLinkSubmit = async () => {
    if (!currentTenantId) return;
    clearAll();
    setLinkError(null);
    const problems: Record<string, string> = {};
    const nameProblem = validateRequired(fullName, "Full name");
    if (nameProblem) problems.fullName = nameProblem;
    const mobileProblem = validatePhoneNumber(mobile, true);
    if (mobileProblem) problems.mobile = mobileProblem;
    if (email.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())) problems.email = "Enter a valid email address.";
    if (Object.keys(problems).length > 0) {
      setFieldErrors(problems);
      return;
    }
    try {
      await guardianService.linkGuardian(
        currentTenantId,
        studentId,
        {
          fullName: fullName.trim(),
          mobile: mobile.trim(),
          email: email.trim() || undefined,
          relationship,
          isPrimary,
        },
        institutionId
      );
      notify.success("Guardian linked.");
      closeLinkModal();
      void fetchLinks();
    } catch (err: unknown) {
      handleApiError(err);
      setLinkError(notify.formError(err));
    }
  };

  const handleRequestChangeSubmit = async () => {
    if (!currentTenantId || !changeModalItem) return;
    setChangeError(null);
    if (!changeReason.trim()) {
      setChangeReasonError("Enter a reason for the change request.");
      return;
    }
    setChangeReasonError(null);
    try {
      await guardianService.requestGuardianChange(
        currentTenantId,
        changeModalItem.studentGuardianLinkId,
        { reason: changeReason.trim() },
        institutionId
      );
      notify.success("Change request sent to the Principal for review.");
      closeChangeModal();
      void fetchLinks();
    } catch (err: unknown) {
      setChangeError(getApiErrorMessage(err));
    }
  };

  const handleDecideSubmit = async () => {
    if (!currentTenantId || !decideModalItem) return;
    setDecideError(null);
    try {
      await guardianService.decideGuardianChange(
        currentTenantId,
        decideModalItem.studentGuardianLinkId,
        { approved: decisionApproved },
        institutionId
      );
      notify.success(
        decisionApproved
          ? "Change approved. The previous guardian can no longer sign in for this student."
          : "Change request rejected. The existing link stays as it is."
      );
      closeDecideModal();
      void fetchLinks();
    } catch (err: unknown) {
      setDecideError(getApiErrorMessage(err));
    }
  };

  const linkLimitReached = links.length >= 3;

  return (
    <Panel
      title="Guardians"
      description="Link parents or guardians to this student (up to 3, and exactly one main guardian). Changes need a reason and Principal approval."
      action={
        <Button
          onClick={() => setShowLinkModal(true)}
          disabled={!currentTenantId || linkLimitReached}
          title={linkLimitReached ? "A student can have at most 3 guardians." : undefined}
        >
          Link a guardian
        </Button>
      }
    >
      <div className="um-panel-body">
        {linkLimitReached && <p className="um-meta">This student already has 3 guardians, the most allowed.</p>}

        {!currentTenantId ? (
          <ErrorState title="Guardians unavailable" message="We could not tell which school you are in, so guardians cannot be loaded or changed. Sign in again." />
        ) : loadError ? (
          <ErrorState title="Could not load guardians" message={loadError} action={<Button variant="secondary" onClick={() => void fetchLinks()}>Try again</Button>} />
        ) : loading ? (
          <div role="status" aria-busy="true" aria-label="Loading guardians">
            <SkeletonTable columns={5} rows={3} />
          </div>
        ) : (
          <DataTable
            headers={["Guardian", "Relationship", "Main guardian", "Status", "Actions"]}
            empty={links.length === 0}
            emptyMessage="No guardians linked yet. Use Link a guardian to add one."
          >
            {links.map((link) => (
              <tr key={link.studentGuardianLinkId}>
                <td><strong>{link.guardianName}</strong></td>
                <td>{relationshipLabel(link.relationship)}</td>
                <td>{link.isPrimary ? <Badge tone="success">Main</Badge> : <span className="um-meta">No</span>}</td>
                <td>
                  {link.changeApprovalRequestId ? (
                    <Badge tone="warning">Change pending</Badge>
                  ) : (
                    <StatusBadge status={link.status} label={humanizeCode(link.status)} />
                  )}
                </td>
                <td>
                  {link.changeApprovalRequestId ? (
                    <Button variant="secondary" size="sm" onClick={() => setDecideModalItem(link)}>
                      Review change
                    </Button>
                  ) : (
                    link.status === "ACTIVE" && (
                      <Button variant="secondary" size="sm" onClick={() => setChangeModalItem(link)}>
                        Request change
                      </Button>
                    )
                  )}
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </div>

      <FormModal
        isOpen={showLinkModal}
        onClose={closeLinkModal}
        kicker="Guardian link"
        title="Link a parent or guardian"
        description="Connect a parent or guardian to this student. One guardian must be the main guardian."
        submitLabel="Link guardian"
        onSubmit={handleLinkSubmit}
        error={linkError}
      >
        <TextField
          id="guardian-fullname"
          label="Full name"
          required
          value={fullName}
          onChange={(e) => setFullName(e.target.value)}
          placeholder="e.g. Ramesh Sharma"
          error={fieldErrors.fullName}
          fieldName="fullName"
          setFieldError={setFieldError}
          clearFieldError={clearFieldError}
        />
        <PhoneField
          id="guardian-mobile"
          label="Mobile number"
          required
          value={mobile}
          onChange={(e) => {
            setMobile(e.target.value);
            clearFieldError("mobile");
          }}
          fieldName="mobile"
          error={fieldErrors.mobile}
          setFieldError={setFieldError}
          clearFieldError={clearFieldError}
        />
        <TextField
          id="guardian-email"
          label="Email address (optional)"
          type="email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          placeholder="ramesh.sharma@example.com"
          error={fieldErrors.email}
          fieldName="email"
          setFieldError={setFieldError}
          clearFieldError={clearFieldError}
        />
        <SelectField
          id="guardian-link-relationship"
          label="Relationship"
          required
          value={relationship}
          onChange={(e) => setRelationship(e.target.value)}
          options={[
            { value: "FATHER", label: "Father" },
            { value: "MOTHER", label: "Mother" },
            { value: "LEGAL_GUARDIAN", label: "Legal guardian" },
            { value: "OTHER", label: "Other" },
          ]}
        />
        <CheckboxField
          id="guardian-link-primary"
          label="Make this the main guardian"
          checked={isPrimary}
          onChange={(e) => setIsPrimary(e.target.checked)}
        />
      </FormModal>

      <FormModal
        isOpen={!!changeModalItem}
        onClose={closeChangeModal}
        kicker="Guardian change request"
        title="Request a change or block"
        description="Ask for this guardian link to be changed or blocked. A second person reviews the request."
        submitLabel="Send to Principal"
        onSubmit={handleRequestChangeSubmit}
        error={changeError}
      >
        <p className="um-meta">
          Requesting a change for: <strong>{changeModalItem?.guardianName}</strong> ({relationshipLabel(changeModalItem?.relationship ?? "")})
        </p>
        <TextAreaField
          id="change-reason-input"
          label="Reason for the change or block"
          required
          rows={3}
          value={changeReason}
          onChange={(e) => { setChangeReason(e.target.value); setChangeReasonError(null); }}
          placeholder="e.g. Court order on custody, the family moved, or the parent asked for it"
          error={changeReasonError ?? undefined}
        />
      </FormModal>

      <FormModal
        isOpen={!!decideModalItem}
        onClose={closeDecideModal}
        kicker="Guardian change review"
        title="Review a guardian change"
        description="Approve or reject the requested change to this guardian link."
        submitLabel={decisionApproved ? "Approve and block" : "Reject request"}
        submitTone={decisionApproved ? "primary" : "danger"}
        onSubmit={handleDecideSubmit}
        error={decideError}
      >
        <p className="um-meta">
          Reviewing the pending change request for: <strong>{decideModalItem?.guardianName}</strong>
        </p>
        <RadioGroup
          name="guardian-decision"
          label="Principal's decision"
          value={decisionApproved ? "approve" : "reject"}
          onChange={(value) => setDecisionApproved(value === "approve")}
          options={[
            { value: "approve", label: "Approve and block the previous guardian's access" },
            { value: "reject", label: "Reject the request" },
          ]}
        />
      </FormModal>
    </Panel>
  );
}

export default GuardianManagementPanel;
