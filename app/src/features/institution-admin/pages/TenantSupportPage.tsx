import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import {
  Form,
  Button,
  DataTable,
  EmptyState,
  Panel,
  SelectField,
  TextAreaField,
  TextField,
  toast,
  PageHeader,
  ErrorState,
} from "../../../design-system/components";
import { useSupportSession } from "../../support/useSupportSession";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { supportService } from "../api/supportService";
import { formatDateTime } from "../lib/formatDate";

type Ticket = {
  supportTicketId: string;
  ticketNumber: string;
  subject: string;
  description: string;
  priority: string;
  status: string;
  createdAt: string;
};
const TICKET_STATUS_LABEL: Record<string, string> = {
  NEW: "New",
  TRIAGED: "Reviewed",
  ASSIGNED: "Being worked on",
  ESCALATED: "Escalated",
  RESOLVED: "Resolved",
  CLOSED: "Closed",
};

type Grant = {
  supportAccessGrantId: string;
  ticketId: string;
  grantedAt: string;
  expiresAt: string;
  withdrawnAt?: string | null;
  institutionId?: string | null;
};

export default function TenantSupportPage() {
  const { isSupportSession, tenantId: supportTenantId } = useSupportSession();
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? supportTenantId;
  const [tickets, setTickets] = useState<Ticket[]>([]);
  const [grants, setGrants] = useState<Grant[]>([]);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [subject, setSubject] = useState("");
  const [description, setDescription] = useState("");
  const [priority, setPriority] = useState("MEDIUM");
  const [ticketId, setTicketId] = useState("");
  const [durationHours, setDurationHours] = useState("24");
  const [institutionId, setInstitutionId] = useState("");
  // Giving the support team access is a separate permission; most roles may only raise a ticket (BC-6).
  const { can, permissions } = useTenantAccess();
  const canGrant = can("SUPPORT_ACCESS_GRANT");
  // The server lists grants only for a role that covers the whole organisation.
  const canListGrants = canGrant && permissions?.scopeType === "TENANT";
  const { institutions } = useInstitutions(tenantId, { enabled: canGrant });

  // FE-SUPPORT-001/002: a new tenant starts with nothing selected and no old tickets or grants.
  const tenantRef = useRef(tenantId);
  useEffect(() => {
    tenantRef.current = tenantId;
    setTicketId("");
    setInstitutionId("");
    setTickets([]);
    setGrants([]);
  }, [tenantId]);

  const load = useCallback(async () => {
    if (isSupportSession || !tenantId) {
      setLoading(false);
      return;
    }
    const requestedTenant = tenantId;
    setLoading(true);
    try {
      const [ticketResponse, grantResponse] = await Promise.all([
        supportService.listTickets<Ticket>(tenantId),
        canListGrants ? supportService.listGrants<Grant>(tenantId) : null,
      ]);
      if (tenantRef.current !== requestedTenant) return;
      setTickets(ticketResponse.data);
      setGrants(grantResponse?.data ?? []);
      setTicketId((current) => current || ticketResponse.data[0]?.supportTicketId || "");
    } catch (err) {
      toast.error("Could not load support data", getApiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [tenantId, isSupportSession, canListGrants]);

  useEffect(() => {
    void load();
  }, [load]);

  const raiseTicket = async (event: FormEvent) => {
    event.preventDefault();
    if (!subject.trim() || !description.trim()) {
      toast.error("Validation error", "Subject and description are required.");
      return;
    }
    setSubmitting(true);
    try {
      const response = await supportService.raiseTicket<Ticket>(tenantId, {
        subject: subject.trim(),
        description: description.trim(),
        priority,
      });
      setSubject("");
      setDescription("");
      toast.success(
        "Support ticket submitted",
        `Support ticket ${response.data.ticketNumber} was submitted.`,
      );
      await load();
    } catch (err) {
      toast.error("Could not submit ticket", getApiErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  const grantAccess = async (event: FormEvent) => {
    event.preventDefault();
    const hours = Number(durationHours);
    if (!ticketId || !Number.isInteger(hours) || hours < 1 || hours > 24) {
      toast.error(
        "Validation error",
        "Choose one of your tickets and a duration from 1 to 24 hours.",
      );
      return;
    }
    setSubmitting(true);
    try {
      await supportService.grantAccess(tenantId, {
        ticketId,
        durationHours: hours,
        ...(institutionId.trim() ? { institutionId: institutionId.trim() } : {}),
      });
      setInstitutionId("");
      toast.success(
        "Support access granted",
        `Read-only support access was granted for ${hours} hour(s).`,
      );
      await load();
    } catch (err) {
      toast.error("Could not grant support access", getApiErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  const withdraw = async (grantId: string) => {
    setSubmitting(true);
    try {
      await supportService.withdrawGrant(tenantId, grantId);
      toast.success("Support access withdrawn", "Support access was withdrawn immediately.");
      await load();
    } catch (err) {
      toast.error("Could not withdraw support access", getApiErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  if (isSupportSession) {
    return (
      <div className="app-page">
        <PageHeader
          title="Support session"
          description="You are in a temporary support session. It is linked to a support ticket and is view only, so nothing can be changed."
        />
        <Panel title="Read-only access is active">
          <p>
            Data-changing controls, ticket creation, grant management and withdrawal are unavailable
            in a support session.
          </p>
          <p>
            Use the tenant navigation to open only the read operations explicitly marked
            support-readable in the API contract.
          </p>
        </Panel>
      </div>
    );
  }
  return (
    <div className="app-page">
      <PageHeader
        title="Support"
        description={
          canGrant
            ? "Raise a support ticket when you need help. You can also give the support team temporary, view-only access to your institution’s data, and withdraw it at any time."
            : "Raise a support ticket when you need help."
        }
      />
      {!tenantId ? (
        <ErrorState
          title="Sign-in required"
          message="A tenant sign-in is required to use support."
        />
      ) : (
        <>
          <Panel
            title="Raise a support ticket"
            description="Describe the issue. Do not include passwords, one-time codes or other secrets."
          >
            <Form onSubmit={raiseTicket} noValidate>
              <TextField
                id="tenant-support-subject"
                label="Subject"
                required
                value={subject}
                onChange={(e) => setSubject(e.target.value)}
              />
              <TextAreaField
                id="tenant-support-description"
                label="Description"
                required
                value={description}
                onChange={(e) => setDescription(e.target.value)}
              />
              <SelectField
                id="tenant-support-priority"
                label="Priority"
                value={priority}
                onChange={(e) => setPriority(e.target.value)}
                options={[
                  { value: "LOW", label: "Low" },
                  { value: "MEDIUM", label: "Medium" },
                  { value: "HIGH", label: "High" },
                  { value: "CRITICAL", label: "Critical" },
                ]}
              />
              <Button
                type="submit"
                busy={submitting}
                disabled={!subject.trim() || !description.trim()}
              >
                Submit ticket
              </Button>
            </Form>
          </Panel>

          <Panel
            title="My support tickets"
            description="Only tickets raised by your signed-in account are listed."
          >
            {!loading && tickets.length === 0 ? (
              <EmptyState
                title="No support tickets yet"
                description="No support tickets have been raised by this account."
              />
            ) : (
              <DataTable
                headers={["Ticket", "Subject", "Status", "Created"]}
                ariaLabel="My support tickets"
                loading={loading && tickets.length === 0}
                loadingLabel="Loading support tickets"
                loadingRows={4}
              >
                {tickets.map((ticket) => (
                  <tr key={ticket.supportTicketId}>
                    <td>{ticket.ticketNumber}</td>
                    <td>{ticket.subject}</td>
                    <td>{TICKET_STATUS_LABEL[ticket.status] ?? ticket.status}</td>
                    <td>{formatDateTime(ticket.createdAt)}</td>
                  </tr>
                ))}
              </DataTable>
            )}
          </Panel>

          {canGrant && <Panel
            title="Grant temporary support access"
            description="Grants are ticket-bound, read-only, and expire automatically after at most 24 hours. You can withdraw them at any time."
          >
            <Form onSubmit={grantAccess} noValidate>
              <SelectField
                id="support-grant-ticket"
                label="Support ticket"
                required
                value={ticketId}
                onChange={(e) => setTicketId(e.target.value)}
                options={tickets.map((ticket) => ({
                  value: ticket.supportTicketId,
                  label: `${ticket.ticketNumber} — ${ticket.subject}`,
                }))}
              />
              <SelectField
                id="support-grant-duration"
                label="Duration"
                value={durationHours}
                onChange={(e) => setDurationHours(e.target.value)}
                options={[1, 2, 4, 8, 12, 24].map((hours) => ({
                  value: String(hours),
                  label: `${hours} hour(s)`,
                }))}
              />
              <SelectField
                autoSingle
                id="support-grant-institution"
                label="Institution (optional)"
                value={institutionId}
                onChange={(e) => setInstitutionId(e.target.value)}
                hint="Leave blank to grant tenant-wide read-only access."
                options={[
                  { value: "", label: "Tenant-wide (no institution)" },
                  ...institutions.map((inst) => ({
                    value: inst.institutionId,
                    label: `${inst.institutionName} (${inst.institutionCode})`,
                  })),
                ]}
              />
              <Button type="submit" busy={submitting} disabled={tickets.length === 0}>
                Grant read-only access
              </Button>
            </Form>
          </Panel>}

          {canListGrants && <Panel
            title="Support access history"
            description="Review active, expired and withdrawn grants."
          >
            {!loading && grants.length === 0 ? (
              <EmptyState
                title="No support access granted"
                description="No support access grants have been issued."
              />
            ) : (
              <DataTable
                headers={["Ticket", "Granted", "Expires", "Status", "Action"]}
                ariaLabel="Support access history"
                loading={loading && grants.length === 0}
                loadingLabel="Loading support access history"
                loadingRows={4}
              >
                {grants.map((grant) => {
                  const active =
                    !grant.withdrawnAt && new Date(grant.expiresAt).getTime() > Date.now();
                  const status = grant.withdrawnAt ? "Withdrawn" : active ? "Active" : "Expired";
                  return (
                    <tr key={grant.supportAccessGrantId}>
                      <td>
                        {tickets.find((t) => t.supportTicketId === grant.ticketId)?.ticketNumber ??
                          "Ticket not listed"}
                      </td>
                      <td>{formatDateTime(grant.grantedAt)}</td>
                      <td>{formatDateTime(grant.expiresAt)}</td>
                      <td>{status}</td>
                      <td>
                        {active ? (
                          <Button
                            type="button"
                            size="sm"
                            variant="secondary"
                            disabled={submitting}
                            onClick={() => void withdraw(grant.supportAccessGrantId)}
                          >
                            Withdraw now
                          </Button>
                        ) : (
                          "—"
                        )}
                      </td>
                    </tr>
                  );
                })}
              </DataTable>
            )}
          </Panel>}
        </>
      )}
    </div>
  );
}
