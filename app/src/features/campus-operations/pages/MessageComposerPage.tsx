import { useCallback, useEffect, useRef, useState } from "react";
import { Form, PageHeader, Button, SelectField, TextAreaField, TextField, CheckboxField, DataTable, EmptyState, ErrorState, Notice, Panel } from "../../../design-system/components";
import { feedback, useConfirm, useInstitutions } from "../../../hooks";
import { PersonPicker } from "../components/PersonPicker";
import { personBody } from "../components/personBody";
import "./campusOperations.css";
import { useAppSelector } from "../../../store/hooks";
import { campusOperationsApi } from "../api/campusOperationsApi";
import { userManagementService, type UserSummary } from "../../user-management/api/userManagementService";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { formatDateTime } from "../../../utils/dateUtils";

const availableChannels = ["IN_APP", "PUSH", "SMS", "EMAIL"] as const;
type Channel = typeof availableChannels[number];

const NO_ACTIONS: string[] = [];

function dispatchStatusText(status: string, channel?: string): string {
  // RT-05: an in-app message needs no outside provider; once SENT it is already in the person's notifications.
  if (channel === "IN_APP" && (status === "SENT" || status === "DELIVERED")) return "Delivered to their in-app notifications";
  switch (status) {
    case "SENT": return "Accepted by provider — delivery not confirmed";
    case "DELIVERED": return "Delivered";
    case "FAILED": return "Failed — review the failure reason";
    case "WAITING_PROVIDER": return "Saved — provider not configured";
    case "WAITING": return "Waiting for provider";
    case "QUEUED": return "Queued — delivery pending";
    case "PROCESSING": return "Sending";
    case "CANCELLED": return "Cancelled";
    default: return "Status unavailable";
  }
}

/** A long message opens on request, so one row does not fill the screen. */
function MessageText({ text }: { text: string }) {
  return text.length > 100 ? <details><summary>{text.slice(0, 100)}…</summary>{text}</details> : <>{text}</>;
}

