import { useEffect, useState, type FormEvent } from "react";
import {
  Button,
  Notice,
  Panel,
  StatusBadge,
  DataTable,
  SearchBox,
} from "../../../../design-system/components";
import { ErrorState } from "../../../../components/feedback/ErrorState";
import { PageHeader } from "../../../../components/layout/PageHeader";
import { formatTimestamp, readErrorMessage, type FetchStatus } from "../common/types";
import api from "../../../../services/axios";
import {
  CreateIntegrationTypeModal,
  type CreateIntegrationTypeDraft,
} from "./CreateIntegrationTypeModal";
import {
  EditIntegrationTypeModal,
  type EditIntegrationTypeDraft,
  type IntegrationTypeItem,
  type IntegrationTypeStatusValue,
} from "./EditIntegrationTypeModal";

function parseProviders(value: string): string[] {
  return value
    .split(",")
    .map((p) => p.trim())
    .filter(Boolean);
}

export function IntegrationTypesView() {
  const [status, setStatus] = useState<FetchStatus>("loading");
  const [items, setItems] = useState<IntegrationTypeItem[]>([]);
  const [errorMessage, setErrorMessage] = useState("");
  const [query, setQuery] = useState("");
  const [message, setMessage] = useState("");

  const [showCreate, setShowCreate] = useState(false);
  const [createDraft, setCreateDraft] = useState<CreateIntegrationTypeDraft>({
    integrationTypeCode: "",
    description: "",
    allowedProviders: "",
  });
  const [createError, setCreateError] = useState("");
  const [creating, setCreating] = useState(false);

  const [editing, setEditing] = useState<IntegrationTypeItem | null>(null);
  const [editDraft, setEditDraft] = useState<EditIntegrationTypeDraft>({
    description: "",
    status: "ALLOWED" as IntegrationTypeStatusValue,
    allowedProviders: "",
  });
  const [editError, setEditError] = useState("");
  const [saving, setSaving] = useState(false);

  const load = () =>
    api
      .get("/platform/integration-types")
      .then((res) => {
        setItems(res.data ?? []);
        setStatus("success");
      })
      .catch((err) => {
        setErrorMessage(readErrorMessage(err, "Could not load integration types."));
        setStatus("error");
      });

  useEffect(() => {
    load();
  }, []);

  const search = query.trim().toLowerCase();
  const filtered = items.filter((i) =>
    (i.integrationTypeCode + i.description).toLowerCase().includes(search)
  );

  const emptyCreateDraft: CreateIntegrationTypeDraft = { integrationTypeCode: "", description: "", allowedProviders: "" };

  // Cancel (and the close button) throws away the typed values and any error.
  const closeCreate = () => {
    setShowCreate(false);
    setCreateDraft(emptyCreateDraft);
    setCreateError("");
  };

  const submitCreate = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!createDraft.integrationTypeCode.trim() || !createDraft.description.trim()) return;
    setCreateError("");
    setCreating(true);
    api
      .post("/platform/integration-types", {
        integrationTypeCode: createDraft.integrationTypeCode.trim(),
        description: createDraft.description.trim(),
        allowedProviders: parseProviders(createDraft.allowedProviders),
      })
      .then(() => {
        setShowCreate(false);
        setCreateDraft(emptyCreateDraft);
        setMessage("Integration type created.");
        return load();
      })
      .catch((err) => setCreateError(readErrorMessage(err, "Could not create integration type.")))
      .finally(() => setCreating(false));
  };

  const openEdit = (item: IntegrationTypeItem) => {
    setMessage("");
    setEditError("");
    setEditing(item);
    setEditDraft({
      description: item.description,
      status: item.status,
      allowedProviders: item.allowedProviders.join(", "),
    });
  };

  const submitEdit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!editing) return;
    // Spaces-only description is not a value: the modal shows the inline error, never send it.
    if (!editDraft.description.trim()) return;
    setEditError("");
    setSaving(true);
    api
      .patch(`/platform/integration-types/${editing.integrationTypeId}`, {
        description: editDraft.description.trim(),
        status: editDraft.status,
        allowedProviders: parseProviders(editDraft.allowedProviders),
      })
      .then(() => {
        setEditing(null);
        setMessage("Integration type updated.");
        return load();
      })
      .catch((err) => setEditError(readErrorMessage(err, "Could not update integration type.")))
      .finally(() => setSaving(false));
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Integrations"
        description="Manage the list of services that an institution can connect, such as SMS or payments. This page shows only the types of service. It never shows an institution’s own keys or settings."
        actions={
          <Button
            onClick={() => {
              setMessage("");
              setCreateError("");
              setShowCreate(true);
            }}
          >
            Add integration type
          </Button>
        }
      />
      {message && <Notice tone="success">{message}</Notice>}
      {status === "error" && (
        <ErrorState
          message={`Could not load integration types: ${errorMessage}`}
          action={<Button variant="secondary" onClick={() => void load()}>Retry</Button>}
        />
      )}
      <Panel title="Allowed integration types">
        <div className="app-toolbar">
          <SearchBox value={query} onChange={setQuery} placeholder="Search by code or description" />
        </div>
        <DataTable
          headers={["Code", "Description", "Status", "Allowed providers", "Updated", ""]}
          loading={status === "loading" && items.length === 0}
          loadingLabel="Loading integration types"
          empty={status !== "loading" && !filtered.length}
          emptyMessage={
            status === "error" ? "Integration types could not be loaded." : "No integration types defined yet."
          }
        >
            {filtered.map((item) => (
              <tr key={item.integrationTypeId}>
                <td>
                  <strong>{item.integrationTypeCode}</strong>
                </td>
                <td>{item.description}</td>
                <td>
                  <StatusBadge value={item.status === "ALLOWED" ? "Allowed" : "Disallowed"} />
                </td>
                <td>{item.allowedProviders.length ? item.allowedProviders.join(", ") : "—"}</td>
                <td>{formatTimestamp(item.updatedAt)}</td>
                <td>
                  <Button variant="secondary" size="sm" onClick={() => openEdit(item)}>
                    Edit
                  </Button>
                </td>
              </tr>
            ))}
        </DataTable>
      </Panel>

      <CreateIntegrationTypeModal
        isOpen={showCreate}
        onClose={closeCreate}
        onSubmit={submitCreate}
        createDraft={createDraft}
        setCreateDraft={setCreateDraft}
        creating={creating}
        createError={createError}
      />

      <EditIntegrationTypeModal
        isOpen={Boolean(editing)}
        onClose={() => setEditing(null)}
        onSubmit={submitEdit}
        editing={editing}
        editDraft={editDraft}
        setEditDraft={setEditDraft}
        saving={saving}
        editError={editError}
      />
    </div>
  );
}

// Export alias
export const IntegrationTypesPage = IntegrationTypesView;
