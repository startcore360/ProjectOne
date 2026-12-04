import { useCallback, useEffect, useState } from "react";
import { PageHeader, Button, SelectField, TextAreaField, TextField, CheckboxField, Notice, Spinner, Panel } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { campusOperationsApi } from "../api/campusOperationsApi";
import { userManagementService, type UserSummary } from "../../user-management/api/userManagementService";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";

const availableChannels = ["IN_APP", "PUSH", "SMS", "EMAIL"] as const;
type Channel = typeof availableChannels[number];

const NO_ACTIONS: string[] = [];

export default function MessageComposerPage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const institution = useActiveInstitutionId();
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [recipient, setRecipient] = useState("");
  const [mode, setMode] = useState<"INDIVIDUAL" | "GROUP">("INDIVIDUAL");
  const [groupType, setGroupType] = useState<"PARENT" | "STAFF">("PARENT");
  const [audienceKind, setAudienceKind] = useState<"CLASS" | "SECTION" | "DEPARTMENT" | "PROGRAM" | "SEMESTER">("CLASS");
  const [audienceId, setAudienceId] = useState("");
  const [audienceOptions, setAudienceOptions] = useState<Array<{ value: string; label: string }>>([]);
  const [templates, setTemplates] = useState<Array<{ id: string; template_code: string; channel: string; subject: string | null; body: string }>>([]);
  const [templateId, setTemplateId] = useState("");
  const [templateCode, setTemplateCode] = useState("");
  const [templateChannel, setTemplateChannel] = useState<Channel>("IN_APP");
  const [templateSubject, setTemplateSubject] = useState("");
  const [templateBody, setTemplateBody] = useState("");
  const [users, setUsers] = useState<UserSummary[]>([]);
  const [usersLoading, setUsersLoading] = useState(false);
  const [body, setBody] = useState("");
  const [channels, setChannels] = useState<Channel[]>([...availableChannels]);
  const [status, setStatus] = useState("");
  const [statusTone, setStatusTone] = useState<"info" | "warning" | "danger" | "success">("info");
  const [usersError, setUsersError] = useState("");
  const actions = useAppSelector((s) => s.tenantPermissions.current?.allowedActions ?? NO_ACTIONS);
  const isCollege = institutions.find((item) => item.institutionId === institution)?.institutionType === "COLLEGE";
  const audienceKindOptions = [
    ...(!isCollege ? [{ value: "CLASS", label: "Class" }, { value: "SECTION", label: "Section" }] : []),
    { value: "DEPARTMENT", label: "Department" },
    ...(isCollege ? [{ value: "PROGRAM", label: "Program" }, { value: "SEMESTER", label: "Semester" }] : []),
  ];
  useEffect(() => {
    if (!tenant) return;
    let active = true;
    institutionService.listInstitutions(tenant).then((result) => { if (active) setInstitutions(result?.items ?? []); })
      .catch(() => { if (active) setInstitutions([]); });
    return () => { active = false; };
  }, [tenant]);
  useEffect(() => {
    if (isCollege && ["CLASS", "SECTION"].includes(audienceKind)) setAudienceKind("PROGRAM");
    if (!isCollege && ["PROGRAM", "SEMESTER"].includes(audienceKind)) setAudienceKind("CLASS");
  }, [isCollege, audienceKind]);
  const canSend = actions.includes("MESSAGE_SEND");
  const [history, setHistory] = useState<Array<{ id: string; channel: string; status: string; dispatched_by: string; recipient: string; message_body: string; failure_reason: string | null; sent_at: string | null; delivered_at: string | null; created_at: string }>>([]);
  const [historyError, setHistoryError] = useState("");
  const [historyLoading, setHistoryLoading] = useState(false);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!tenant) return;
    let active = true;
    setUsersLoading(true);
    userManagementService.listUsers(tenant, { scopeType: "INSTITUTION", institutionId: institution })
      .then((res) => {
        if (active) { setUsers(res.data?.users ?? []); setUsersError(""); }
      })
      .catch(() => {
        if (active) { setUsers([]); setUsersError("Recipients could not be loaded. Check your access and ask your Admin if the problem continues."); }
      })
      .finally(() => {
        if (active) setUsersLoading(false);
      });
    return () => { active = false; };
  }, [tenant, institution]);

  useEffect(() => {
    if (!tenant || !institution || !canSend) return;
    campusOperationsApi.messageTemplates(tenant, institution).then((items) => setTemplates(items))
      .catch(() => { setStatus("Message templates could not be loaded. Check your institution access and contact your Admin."); setStatusTone("danger"); });
  }, [tenant, institution, canSend]);

  useEffect(() => {
    if (!tenant || !institution || mode !== "GROUP") return;
    campusOperationsApi.messageAudiences(tenant, institution, audienceKind).then((items) => {
      setAudienceOptions(items); setAudienceId(items[0]?.value ?? "");
    }).catch(() => { setAudienceOptions([]); setAudienceId(""); setStatus("Audience choices could not be loaded. Check institution access and contact your Admin."); setStatusTone("danger"); });
  }, [tenant, institution, mode, audienceKind]);

  const loadHistory = useCallback(async () => {
    if (!tenant || !institution || !actions.includes("DELIVERY_FAILURES_VIEW")) { setHistoryLoading(false); return; }
    setHistoryLoading(true); setHistory([]); setHistoryError("");
    try { setHistory(await campusOperationsApi.dispatchHistory(tenant, institution)); setHistoryError(""); }
    catch { setHistoryError("Dispatch history could not be loaded. Check your delivery-history permission and institution connection, then contact your Admin if it continues."); }
    finally { setHistoryLoading(false); }
  }, [tenant, institution, actions]);
  useEffect(() => { void loadHistory(); }, [loadHistory]);

  const saveTemplate = async () => {
    if (!tenant || !institution || !templateCode.trim() || !templateBody.trim()) return;
    setBusy(true); setStatus(""); setStatusTone("info");
    try {
      await campusOperationsApi.saveMessageTemplate(tenant, { institutionId: institution, templateCode: templateCode.trim().toUpperCase(), channel: templateChannel, subject: templateSubject.trim() || undefined, body: templateBody.trim() });
      const items = await campusOperationsApi.messageTemplates(tenant, institution); setTemplates(items);
      const saved = items.find((item) => item.template_code === templateCode.trim().toUpperCase() && item.channel === templateChannel);
      if (saved) { setTemplateId(saved.id); setBody(saved.body); }
      setStatus("The message template was saved. Select the intended parent or staff audience and send it when ready; contact your Admin if the template is not available."); setStatusTone("success");
    } catch { setStatus("The template could not be saved. Use only child_name, class_name, program_name and semester_name variables, then contact your Admin if it continues."); setStatusTone("danger"); }
    finally { setBusy(false); }
  };
  const send = async () => {
    if (!tenant || !institution || !body.trim() || channels.length === 0) return;
    if (mode === "INDIVIDUAL" && !recipient) return;
    if (mode === "GROUP" && (!audienceId || !templateId)) { setStatus("Choose a group, audience and saved template before sending."); setStatusTone("danger"); return; }
    setBusy(true); setStatus(""); setStatusTone("info");
    try {
      const result = mode === "GROUP"
        ? await campusOperationsApi.dispatchGroup(tenant, { institutionId: institution, groupType, audienceKind, audienceId, templateId, channels })
        : await campusOperationsApi.dispatch(tenant, { institutionId: institution, recipientUserId: recipient, body: body.trim(), channels });
      if (result.status === "WAITING_PROVIDER") { setStatus("Messages are saved but not sent yet. Ask your Admin to connect a provider."); setStatusTone("warning"); }
      else { setStatus(mode === "GROUP" ? "Group messages were saved to the dispatch queue. Delivery is pending and is not yet confirmed. Check dispatch history for provider results; contact your Admin if the status does not update." : "Message saved to the dispatch queue. Delivery is pending and is not yet confirmed. Check dispatch history for provider results; contact your Admin if the status does not update."); setStatusTone("success"); }
      if (mode === "INDIVIDUAL") setBody("");
      await loadHistory();
    } catch { setStatus("The message could not be saved. Check the recipient or group audience, selected channels and your access, then try again or contact your Admin."); setStatusTone("danger"); }
    finally { setBusy(false); }
  };

  return <main className="app-page">
    <PageHeader title="Communications & Dispatch" description="Send a private message or a targeted parent/staff group message. Provider delivery is reported truthfully; contact your Admin to connect a provider." />
    <Panel title="Compose message" description="Send individual or group messages to parents or staff. School groups use Class/Section; college groups use Department, Program or Semester.">
      <form className="app-form" onSubmit={(e) => { e.preventDefault(); void send(); }}>
        {!canSend && <Notice tone="warning">You do not have permission to send messages. Ask your Admin to grant the appropriate access.</Notice>}
        {!usersLoading && !usersError && users.length === 0 && <Notice tone="info">No active recipients are available for this institution. Ask your Admin to check staff and parent access.</Notice>}
        <SelectField id="msg-mode" label="Message type" value={mode}
          onChange={(event) => setMode(event.target.value as "INDIVIDUAL" | "GROUP")}
          options={[{ value: "INDIVIDUAL", label: "One person" }, { value: "GROUP", label: "Parent or staff group" }]} />
        {mode === "INDIVIDUAL" && <>
          <SelectField id="msg-recipient" label="Recipient *" value={recipient} onChange={(event) => setRecipient(event.target.value)} required>
            <option value="">{usersLoading ? "Loading recipients…" : "Select a recipient"}</option>
            {users.map((u) => <option key={u.userAccountId} value={u.userAccountId}>{u.displayName} ({u.email || u.userType})</option>)}
          </SelectField>
          <TextAreaField id="msg-body" label="Message *" value={body} onChange={(event) => setBody(event.target.value)}
            maxLength={2000} rows={5} required placeholder="Write your message here..." />
        </>}
        {mode === "GROUP" && <div className="app-stack">
          <div className="app-form-grid">
            <SelectField id="msg-group-type" label="Send to" value={groupType}
              onChange={(event) => setGroupType(event.target.value as "PARENT" | "STAFF")}
              options={[{ value: "PARENT", label: "Parents or guardians" }, { value: "STAFF", label: "Staff" }]} />
            <SelectField id="msg-audience-kind" label="Target scope" value={audienceKind}
              onChange={(event) => setAudienceKind(event.target.value as typeof audienceKind)}
              options={audienceKindOptions} />
            <SelectField id="msg-audience-record" label="Choose audience" value={audienceId}
              onChange={(event) => setAudienceId(event.target.value)}
              options={audienceOptions.map((item) => ({ value: item.value, label: item.label }))} />
            <SelectField id="msg-template" label="Message template" value={templateId}
              onChange={(event) => {
                setTemplateId(event.target.value);
                const selected = templates.find((item) => item.id === event.target.value);
                if (selected) { setBody(selected.body); setTemplateBody(selected.body); setTemplateCode(selected.template_code); setTemplateChannel(selected.channel as Channel); setTemplateSubject(selected.subject ?? ""); }
              }}
              options={[{ value: "", label: templates.length ? "Select a saved template" : "No templates saved yet" }, ...templates.map((item) => ({ value: item.id, label: item.template_code + " — " + item.channel }))]} />
          </div>
          {templates.length === 0 && <Notice tone="info">No message templates are saved for this institution. Create one below before sending a group message.</Notice>}
          <Panel title="Create or update a template" description="Supported variables: {{child_name}}, {{class_name}}, {{program_name}}, {{semester_name}}.">
            <div className="app-form-grid">
              <TextField id="msg-template-code" label="Template name" value={templateCode} onChange={(event) => setTemplateCode(event.target.value.toUpperCase())} maxLength={50} />
              <SelectField id="msg-template-channel" label="Template channel" value={templateChannel}
                onChange={(event) => setTemplateChannel(event.target.value as Channel)}
                options={availableChannels.map((item) => ({ value: item, label: item.replace("_", " ") }))} />
              <TextField id="msg-template-subject" label="Subject (optional)" value={templateSubject} onChange={(event) => setTemplateSubject(event.target.value)} />
            </div>
            <TextAreaField id="msg-template-body" label="Template message" value={templateBody} onChange={(event) => setTemplateBody(event.target.value)} maxLength={4000} rows={4} />
            <Button type="button" variant="secondary" disabled={!canSend || busy || !templateCode.trim() || !templateBody.trim()} busy={busy} onClick={() => void saveTemplate()}>Save template</Button>
          </Panel>
        </div>}
        <div style={{ margin: "var(--space-2) 0" }}>
          <p style={{ fontWeight: "var(--fw-medium)", marginBottom: "var(--space-2)", fontSize: "var(--fs-label)" }}>
            Delivery channels (fallback order)
          </p>
          <div style={{ display: "flex", flexWrap: "wrap", gap: "var(--space-4)" }}>
            {availableChannels.map((channel) => (
              <CheckboxField
                id={`channel-${channel}`}
                key={channel}
                label={channel.replace("_", " ")}
                checked={channels.includes(channel)}
                onChange={(event) =>
                  setChannels((current) =>
                    event.target.checked
                      ? availableChannels.filter((item) => item === channel || current.includes(item))
                      : current.filter((item) => item !== channel)
                  )
                }
              />
            ))}
          </div>
        </div>
        <p style={{ fontSize: "var(--fs-caption)", color: "var(--color-text-muted)" }}>
          Fallback follows In-app → Push → SMS → Email among the selected channels. External gateways must be configured by your deployment administrator.
        </p>
        <div style={{ display: "flex", justifyContent: "flex-end" }}>
          <Button
            type="submit"
            disabled={!canSend || busy || !tenant || !institution || channels.length === 0 || (mode === "INDIVIDUAL" && (!recipient.trim() || !body.trim())) || (mode === "GROUP" && (!audienceId || !templateId))}
            busy={busy}
          >
            Queue dispatch
          </Button>
        </div>
      </form>
      {usersError && <Notice tone="danger">{usersError}</Notice>}
      {status && (
        <Notice tone={statusTone} style={{ marginTop: "var(--space-4)" }}>
          {status}
        </Notice>
      )}
    </Panel>
    {actions.includes("DELIVERY_FAILURES_VIEW") && (
      <Panel title="Dispatch history" description="Recent delivery attempts and statuses for this institution.">
        {historyLoading && <Spinner />}
        {historyError && <Notice tone="danger">{historyError}</Notice>}
        {history.length === 0 && !historyError && !historyLoading && (
          <p style={{ color: "var(--color-text-muted)" }}>No messages have been sent from this institution yet. Send a test message after confirming the recipient group and provider setup, or contact your Admin if you expected delivery history.</p>
        )}
        {history.length > 0 && (
          <div className="app-table-wrap">
            <table className="eds-table">
              <thead>
                <tr>
                  <th>Sent by</th>
                  <th>Recipient</th>
                  <th>Message</th>
                  <th>Channel</th>
                  <th>Status</th>
                  <th>Created</th>
                  <th>Sent</th>
                  <th>Delivered</th>
                  <th>Failure</th>
                </tr>
              </thead>
              <tbody>
                {history.map((item) => (
                  <tr key={item.id}>
                    <td>{item.dispatched_by}</td>
                    <td>{item.recipient}</td>
                    <td>{item.message_body}</td>
                    <td>{item.channel}</td>
                    <td>{item.status === "SENT" ? "Accepted by provider — delivery not confirmed" : item.status === "DELIVERED" ? "Delivered" : item.status === "FAILED" ? "Failed — review the failure reason" : item.status === "WAITING_PROVIDER" ? "Saved — provider not configured" : item.status === "WAITING" ? "Waiting for provider" : item.status === "QUEUED" ? "Queued — delivery pending" : item.status === "PROCESSING" ? "Sending" : item.status === "CANCELLED" ? "Cancelled" : "Status unavailable"}</td>
                    <td>{new Date(item.created_at).toLocaleString()}</td>
                    <td>{item.sent_at ? new Date(item.sent_at).toLocaleString() : "—"}</td>
                    <td>{item.delivered_at ? new Date(item.delivered_at).toLocaleString() : "—"}</td>
                    <td>{item.failure_reason ?? "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Panel>
    )}
  </main>;
}
