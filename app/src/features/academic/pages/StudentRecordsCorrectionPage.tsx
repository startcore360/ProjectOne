import { useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import {
  Button,
  DataTable,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
  TextAreaField,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useInstitutions } from "../../../hooks";

import { getApiErrorMessage } from "../../../lib/apiErrors";
type Student = {
  studentProfileId: string;
  fullName: string;
  admissionId: string;
  studentCode: string;
};
type Note = {
  student_note_id: string;
  note_type: string;
  body: string;
  added_by_user_id: string;
  created_at: string;
  corrects_note_id: string | null;
};
type Correction = {
  certificate_request_id: string;
  details: string;
  correction_payload: unknown;
  full_name: string;
  admission_id: string;
  student_code: string;
};

const FIELD_LABELS: Record<string, string> = {
  full_name: "Full name",
  admission_id: "Admission number",
  date_of_birth: "Date of birth",
  admission_date: "Admission date",
  gender: "Gender",
  preferred_name: "Preferred name",
  email: "Email",
  mobile: "Mobile",
  address_line1: "Address line 1",
  address_line2: "Address line 2",
  city: "City",
  state_region: "State",
  postal_code: "Postal code",
  country_code: "Country",
};

/** "Mobile: 98…" instead of the stored data. The payload may arrive as text or wrapped in a value field. */
function requestedChange(payload: unknown): string {
  let data = payload;
  try {
    if (typeof data === "object" && data && "value" in data) data = (data as { value: unknown }).value;
    if (typeof data === "string") data = JSON.parse(data);
  } catch {
    return String(data);
  }
  const { field, newValue } = (data ?? {}) as { field?: string; newValue?: string };
  if (!field) return "Details not available";
  return `${FIELD_LABELS[field] ?? field}: ${newValue ?? ""}`;
}

function noteTypeLabel(type: string) {
  return type === "DISCIPLINE"
    ? "Discipline note"
    : type === "HEALTH"
      ? "Health note"
      : "Student note";
}

export default function StudentRecordsCorrectionPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const { confirm, dialog } = useConfirm();
  const [institutionId, setInstitutionId] = useState("");
  const [search, setSearch] = useState("");
  const [students, setStudents] = useState<Student[]>([]);
  const [studentId, setStudentId] = useState("");
  const [notes, setNotes] = useState<Note[]>([]);
  const [noteId, setNoteId] = useState("");
  const [correctionBody, setCorrectionBody] = useState("");
  const [corrections, setCorrections] = useState<Correction[]>([]);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  async function findStudents() {
    if (!tenantId || !institutionId || !search.trim()) return;
    setLoading(true);
    setError("");
    setStudents([]);
    try {
      const response = await api.get(`/api/tenants/${tenantId}/students`, {
        params: { institutionId, q: search.trim() },
      });
      setStudents(response.data.items ?? []);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }

  async function loadNotes() {
    if (!tenantId || !studentId) return;
    setLoading(true);
    setError("");
    setMessage("");
    try {
      const response = await api.get<Note[]>(
        `/api/tenants/${tenantId}/students/${studentId}/notes`,
      );
      setNotes(response.data ?? []);
      setNoteId("");
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }

  async function loadApprovedCorrections() {
    if (!tenantId || !institutionId) return;
    setLoading(true);
    setError("");
    try {
      const response = await api.get<Correction[]>(`/api/tenants/${tenantId}/record-corrections`, {
        params: { institutionId },
      });
      setCorrections(response.data ?? []);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }

  async function correctNote() {
    if (!tenantId || !studentId || !noteId || !correctionBody.trim()) return;
    const old = notes.find((item) => item.student_note_id === noteId);
    if (!old) return;
    const ok = await confirm({
      title: "Add this correction?",
      message:
        "A new note is linked to the original. Notes can never be edited or deleted afterwards.",
      confirmLabel: "Add correction",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await api.post(`/api/tenants/${tenantId}/students/${studentId}/notes/${noteId}/correction`, {
        category: old.note_type,
        body: correctionBody.trim(),
      });
      setMessage(
        "A new note was added and linked to the original. The original note was not edited or deleted.",
      );
      setCorrectionBody("");
      await loadNotes();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  async function applyCorrection(requestId: string) {
    if (!tenantId) return;
    const ok = await confirm({
      title: "Apply this approved correction?",
      message: "The student's record changes now. This cannot be undone from this screen.",
      confirmLabel: "Apply change",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await api.post(`/api/tenants/${tenantId}/record-corrections/${requestId}/apply`);
      setMessage(
        "The approved student record correction has been applied. The request is now marked as applied.",
      );
      await loadApprovedCorrections();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Student notes and record corrections"
        description="Note corrections are appended as new linked notes; the original is retained. Approved student record corrections are applied only by an authorized College or School Admin."
      />
      {error && <Notice tone="danger">{error}</Notice>}
      {message && <Notice tone="success">{message}</Notice>}
      <Panel
        title="Find a student"
        description="Search by student name, admission number or student code."
      >
        <div className="app-form-grid">
          <SelectField
            autoSingle
            id="records-institution"
            label="School or college"
            required
            value={institutionId}
            onChange={(event) => {
              setInstitutionId(event.target.value);
              setStudents([]);
              setStudentId("");
              setNotes([]);
            }}
          >
            <option value="">Choose an institution</option>
            {institutions.map((item) => (
              <option key={item.institutionId} value={item.institutionId}>
                {item.institutionName}
              </option>
            ))}
          </SelectField>
          <TextField
            id="records-student-search"
            label="Student name or admission number"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
          />
        </div>
        <Button
          type="button"
          disabled={!institutionId || !search.trim() || loading}
          busy={loading}
          onClick={() => void findStudents()}
        >
          Search students
        </Button>
        {students.length > 0 && (
          <SelectField
            id="records-student"
            label="Student"
            value={studentId}
            onChange={(event) => setStudentId(event.target.value)}
          >
            <option value="">Choose a student</option>
            {students.map((student) => (
              <option key={student.studentProfileId} value={student.studentProfileId}>
                {student.fullName} · {student.admissionId || student.studentCode}
              </option>
            ))}
          </SelectField>
        )}
        <Button
          type="button"
          variant="secondary"
          disabled={!studentId || loading}
          busy={loading}
          onClick={() => void loadNotes()}
        >
          Load notes
        </Button>
      </Panel>
      <Panel
        title="Append-only note correction"
        description="Only the author of the original note can add a correction. A new note references the original and preserves its text."
      >
        {loading && notes.length === 0 ? (
          <SkeletonCard />
        ) : notes.length === 0 ? (
          <EmptyState
            title="No notes loaded"
            description="Choose a student and load the notes visible to your active role."
          />
        ) : (
          <>
            <SelectField
              id="original-note"
              label="Original note"
              value={noteId}
              onChange={(event) => setNoteId(event.target.value)}
            >
              <option value="">Choose a note to correct</option>
              {notes.map((note) => (
                <option key={note.student_note_id} value={note.student_note_id}>
                  {noteTypeLabel(note.note_type)} · {new Date(note.created_at).toLocaleDateString()}{" "}
                  · {note.body.slice(0, 70)}
                </option>
              ))}
            </SelectField>
            {noteId && <p>{notes.find((note) => note.student_note_id === noteId)?.body}</p>}
            <TextAreaField
              id="note-correction-body"
              label="Correction note"
              required
              value={correctionBody}
              onChange={(event) => setCorrectionBody(event.target.value)}
              rows={4}
            />
            <Button
              type="button"
              disabled={!noteId || !correctionBody.trim() || busy}
              busy={busy}
              onClick={() => void correctNote()}
            >
              Add linked correction
            </Button>
          </>
        )}
      </Panel>
      <Panel
        title="Approved record corrections"
        description="Only requests already approved through the Principal's shared approval inbox appear here. Applying a request needs permission to apply record corrections."
      >
        <Button
          type="button"
          variant="secondary"
          disabled={!institutionId || loading}
          busy={loading}
          onClick={() => void loadApprovedCorrections()}
        >
          Load approved corrections
        </Button>
        {corrections.length === 0 ? (
          <EmptyState
            title="No approved corrections loaded"
            description="Load the queue to see approved student record changes awaiting application."
          />
        ) : (
          <DataTable
            headers={["Student", "Admission number", "Reason", "Requested change", "Action"]}
          >
            {corrections.map((item) => (
              <tr key={item.certificate_request_id}>
                <td>{item.full_name}</td>
                <td>{item.admission_id || item.student_code}</td>
                <td>{item.details}</td>
                <td>
                  {requestedChange(item.correction_payload)}
                </td>
                <td>
                  <Button
                    type="button"
                    size="sm"
                    disabled={busy}
                    busy={busy}
                    onClick={() => void applyCorrection(item.certificate_request_id)}
                  >
                    Apply approved change
                  </Button>
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
      {dialog}
    </div>
  );
}
