import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import { Badge, Button, DataTable, EmptyState, ErrorState, Panel, SkeletonText } from "../../../design-system/components";
import { useFeedback } from "../../../hooks";
import api from "../../../services/axios";

type FileFields = { id: string; fileId?: string | null; fileName?: string | null; fileReady?: boolean | null; fileRefused?: boolean | null };
type StudyMaterial = FileFields & {
  title: string;
  description?: string | null;
  subjectName?: string | null;
  uploadedByName?: string | null;
  createdAt?: string | null;
};
type Syllabus = FileFields & {
  subjectName?: string | null;
  subjectCode?: string | null;
  academicSessionName?: string | null;
  contentText?: string | null;
};

type Props = { tenantId: string; endpoint: string; teacherLabel: string };

function useList<T>(endpoint: string, what: string) {
  const [rows, setRows] = useState<T[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ message: string; retry: boolean } | null>(null);
  const version = useRef(0);
  const load = useCallback(async () => {
    const current = ++version.current;
    setLoading(true);
    setError(null);
    try {
      const { data } = await api.get<T[]>(endpoint);
      if (current === version.current) setRows(Array.isArray(data) ? data : []);
    } catch (cause) {
      if (current !== version.current) return;
      const status = (cause as { response?: { status?: number } })?.response?.status;
      const denied = status === 401 || status === 403;
      setError({
        retry: !denied,
        message: denied
          ? `You don't have access to ${what}. Ask your school admin if you need it.`
          : `The ${what} could not be loaded. Check your connection and try again.`,
      });
    } finally {
      if (current === version.current) setLoading(false);
    }
  }, [endpoint, what]);
  useEffect(() => {
    void load();
    return () => { version.current += 1; };
  }, [load]);
  return { rows, loading, error, load };
}

function ListBody({ list, what, empty, children }: {
  list: { rows: unknown[]; loading: boolean; error: { message: string; retry: boolean } | null; load: () => Promise<void> };
  what: string;
  empty: ReactNode;
  children: ReactNode;
}) {
  if (list.loading) return (
    <div role="status" aria-busy="true" className="app-dashboard__data-status">
      <span className="sr-only">Loading {what}…</span>
      <SkeletonText lines={3} />
    </div>
  );
  if (list.error) return (
    <ErrorState title={`Could not load ${what}`} message={list.error.message}
      action={list.error.retry ? <Button size="sm" variant="secondary" onClick={() => void list.load()}>Retry</Button> : undefined} />
  );
  return <>{list.rows.length === 0 ? empty : children}</>;
}

/** The file of one row. No open button until the security check of the file has passed. */
function FileCell({ tenantId, item }: { tenantId: string; item: FileFields }) {
  const toast = useFeedback();
  const [busy, setBusy] = useState(false);
  if (!item.fileId) return <span className="app-hint">No file</span>;
  if (item.fileRefused) return <span className="app-hint">This file cannot be opened. Tell your teacher.</span>;
  if (!item.fileReady) return <Badge tone="neutral">Security check in progress</Badge>;

  async function download() {
    setBusy(true);
    try {
      const { data } = await api.get<Blob>(`/api/tenants/${tenantId}/files/${item.fileId}/download`, { responseType: "blob" });
      const url = URL.createObjectURL(data);
      const link = document.createElement("a");
      link.href = url;
      link.download = item.fileName || "file";
      link.click();
      URL.revokeObjectURL(url);
    } catch (cause) {
      toast.error(cause, { title: "Could not download the file" });
    } finally {
      setBusy(false);
    }
  }

  return (
    <Button size="sm" variant="secondary" busy={busy} disabled={busy} onClick={() => void download()}
      aria-label={`Download ${item.fileName || "file"}`}>
      Download
    </Button>
  );
}

export function StudyMaterialList({ tenantId, endpoint, teacherLabel }: Props) {
  const list = useList<StudyMaterial>(endpoint, "study material");
  return (
    <Panel title="Study material" description="Shared by your teachers, newest first.">
      <ListBody list={list} what="study material" empty={
        <EmptyState icon="book" title="No study material yet"
          description={`Files shared for your subjects will show here. Ask the ${teacherLabel} if you expected one.`} />
      }>
        <DataTable ariaLabel="Study material" headers={["Subject", "Title", "File"]} pageSize={10} showPageSize={false}>
          {list.rows.map((row) => (
            <tr key={row.id}>
              <td>{row.subjectName || "—"}</td>
              <td>
                <strong>{row.title}</strong>
                {row.description && <p className="app-note">{row.description}</p>}
                {row.uploadedByName && <p className="app-hint">Shared by {row.uploadedByName}</p>}
              </td>
              <td><FileCell tenantId={tenantId} item={row} /></td>
            </tr>
          ))}
        </DataTable>
      </ListBody>
    </Panel>
  );
}

export function SyllabusList({ tenantId, endpoint, teacherLabel }: Props) {
  const list = useList<Syllabus>(endpoint, "syllabus");
  return (
    <Panel title="Syllabus" description="What you will study in each subject.">
      <ListBody list={list} what="syllabus" empty={
        <EmptyState icon="book" title="No syllabus published yet"
          description={`It will show here once it is published. Ask the ${teacherLabel} for an update.`} />
      }>
        <DataTable ariaLabel="Syllabus" headers={["Subject", "Syllabus", "File"]} pageSize={10} showPageSize={false}>
          {list.rows.map((row) => (
            <tr key={row.id}>
              <td>
                <strong>{row.subjectName || "—"}</strong>
                {(row.subjectCode || row.academicSessionName) && (
                  <p className="app-hint">{[row.subjectCode, row.academicSessionName].filter(Boolean).join(" · ")}</p>
                )}
              </td>
              <td>{row.contentText ? <p className="app-card__body">{row.contentText}</p> : <span className="app-hint">See the file</span>}</td>
              <td><FileCell tenantId={tenantId} item={row} /></td>
            </tr>
          ))}
        </DataTable>
      </ListBody>
    </Panel>
  );
}