export default function MessageComposerPage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const institution = useActiveInstitutionId();
  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenant);
  const { confirm, dialog: confirmDialog } = useConfirm();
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
  const [channels, setChannels] = useState<Channel[]>(["IN_APP"]); // outside gateways (SMS, email, push) are ticked on purpose, never by default (UX-06)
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
    if (isCollege && ["CLASS", "SECTION"].includes(audienceKind)) setAudienceKind("PROGRAM");
    if (!isCollege && ["PROGRAM", "SEMESTER"].includes(audienceKind)) setAudienceKind("CLASS");
  }, [isCollege, audienceKind]);
  const canSend = actions.includes("MESSAGE_SEND");
  const canListUsers = actions.includes("USER_VIEW");
  const [history, setHistory] = useState<Array<{ id: string; channel: string; status: string; dispatched_by: string; recipient: string; message_body: string; failure_reason: string | null; sent_at: string | null; delivered_at: string | null; created_at: string }>>([]);
  const [historyError, setHistoryError] = useState("");
  const [historyLoading, setHistoryLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  // Retest 22 Dec: one click queued the same message three times. A ref blocks a second send before React re-renders.
  const sendingRef = useRef(false);
  const [mine, setMine] = useState<Array<{ id: string; channel: string; status: string; recipient: string; message_body: string; failure_reason: string | null; sent_at: string | null; delivered_at: string | null; created_at: string }>>([]);
  const [mineError, setMineError] = useState("");
  const [mineLoading, setMineLoading] = useState(false);

  useEffect(() => {
    // Wait for the institution: without it the server answers 400 and the page said recipients could not load.
    // The staff and parent list is refused without USER_VIEW; students are still listed by the picker.
    if (!tenant || !institution || !canListUsers) return;
    let active = true;
    setUsersLoading(true);
    userManagementService.listUsers(tenant, { scopeType: "INSTITUTION", institutionId: institution })
      .then((res) => {
        if (active) { setUsers(res.data?.users ?? []); setUsersError(""); }
      })
      .catch(() => {
        if (active) { setUsers([]); setUsersError("We could not load the list of recipients. Check your access and try again, or ask your Admin."); }
      })
      .finally(() => {
        if (active) setUsersLoading(false);
      });
    return () => { active = false; };
  }, [tenant, institution, canListUsers]);

  useEffect(() => {
    if (!tenant || !institution || !canSend) return;
    campusOperationsApi.messageTemplates(tenant, institution).then((items) => setTemplates(items))
      .catch(() => { setStatus("We could not load the message templates. Check your institution access and try again."); setStatusTone("danger"); });
  }, [tenant, institution, canSend]);

  useEffect(() => {
    if (!tenant || !institution || mode !== "GROUP") return;
    campusOperationsApi.messageAudiences(tenant, institution, audienceKind).then((items) => {
      setAudienceOptions(items); setAudienceId(items[0]?.value ?? "");
    }).catch(() => { setAudienceOptions([]); setAudienceId(""); setStatus("We could not load the audience choices. Check your institution access and try again."); setStatusTone("danger"); });
  }, [tenant, institution, mode, audienceKind]);

  const loadHistory = useCallback(async () => {
    if (!tenant || !institution || !actions.includes("DELIVERY_FAILURES_VIEW")) { setHistoryLoading(false); return; }
    setHistoryLoading(true); setHistory([]); setHistoryError("");
    try { setHistory(await campusOperationsApi.dispatchHistory(tenant, institution)); setHistoryError(""); }
    catch (err) { setHistoryError(feedback.formError(err, "We could not load the sending history. Check your permission and connection, then try again.")); }
    finally { setHistoryLoading(false); }
  }, [tenant, institution, actions]);
  useEffect(() => { void loadHistory(); }, [loadHistory]);

  const loadMine = useCallback(async () => {
    if (!tenant || !institution || !canSend) return;
    setMineLoading(true); setMineError("");
    try { setMine(await campusOperationsApi.myDispatches(tenant, institution)); }
    catch (err) { setMine([]); setMineError(feedback.formError(err, "We could not load the messages you sent. Check your connection, then try again.")); }
    finally { setMineLoading(false); }
  }, [tenant, institution, canSend]);
  useEffect(() => { void loadMine(); }, [loadMine]);

  /** Pasted or browser-filled text can reach the box without a change event, so read what the box really holds. */
  const liveBody = () => {
    const box = document.getElementById("msg-body") as HTMLTextAreaElement | null;
    const value = box ? box.value : body;
    if (value !== body) setBody(value);
    return value;
  };

  const saveTemplate = async () => {
    if (!tenant || !institution || !templateCode.trim() || !templateBody.trim()) return;
    setBusy(true); setStatus(""); setStatusTone("info");
    try {
      await campusOperationsApi.saveMessageTemplate(tenant, { institutionId: institution, templateCode: templateCode.trim().toUpperCase(), channel: templateChannel, subject: templateSubject.trim() || undefined, body: templateBody.trim() });
      const items = await campusOperationsApi.messageTemplates(tenant, institution); setTemplates(items);
      const saved = items.find((item) => item.template_code === templateCode.trim().toUpperCase() && item.channel === templateChannel);
      if (saved) { setTemplateId(saved.id); setBody(saved.body); }
      setStatus("The message template was saved. Choose the parent or staff audience and send it when you are ready."); setStatusTone("success");
    } catch (err) { setStatus(feedback.formError(err, "The template could not be saved. Use only the variables listed above, then try again.")); setStatusTone("danger"); }
    finally { setBusy(false); }
  };
  const send = async () => {
    if (sendingRef.current) return;
    const text = mode === "INDIVIDUAL" ? liveBody() : body;
    if (!tenant || !institution || !text.trim() || channels.length === 0) return;
    if (mode === "INDIVIDUAL" && !recipient) return;
    if (mode === "GROUP" && (!audienceId || !templateId)) { setStatus("Choose a group, audience and saved template before sending."); setStatusTone("danger"); return; }
    if (mode === "GROUP") {
      const go = await confirm({ title: "Send to the whole group?", message: "Everyone in the chosen audience will receive this message.", confirmLabel: "Send messages", confirmTone: "primary" });
      if (!go) return;
    }
    sendingRef.current = true;
    setBusy(true); setStatus(""); setStatusTone("info");
    try {
      const result = mode === "GROUP"
        ? await campusOperationsApi.dispatchGroup(tenant, { institutionId: institution, groupType, audienceKind, audienceId, templateId, channels })
        : await campusOperationsApi.dispatch(tenant, { institutionId: institution, ...personBody(recipient, "recipientUserId", "recipientStudentId"), body: text.trim(), channels });
      if (result.status === "WAITING_PROVIDER") { setStatus("Messages are saved but not sent yet. Ask your Admin to connect a provider."); setStatusTone("warning"); }
      else { setStatus(mode === "GROUP" ? "Your group messages are waiting to be sent. Check their status below." : "Your message is waiting to be sent. Check its status below."); setStatusTone("success"); }
      if (mode === "INDIVIDUAL") setBody("");
      await Promise.all([loadHistory(), loadMine()]);
    } catch (err) { setStatus(feedback.formError(err, "The message could not be saved. Check the recipient or audience and the selected channels, then try again.")); setStatusTone("danger"); }
    finally { sendingRef.current = false; setBusy(false); }
  };

  return <div className="app-page">
    {confirmDialog}
    <PageHeader title="Communications" description="Send a message to one person, or to a group of parents or staff. SMS, email and push work only after your Admin connects them." />
    <Panel title="Compose message" description="Send individual or group messages to parents or staff. School groups use Class/Section; college groups use Department, Program or Semester.">
      <Form className="app-form" onSubmit={(e) => { e.preventDefault(); void send(); }}>
        {!canSend && <Notice tone="warning">You do not have permission to send messages. Ask your Admin to grant the appropriate access.</Notice>}
        {canListUsers && !usersLoading && !usersError && users.length === 0 && <Notice tone="info">No active recipients are available for this institution. Ask your Admin to check staff and parent access.</Notice>}
        {canSend && !canListUsers && <Notice tone="info">You can message students. Staff and parent names are not shown to your role.</Notice>}
        <SelectField id="msg-mode" label="Message type" value={mode}
          onChange={(event) => setMode(event.target.value as "INDIVIDUAL" | "GROUP")}
          options={[{ value: "INDIVIDUAL", label: "One person" }, { value: "GROUP", label: "Parent or staff group" }]} />
        {mode === "INDIVIDUAL" && <>
          {/* Students are listed from their student record (148); a student without a sign-in account gets SMS or email. */}
          <PersonPicker id="msg-recipient" label="Recipient" required requireContact tenant={tenant} institution={institution}
            people={users.filter((u) => u.userType !== "STUDENT" && u.userType !== "SYSTEM")}
            peopleWord={(u) => u.userType === "GUARDIAN" ? "Parent" : u.userType === "GOVERNANCE" ? "Management" : "Staff"}
            value={recipient} onChange={setRecipient} />
          <TextAreaField id="msg-body" label="Message *" value={body} onChange={(event) => setBody(event.target.value)}
            onInput={(event) => setBody(event.currentTarget.value)}
            onPaste={(event) => { const box = event.currentTarget; window.setTimeout(() => setBody(box.value), 0); }}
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
              options={audienceOptions.length
                ? audienceOptions.map((item) => ({ value: item.value, label: item.label }))
                : [{ value: "", label: "Nothing here you can write to" }]} />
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
            <div className="app-panel__body">
            <div className="app-form-grid">
              <TextField id="msg-template-code" label="Template name" value={templateCode} onChange={(event) => setTemplateCode(event.target.value.toUpperCase().replace(/ /g, "_"))} maxLength={50}
                hint={/[^A-Z0-9_-]/.test(templateCode) ? undefined : "Letters, numbers, - and _ only. A space becomes _."}
                error={/[^A-Z0-9_-]/.test(templateCode) ? "Use only letters, numbers, - and _." : undefined} />
              <SelectField id="msg-template-channel" label="Template channel" value={templateChannel}
                onChange={(event) => setTemplateChannel(event.target.value as Channel)}
                options={availableChannels.map((item) => ({ value: item, label: item.replace("_", " ") }))} />
              <TextField id="msg-template-subject" label="Subject (optional)" value={templateSubject} onChange={(event) => setTemplateSubject(event.target.value)} />
            </div>
            <TextAreaField id="msg-template-body" label="Template message" value={templateBody} onChange={(event) => setTemplateBody(event.target.value)} maxLength={4000} rows={4} />
            <Button type="button" variant="secondary" disabled={!canSend || busy || !templateCode.trim() || /[^A-Z0-9_-]/.test(templateCode) || !templateBody.trim()} busy={busy} onClick={() => void saveTemplate()}>Save template</Button>
            </div>
          </Panel>
        </div>}
        <div className="msg-channels">
          <p className="msg-channels__title">
            How to send (tried in this order)
          </p>
          <div className="msg-channels__list">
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
        <p className="msg-footnote">
          If one way fails, the next ticked one is tried: In-app, then Push, SMS and Email. Your Admin sets up SMS, Email and Push.
        </p>
        <div className="msg-submit">
          <Button
            type="submit"
            disabled={!canSend || busy || !tenant || !institution || channels.length === 0 || (mode === "INDIVIDUAL" && (!recipient.trim() || !body.trim())) || (mode === "GROUP" && (!audienceId || !templateId))}
            busy={busy}
          >
            Send message
          </Button>
          {/* PDF-SA-4: when the button is disabled, say why, so a send that "does nothing" is explained. */}
          {canSend && !busy && (() => {
            const reason = channels.length === 0
              ? "Tick at least one delivery channel to send."
              : mode === "INDIVIDUAL" && !recipient.trim()
                ? "Choose who should get this message. Only people with an email or mobile number on file are listed."
                : mode === "INDIVIDUAL" && !body.trim()
                  ? "Type the message before sending."
                  : mode === "GROUP" && !audienceId
                    ? "Choose the group and audience to send to."
                    : mode === "GROUP" && !templateId
                      ? "Choose a saved message template."
                      : "";
            return reason ? <p className="msg-footnote" role="note">{reason}</p> : null;
          })()}
        </div>
      </Form>
      {Boolean(institutionsError) && (
        <ErrorState title="Institutions did not load" message="We could not load your institutions. Group choices may be wrong until they load."
          action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
      )}
      {usersError && <Notice tone="danger">{usersError}</Notice>}
      {status && (
        <Notice tone={statusTone} className="msg-status">
          {status}
        </Notice>
      )}
    </Panel>
    {canSend && (
      <Panel title="My sent messages" description="Messages you sent, newest first, with what happened to each one.">
        {mineError && <ErrorState title="Your messages did not load" message={mineError} action={<Button variant="secondary" size="sm" onClick={() => void loadMine()}>Try again</Button>} />}
        {mine.length === 0 && !mineError && !mineLoading ? (
          <EmptyState icon="file-text" title="You have not sent any messages yet" description="Messages you send from this page will be listed here with their delivery status." />
        ) : !mineError && (
          <DataTable ariaLabel="My sent messages" loading={mineLoading} loadingLabel="Loading your sent messages" showPageSize={false}
            headers={["Recipient", "Message", "Channel", "Status", "Created", "Delivered", "Failure"]}>
            {mine.map((item) => (
              <tr key={item.id}>
                <td>{item.recipient}</td>
                <td><MessageText text={item.message_body} /></td>
                <td>{item.channel.replace("_", " ")}</td>
                <td>{dispatchStatusText(item.status, item.channel)}</td>
                <td>{formatDateTime(item.created_at)}</td>
                <td>{item.delivered_at ? formatDateTime(item.delivered_at) : "—"}</td>
                <td>{item.failure_reason ?? "—"}</td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
    )}
    {actions.includes("DELIVERY_FAILURES_VIEW") && (
      <Panel title="Sending history" description="Recent messages from this institution and whether they arrived.">
        {historyError && <ErrorState title="History did not load" message={historyError} action={<Button variant="secondary" size="sm" onClick={() => void loadHistory()}>Try again</Button>} />}
        {history.length === 0 && !historyError && !historyLoading ? (
          <EmptyState icon="file-text" title="No messages sent yet"
            description="No messages have been sent from this institution yet. Send a test message after confirming the recipient group and provider setup, or contact your Admin if you expected delivery history." />
        ) : !historyError && (
          <DataTable ariaLabel="Sending history" loading={historyLoading} loadingLabel="Loading sending history" showPageSize={false}
            headers={["Sent by", "Recipient", "Message", "Channel", "Status", "Created", "Sent", "Delivered", "Failure"]}>
            {history.map((item) => (
              <tr key={item.id}>
                <td>{item.dispatched_by}</td>
                <td>{item.recipient}</td>
                <td><MessageText text={item.message_body} /></td>
                <td>{item.channel.replace("_", " ")}</td>
                <td>{dispatchStatusText(item.status, item.channel)}</td>
                <td>{formatDateTime(item.created_at)}</td>
                <td>{item.sent_at ? formatDateTime(item.sent_at) : "—"}</td>
                <td>{item.delivered_at ? formatDateTime(item.delivered_at) : "—"}</td>
                <td>{item.failure_reason ?? "—"}</td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
    )}
  </div>;
}
