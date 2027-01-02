import { Link } from "react-router-dom";
import { useCallback, useEffect, useRef, useState } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { useConfirm } from "../../../hooks";
import {
  Button,
  DataTable,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import MeritApprovalModal from "../components/MeritApprovalModal";

type MeritList = { id: string; status: string; round_number: number; generated_at: string };
type MeritItem = {
  id: string;
  application_id: string;
  application_number: string;
  applicant_name: string;
  merit_rank: number;
  computed_score: number;
  allocated_quota: string;
  seat_status: string;
};
type SeatAllotment = {
  id: string;
  application_id: string;
  application_number: string;
  applicant_name: string;
  quota_code: string;
  status: string;
  admission_fee_status: string;
  student_profile_id?: string | null;
};
type AdmissionCycle = {
  id: string;
  cycle_name: string;
  status: string;
  class_id?: string | null;
  class_name?: string | null;
  program_name?: string | null;
};

export default function MeritListGenerationPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const { confirm, dialog } = useConfirm();
  const [cycleId, setCycleId] = useState("");
  const [cycles, setCycles] = useState<AdmissionCycle[]>([]);
  const [round, setRound] = useState("1");
  const [lists, setLists] = useState<MeritList[]>([]);
  const [items, setItems] = useState<MeritItem[]>([]);
  const [selectedList, setSelectedList] = useState("");
  const [seatRows, setSeatRows] = useState<SeatAllotment[]>([]);
  const [feeReferences, setFeeReferences] = useState<Record<string, string>>({});
  const [selected, setSelected] = useState("");
  const [approvalOpen, setApprovalOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const loadRef = useRef(0);

  useEffect(() => {
    if (!tenantId) return undefined;
    let active = true;
    api
      .get<AdmissionCycle[]>(`/tenants/${tenantId}/admissions/cycles`)
      .then((r) => {
        if (active) setCycles(r.data ?? []);
      })
      .catch(() => {
        if (active) setCycles([]);
      });
    return () => {
      active = false;
    };
  }, [tenantId]);

  // A different cycle means different lists: drop the old ones at once and ignore answers still in flight.
  useEffect(() => {
    loadRef.current += 1;
    setLists([]);
    setItems([]);
    setSeatRows([]);
    setSelectedList("");
    setError("");
    setMessage("");
  }, [cycleId]);

  const load = useCallback(async () => {
    if (!tenantId || !cycleId) return;
    const requestId = ++loadRef.current;
    setLoading(true);
    setError("");
    try {
      const [listResponse, seatResponse] = await Promise.all([
        api.get<MeritList[]>(`/tenants/${tenantId}/admissions/cycles/${cycleId}/merit-lists`),
        api.get<SeatAllotment[]>(
          `/tenants/${tenantId}/admissions/cycles/${cycleId}/seat-allotments`,
        ),
      ]);
      if (requestId !== loadRef.current) return;
      setLists(listResponse.data);
      setSeatRows(seatResponse.data);
    } catch (e) {
      if (requestId === loadRef.current) setError(getApiErrorMessage(e));
    } finally {
      if (requestId === loadRef.current) setLoading(false);
    }
  }, [tenantId, cycleId]);

  // Lists and seats show as soon as a cycle is chosen; the button only refreshes them (UX-12).
  useEffect(() => {
    void load();
  }, [load]);

  const loadItems = async (id: string) => {
    const requestId = ++loadRef.current;
    setSelectedList(id);
    try {
      const r = await api.get<MeritItem[]>(
        `/tenants/${tenantId}/admissions/merit-lists/${id}/items`,
      );
      if (requestId === loadRef.current) setItems(r.data);
    } catch (e) {
      setError(getApiErrorMessage(e));
    }
  };

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await action();
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const generate = () =>
    run(async () => {
      await api.post(`/tenants/${tenantId}/admissions/cycles/${cycleId}/merit-lists`, null, {
        params: { round: Number(round) },
      });
      setMessage("Provisional merit list generated.");
      await load();
    });
  const approve = () =>
    run(async () => {
      await api.post(`/tenants/${tenantId}/admissions/merit-lists/${selected}/approval`);
      setApprovalOpen(false);
      setMessage("Merit list approved.");
      await load();
    });
  const allocate = async (list: MeritList) => {
    const ok = await confirm({
      title: `Offer seats from round ${list.round_number}?`,
      message: "Seat offers are created for every ranked applicant in this approved list.",
      confirmLabel: "Allocate seats",
      confirmTone: "primary",
    });
    if (!ok) return;
    await run(async () => {
      await api.post(`/tenants/${tenantId}/admissions/merit-lists/${list.id}/seat-allocation`);
      setMessage("Seat offers created.");
      await load();
    });
  };
  const confirmAdmissionFee = async (seat: SeatAllotment) => {
    const ok = await confirm({
      title: "Confirm the admission fee?",
      message: `You are confirming that ${seat.applicant_name}'s admission fee was verified.`,
      confirmLabel: "Confirm fee",
      confirmTone: "primary",
    });
    if (!ok) return;
    await run(async () => {
      await api.post(
        `/tenants/${tenantId}/admissions/applications/${seat.application_id}/admission-fee-confirmation`,
        { reference: feeReferences[seat.application_id] ?? "" },
      );
      setMessage("Admission fee confirmed.");
      await load();
    });
  };
  const convert = async (seat: SeatAllotment) => {
    const ok = await confirm({
      title: "Convert to a student?",
      message: `A student record is created for ${seat.applicant_name}. This cannot be undone here.`,
      confirmLabel: "Convert to student",
      confirmTone: "primary",
    });
    if (!ok) return;
    await run(async () => {
      const r = await api.post(
        `/tenants/${tenantId}/admissions/applications/${seat.application_id}/conversion`,
      );
      setMessage(`Student record created: ${r.data.studentCode}`);
      await load();
    });
  };

  const isSchool = Boolean(cycles.find((c) => c.id === cycleId)?.class_id);
  return (
    <div className="app-page">
      <PageHeader
        title="Merit lists and seat allocation"
        description={`Create a ranked merit list for an admission cycle, get it approved, and then offer seats to applicants by ${isSchool ? "reserved seat" : "quota"} category. The final approval must be given personally by the authorised approver.`}
      />
      {error && (
        <Notice tone="danger" onDismiss={() => setError("")}>
          {error}
        </Notice>
      )}
      {message && (
        <Notice tone="success" inline>
          {message}
        </Notice>
      )}
      <Panel title="Generate provisional ranking">
        <div className="app-form-grid">
          <SelectField
            id="merit-cycle"
            label="Admission cycle"
            value={cycleId}
            onChange={(e) => setCycleId(e.target.value)}
            options={[
              { value: "", label: "Select an admission cycle" },
              ...cycles.map((c) => ({
                value: c.id,
                label:
                  [c.cycle_name, c.class_name ? `Class: ${c.class_name}` : c.program_name]
                    .filter(Boolean)
                    .join(" · ") + ` (${c.status})`,
              })),
            ]}
          />
          <TextField
            id="merit-round"
            label="Round"
            type="number"
            min="1"
            value={round}
            onChange={(e) => setRound(e.target.value)}
          />
        </div>
        <div className="app-inline-actions">
          <Button onClick={() => void generate()} busy={busy} disabled={!cycleId || busy}>
            Generate merit list
          </Button>
          <Button
            variant="secondary"
            onClick={() => void load()}
            busy={loading}
            disabled={!cycleId || loading}
          >
            Refresh lists and seats
          </Button>
          {!cycleId && <span className="app-hint">Choose an admission cycle first.</span>}
        </div>
      </Panel>
      <Panel title="Merit list register">
        <DataTable
          headers={["Round", "Status", "Generated", "Actions"]}
          loading={loading}
          loadingLabel="Loading merit lists"
          pagination={false}
          empty={lists.length === 0}
          emptyMessage="No merit lists yet. Generate a provisional list for the cycle."
        >
          {lists.map((l) => (
            <tr key={l.id}>
              <td>
                <strong>Round {l.round_number}</strong>
              </td>
              <td>
                <StatusBadge status={l.status} />
              </td>
              <td>{new Date(l.generated_at).toLocaleString()}</td>
              <td>
                <div className="app-inline-actions">
                  <Button size="sm" variant="tertiary" onClick={() => void loadItems(l.id)}>
                    View ranking
                  </Button>
                  <Button
                    size="sm"
                    variant="secondary"
                    onClick={() => {
                      setSelected(l.id);
                      setApprovalOpen(true);
                    }}
                    disabled={l.status !== "PROVISIONAL"}
                  >
                    Approve
                  </Button>
                  <Button
                    size="sm"
                    onClick={() => void allocate(l)}
                    disabled={l.status !== "APPROVED" || busy}
                  >
                    Allocate seats
                  </Button>
                </div>
              </td>
            </tr>
          ))}
        </DataTable>
      </Panel>
      <Panel title="Ranked applicants">
        <DataTable
          headers={["Rank", "Applicant", "Score", "Category", "Seat"]}
          pagination={false}
          empty={!selectedList || items.length === 0}
          emptyMessage={
            selectedList
              ? "This merit list has no ranked applicants."
              : "No ranking selected. Choose View ranking on a merit list to see ordered applicants, scores and seat categories."
          }
        >
          {items.map((item) => (
            <tr key={item.id}>
              <td>#{item.merit_rank}</td>
              <td>
                <strong>{item.applicant_name}</strong>
                <br />
                <span className="app-hint">{item.application_number}</span>
              </td>
              <td>{item.computed_score}</td>
              <td>{item.allocated_quota}</td>
              <td>
                <StatusBadge status={item.seat_status} />
              </td>
            </tr>
          ))}
        </DataTable>
      </Panel>
      <Panel title="Seat allotments and enrollment">
        {!loading && seatRows.length === 0 && !cycleId && (
          <EmptyState
            title="No cycle chosen"
            description="Choose an admission cycle to see its seat offers."
          />
        )}
        {(cycleId || seatRows.length > 0) && (
          <DataTable
            headers={["Applicant", "Category", "Seat", "Admission fee", "Actions"]}
            loading={loading}
            loadingLabel="Loading seat offers"
            pagination={false}
            empty={seatRows.length === 0}
            emptyMessage="No seat offers yet. Generate and approve a merit list, then allocate seats."
          >
            {seatRows.map((seat) => (
              <tr key={seat.id}>
                <td>
                  {seat.application_number} · {seat.applicant_name}
                  {seat.student_profile_id && (
                    <>
                      <br />
                      <Link to={`/admin/students/${seat.student_profile_id}`} className="underline">
                        Open student record
                      </Link>
                    </>
                  )}
                </td>
                <td>{seat.quota_code}</td>
                <td>
                  <StatusBadge status={seat.status} />
                </td>
                <td>
                  <StatusBadge status={seat.admission_fee_status} />
                </td>
                <td>
                  <div className="app-inline-actions">
                    {seat.status === "ACCEPTED" && seat.admission_fee_status !== "CONFIRMED" && (
                      <>
                        <TextField
                          id={`admission-fee-${seat.application_id}`}
                          label="Verified fee reference"
                          value={feeReferences[seat.application_id] ?? ""}
                          onChange={(e) =>
                            setFeeReferences((v) => ({
                              ...v,
                              [seat.application_id]: e.target.value,
                            }))
                          }
                        />
                        <Button
                          size="sm"
                          variant="secondary"
                          onClick={() => void confirmAdmissionFee(seat)}
                          busy={busy}
                          disabled={busy || !(feeReferences[seat.application_id] ?? "").trim()}
                        >
                          Confirm admission fee
                        </Button>
                      </>
                    )}
                    {seat.status === "ACCEPTED" &&
                      seat.admission_fee_status === "CONFIRMED" &&
                      !seat.student_profile_id && (
                        <Button
                          size="sm"
                          onClick={() => void convert(seat)}
                          busy={busy}
                          disabled={busy}
                        >
                          Convert to student
                        </Button>
                      )}
                  </div>
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
      <MeritApprovalModal
        isSchool={isSchool}
        summary={[
          cycles.find((c) => c.id === cycleId)?.cycle_name,
          lists.find((l) => l.id === selected) && `Round ${lists.find((l) => l.id === selected)?.round_number}`,
        ].filter(Boolean).join(" · ")}
        open={approvalOpen}
        busy={busy}
        onClose={() => setApprovalOpen(false)}
        onApprove={() => void approve()}
      />
      {dialog}
    </div>
  );
}
