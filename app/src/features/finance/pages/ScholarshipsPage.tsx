import { useCallback, useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import {
  Badge, Button, DataTable, EmptyState, ErrorState, Notice, PageHeader, Panel, PermissionDeniedState, Tabs,
} from "../../../design-system/components";
import { getStatusTone } from "../../../design-system/components/StatusBadge";
import { useInstitutions } from "../../../hooks";
import { useConfirm } from "../../../hooks/useConfirm";
import { getApiErrorMessage, getPermissionDenialDetails } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { formatDay } from "../../../utils/dateUtils";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { scholarshipService, type AwardListRow, type Scheme, type SchemeOptions, type SchemeStatus } from "../api/scholarshipService";
import { PickStudentsModal } from "../components/PickStudentsModal";
import { SchemeFormModal } from "../components/SchemeFormModal";
import { ScholarshipListDetail } from "../components/ScholarshipListDetail";
import { money } from "../lib/feeText";
import { benefit, listStatus, schemeStatus } from "../lib/scholarshipText";

type Loaded = { institutionId: string; schemes: Scheme[]; lists: AwardListRow[]; options: SchemeOptions | null };

/** Scholarships: create a scheme, pick students by hand, send the list for approval (UD-60 to UD-62). */
export default function ScholarshipsPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const canManage = useAppSelector((state) =>
    Boolean(state.tenantPermissions?.current?.allowedActions.includes("SCHOLARSHIP_MANAGE")));
  const activeInstitutionId = useActiveInstitutionId();
  const [chosen, setChosen] = useState("");
  const institutionId = chosen || activeInstitutionId || "";
  const { institutions } = useInstitutions(tenantId, { enabled: !activeInstitutionId });
  const [params, setParams] = useSearchParams();
  const listId = params.get("list") ?? "";

  const [tab, setTab] = useState("schemes");
  const [data, setData] = useState<Loaded | null>(null);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [form, setForm] = useState<{ scheme: Scheme | null } | null>(null);
  const [picking, setPicking] = useState<Scheme | null>(null);
  const [changing, setChanging] = useState("");
  const [actionError, setActionError] = useState("");
  const pickKey = useRef({ key: "", body: "" });
  const { confirm, dialog } = useConfirm();

  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    try {
      const [schemes, lists, options] = await Promise.all([
        scholarshipService.schemes(tenantId, institutionId),
        scholarshipService.lists(tenantId, institutionId),
        canManage ? scholarshipService.options(tenantId, institutionId) : null,
      ]);
      setData({ institutionId, schemes, lists, options });
      setLoadError(null);
    } catch (cause) {
      setLoadError(cause);
    }
  }, [tenantId, institutionId, canManage]);
  // Coming back from a list loads again, so the status is the newest one.
  useEffect(() => { if (!listId) void load(); }, [load, listId]);

  const openList = (id: string) => setParams({ list: id });
  const shown = data?.institutionId === institutionId ? data : null;

  async function move(scheme: Scheme, status: SchemeStatus) {
    const closing = status === "RETIRED";
    if (!(await confirm({
      title: closing ? `Close ${scheme.schemeName}?` : `Start using ${scheme.schemeName}?`,
      message: closing ? "No more students can get it, and it cannot be opened again. Approved scholarships stay."
        : "You can pick students after this. The amount cannot change any more.",
      confirmLabel: closing ? "Close scheme" : "Start using it", confirmTone: closing ? "danger" : "primary",
    }))) return;
    setChanging(scheme.scholarshipSchemeId);
    setActionError("");
    try {
      await scholarshipService.updateScheme(tenantId, scheme, { status });
    } catch (cause) {
      setActionError(getApiErrorMessage(cause));
    } finally {
      await load();
      setChanging("");
    }
  }

  async function createList(scheme: Scheme, students: { enrollmentId: string; reason: string }[]) {
    // A repeat of the same list keeps its key, so a lost answer never makes two lists.
    const body = scheme.scholarshipSchemeId + JSON.stringify(students);
    if (pickKey.current.body !== body) pickKey.current = { key: crypto.randomUUID(), body };
    const created = await scholarshipService.pickStudents(tenantId, scheme.scholarshipSchemeId, students, pickKey.current.key);
    pickKey.current = { key: "", body: "" };
    setPicking(null);
    setTab("lists");
    openList(created.listId);
  }

  if (listId) {
    return (
      <div className="app-page">
        <PageHeader title="Scholarship list" description="The students, the reason for each, and the amount." />
        <ScholarshipListDetail key={listId} tenantId={tenantId} listId={listId} onBack={() => setParams({})} />
      </div>
    );
  }

  const denied = loadError ? getPermissionDenialDetails(loadError) : null;
  const newScheme = canManage && shown?.options && (
    <Button onClick={() => setForm({ scheme: null })}>New scheme</Button>
  );

  return (
    <div className="app-page">
      {dialog}
      <PageHeader title="Scholarships"
        description="Create a scheme, pick the students, and send the list for approval. After approval the amount comes off the unpaid instalments." />
      {!activeInstitutionId && (
        <InstitutionPicker id="scholarship-institution" institutions={institutions} value={chosen} onChange={setChosen} />
      )}
      {actionError && <Notice tone="danger" inline>{actionError}</Notice>}
      {!institutionId ? (
        <EmptyState title="Choose a school or college" description="Then you see its scholarships." />
      ) : denied ? (
        <PermissionDeniedState details={denied} />
      ) : loadError ? (
        <ErrorState title="Could not load the scholarships" message={getApiErrorMessage(loadError)}
          action={<Button onClick={() => void load()}>Try again</Button>} />
      ) : (
        <>
          <Tabs ariaLabel="Scholarships" activeId={tab} onChange={setTab} items={[
            { id: "schemes", label: "Schemes", count: shown?.schemes.length },
            { id: "lists", label: "Student lists", count: shown?.lists.length },
          ]} />
          {tab === "schemes" ? (
            <Panel title="Schemes" description="What the scholarship is and how much it gives." action={newScheme}>
              {shown && shown.schemes.length === 0 ? (
                <EmptyState title="No schemes yet"
                  description={canManage ? "Create the first scheme, then pick students for it." : "The Accountant has not created a scheme yet."} />
              ) : (
                <DataTable headers={["Scheme", "Gives", "Fee item", "Status", ...(canManage ? ["Actions"] : [])]}
                  ariaLabel="Scholarship schemes" loading={!shown}>
                  {(shown?.schemes ?? []).map((scheme) => {
                    const busy = changing === scheme.scholarshipSchemeId;
                    return (
                      <tr key={scheme.scholarshipSchemeId}>
                        <td><strong>{scheme.schemeName}</strong><span className="app-cell-sub">{scheme.academicYearName}</span></td>
                        <td>{benefit(scheme)}</td>
                        <td>{scheme.feeHeadName ?? "All fee items"}</td>
                        <td><Badge tone={getStatusTone(scheme.status)}>{schemeStatus(scheme.status)}</Badge></td>
                        {canManage && (
                          <td>
                            <div className="app-inline-actions">
                              {scheme.status === "ACTIVE" && (
                                <>
                                  <Button size="sm" disabled={busy} onClick={() => setPicking(scheme)}>Pick students</Button>
                                  <Button size="sm" variant="tertiary" busy={busy} onClick={() => void move(scheme, "RETIRED")}>Close</Button>
                                </>
                              )}
                              {scheme.status === "DRAFT" && (
                                <>
                                  <Button size="sm" busy={busy} onClick={() => void move(scheme, "ACTIVE")}>Start using</Button>
                                  <Button size="sm" variant="secondary" disabled={busy} onClick={() => setForm({ scheme })}>Change</Button>
                                </>
                              )}
                            </div>
                          </td>
                        )}
                      </tr>
                    );
                  })}
                </DataTable>
              )}
            </Panel>
          ) : (
            <Panel title="Student lists" description="Open a list to see the students, send it, or read why it was sent back.">
              {shown && shown.lists.length === 0 ? (
                <EmptyState title="No lists yet"
                  description={canManage ? "Open Schemes and choose Pick students." : "No students are picked for a scholarship yet."} />
              ) : (
                <DataTable headers={["Scheme", "Students", "Scholarship", "Taken off the fees", "Status", "Actions"]}
                  ariaLabel="Scholarship student lists" loading={!shown}>
                  {(shown?.lists ?? []).map((list) => (
                    <tr key={list.listId}>
                      <td><strong>{list.schemeName}</strong><span className="app-cell-sub">Made on {formatDay(list.createdAt)}</span></td>
                      <td>{list.students}</td>
                      <td>{money(list.totalAmount)}</td>
                      <td>{list.appliedAmount === null ? "-" : money(list.appliedAmount)}</td>
                      <td>
                        <Badge tone={getStatusTone(list.status)}>{listStatus(list)}</Badge>
                        {list.decisionNote && <span className="app-cell-sub">{list.decisionNote}</span>}
                      </td>
                      <td><Button size="sm" variant="secondary" aria-label={`Open the list of ${list.schemeName}`}
                        onClick={() => openList(list.listId)}>Open</Button></td>
                    </tr>
                  ))}
                </DataTable>
              )}
            </Panel>
          )}
        </>
      )}
      {form && shown?.options && (
        <SchemeFormModal tenantId={tenantId} institutionId={institutionId} options={shown.options} scheme={form.scheme}
          onClose={() => setForm(null)} onSaved={() => { setForm(null); void load(); }} />
      )}
      {picking && (
        <PickStudentsModal tenantId={tenantId} schemeId={picking.scholarshipSchemeId} schemeName={picking.schemeName}
          onClose={() => setPicking(null)} onSave={(students) => createList(picking, students)} />
      )}
    </div>
  );
}
