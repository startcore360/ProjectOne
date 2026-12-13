import { useCallback, useEffect, useState, type FormEvent } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import {
  Form,
  Button,
  CheckboxField,
  DataTable,
  EmptyState,
  Notice,
  Panel,
  SelectField,
  SkeletonCard,
  StatusBadge,
  TextField,
  TextAreaField,
} from "../../../design-system/components";

type Cycle = { id: string; cycle_name: string; status: string };
type Enquiry = {
  enquiry_id: string;
  contact_name: string;
  email: string | null;
  phone: string;
  interested_program: string | null;
  status: string;
  created_at: string;
};
const checklistOptions = [
  ["PHOTO", "Applicant photo"],
  ["IDENTITY", "Identity proof"],
  ["QUALIFICATION", "Previous qualification proof"],
  ["SUPPORTING_DOCUMENT", "Supporting document"],
] as const;

export default function AdmissionEnquiryPanel({
  tenantId,
  institutionId,
  isSchool = false,
}: {
  tenantId: string;
  institutionId: string;
  isSchool?: boolean;
}) {
  const [cycles, setCycles] = useState<Cycle[]>([]);
  const [cycleId, setCycleId] = useState("");
  const [rows, setRows] = useState<Enquiry[]>([]);
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [phone, setPhone] = useState("");
  const [program, setProgram] = useState("");
  const [notes, setNotes] = useState("");
  const [checklist, setChecklist] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const denied = /denied|forbidden|permission/i.test(error);
  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoading(true);
    setError("");
    try {
      const [c, e] = await Promise.all([
        api.get<Cycle[]>(`/tenants/${tenantId}/admissions/cycles`, { params: { institutionId } }),
        api.get<Enquiry[]>(`/tenants/${tenantId}/admissions/enquiries`, {
          params: { institutionId },
        }),
      ]);
      setCycles(c.data ?? []);
      setRows(e.data ?? []);
      if (!cycleId && c.data?.length) setCycleId(c.data[0].id);
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId, cycleId]);
  useEffect(() => {
    void load();
  }, [load]);
  useEffect(() => {
    if (!cycleId) return;
    let active = true;
    api
      .get<string[]>(`/tenants/${tenantId}/admissions/cycles/${cycleId}/document-checklist`)
      .then((r) => {
        if (active) setChecklist(r.data ?? []);
      })
      .catch((err) => {
        if (active) setError(getApiErrorMessage(err));
      });
    return () => {
      active = false;
    };
  }, [tenantId, cycleId]);
  const create = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await api.post(`/tenants/${tenantId}/admissions/enquiries`, {
        institutionId,
        cycleId: cycleId || null,
        contactName: name,
        email: email || null,
        phone,
        interestedProgram: program || null,
        notes: notes || null,
      });
      setName("");
      setEmail("");
      setPhone("");
      setProgram("");
      setNotes("");
      setMessage(
        "Enquiry captured. The admissions team can follow up and link it to an application.",
      );
      await load();
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };
  const saveChecklist = async () => {
    if (!cycleId) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await api.put(
        `/tenants/${tenantId}/admissions/cycles/${cycleId}/document-checklist`,
        checklist,
      );
      setMessage("The required application document checklist was saved.");
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };
  const updateStatus = async (id: string, status: string) => {
    setBusy(true);
    setError("");
    try {
      await api.patch(`/tenants/${tenantId}/admissions/enquiries/${id}`, { status });
      await load();
      setMessage("Enquiry status updated.");
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Panel title="Admissions enquiries and application checklist">
      {error &&
        (denied ? (
          <Notice tone="warning" title="Access denied">
            Your current role cannot manage admission enquiries or checklists. Contact the
            institution administrator to review your admissions access.
          </Notice>
        ) : (
          <Notice tone="danger">
            {error} Correct the enquiry details or contact the institution administrator if the
            issue continues.
          </Notice>
        ))}
      {message && (
        <Notice tone="success" inline>
          {message}
        </Notice>
      )}
      {loading && rows.length === 0 && <SkeletonCard />}
      <Form className="app-form-grid" onSubmit={create}>
        <SelectField
          id="enquiry-cycle"
          label="Admission cycle"
          value={cycleId}
          onChange={(e) => setCycleId(e.target.value)}
        >
          <option value="">General enquiry</option>
          {cycles.map((c) => (
            <option key={c.id} value={c.id}>
              {c.cycle_name} · {c.status}
            </option>
          ))}
        </SelectField>
        <TextField
          id="enquiry-name"
          label="Applicant or parent name"
          required
          maxLength={150}
          value={name}
          onChange={(e) => setName(e.target.value)}
        />
        <TextField
          id="enquiry-email"
          label="Email"
          type="email"
          maxLength={254}
          value={email}
          onChange={(e) => setEmail(e.target.value)}
        />
        <TextField
          id="enquiry-phone"
          label="Contact number"
          required
          minLength={5}
          maxLength={30}
          value={phone}
          onChange={(e) => setPhone(e.target.value)}
        />
        <TextField
          id="enquiry-program"
          label={isSchool ? "Interested class" : "Interested programme"}
          value={program}
          onChange={(e) => setProgram(e.target.value)}
        />
        <TextAreaField
          id="enquiry-notes"
          label="Enquiry notes"
          maxLength={1000}
          value={notes}
          onChange={(e) => setNotes(e.target.value)}
        />
        <Button type="submit" busy={busy} disabled={!name.trim() || !phone.trim()}>
          Capture enquiry
        </Button>
      </Form>
      <h3>Required application documents</h3>
      {!cycleId ? (
        <EmptyState
          title="Choose an admission cycle"
          description="Select a cycle to review or update its required application documents."
        />
      ) : (
        <div className="app-form-grid">
          {checklistOptions.map(([value, label]) => (
            <CheckboxField
              key={value}
              id={"admission-check-" + value}
              label={label}
              checked={checklist.includes(value)}
              onChange={(e) =>
                setChecklist((old) =>
                  e.target.checked ? [...old, value] : old.filter((x) => x !== value),
                )
              }
            />
          ))}
          <Button variant="secondary" onClick={() => void saveChecklist()} busy={busy}>
            Save checklist
          </Button>
        </div>
      )}
      <h3>Enquiry follow-up</h3>
      <DataTable
        headers={["Contact", "Interested in", "Status", "Follow-up"]}
        loading={loading && rows.length === 0}
        loadingLabel="Loading enquiries"
        pagination={false}
        empty={rows.length === 0}
        emptyMessage="No enquiries yet. New enquiries will appear here for the admissions team to follow up."
      >
        {rows.map((row) => (
          <tr key={row.enquiry_id}>
            <td>
              <strong>{row.contact_name}</strong>
              <br />
              <span className="app-hint">
                {row.phone}
                {row.email ? " · " + row.email : ""}
              </span>
            </td>
            <td>
              {row.interested_program ||
                (isSchool ? "Class not specified" : "Programme not specified")}
            </td>
            <td>
              <StatusBadge status={row.status} />
            </td>
            <td>
              <SelectField
                id={"enquiry-status-" + row.enquiry_id}
                label="Follow-up status"
                value={row.status}
                disabled={busy}
                onChange={(e) => void updateStatus(row.enquiry_id, e.target.value)}
              >
                <option value="NEW">New</option>
                <option value="CONTACTED">Contacted</option>
                <option value="APPLICATION_STARTED">Application started</option>
                <option value="CLOSED">Closed</option>
              </SelectField>
            </td>
          </tr>
        ))}
      </DataTable>
    </Panel>
  );
}
