import { useCallback, useEffect, useState } from "react";
import {
  Button,
  ErrorState,
  Notice,
  Panel,
  SkeletonTable,
  useReasonDialog,
} from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { staffService, type StaffOnboardingChecklistItem } from "../../api/staffService";
import { formatDay } from "../../lib/formatDate";
import "../../institutionAdmin.css";
import { humanizeCode } from "../../../../components/common/humanize";

export function StaffOnboardingChecklistPanel({
  tenantId,
  institutionId,
  staffId,
}: {
  tenantId: string;
  institutionId: string;
  staffId: string;
}) {
  const [items, setItems] = useState<StaffOnboardingChecklistItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [denied, setDenied] = useState(false);
  const { ask, dialog } = useReasonDialog();
  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    setDenied(false);
    try {
      setItems(await staffService.getOnboardingChecklist(tenantId, institutionId, staffId));
    } catch (e) {
      setDenied((e as { response?: { status?: number } })?.response?.status === 403);
      setError(getApiErrorMessage(e));
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId, staffId]);
  useEffect(() => {
    void load();
  }, [load]);
  const update = async (
    item: StaffOnboardingChecklistItem,
    status: "PENDING" | "DONE" | "WAIVED",
  ) => {
    let waivedReason: string | undefined;
    if (status === "WAIVED") {
      waivedReason =
        (await ask({
          title: "Waive this item",
          description: "The item is marked as not needed. The reason is kept in the staff record.",
          label: "Reason for waiving",
          confirmLabel: "Waive item",
        })) ?? undefined;
      if (!waivedReason) {
        setError("A reason is required before an item can be waived.");
        return;
      }
    }
    setSaving(item.itemId);
    setError("");
    setSuccess("");
    try {
      const updated = await staffService.updateOnboardingChecklistItem(
        tenantId,
        institutionId,
        staffId,
        item.itemId,
        { status, waivedReason },
      );
      setItems((old) => old.map((x) => (x.itemId === updated.itemId ? updated : x)));
      setSuccess(
        "The onboarding checklist was updated. Contact your Admin if the item status looks incorrect.",
      );
    } catch (e) {
      setDenied((e as { response?: { status?: number } })?.response?.status === 403);
      setError(getApiErrorMessage(e));
    } finally {
      setSaving(null);
    }
  };
  return (
    <>
      <Panel
        title="Staff onboarding checklist"
        description="Track documents and setup tasks for this staff member. Leave and salary items remain waiting until their setup is available."
      >
        {loading ? (
          <SkeletonTable rows={4} />
        ) : denied ? (
          <Notice tone="danger" inline>
            Access denied. Your role cannot view this staff checklist. Contact your Admin if you
            need access.
          </Notice>
        ) : error ? (
          <ErrorState
            title="The checklist could not load"
            message={error}
            action={
              <Button variant="secondary" onClick={() => void load()}>
                Retry
              </Button>
            }
          />
        ) : items.length === 0 ? (
          <Notice tone="info" inline>
            No checklist items are configured for this institution. Ask your Admin to set the
            checklist template.
          </Notice>
        ) : (
          <>
            {success && (
              <Notice tone="success" inline>
                {success}
              </Notice>
            )}
            <div className="ia-checklist">
              {items.map((item) => (
                <div key={item.itemId} className="ia-checklist__item">
                  <div>
                    <strong>{item.label}</strong>
                    <div className="ia-muted">
                      {humanizeCode(item.owner)} · {humanizeCode(item.displayStatus)}
                      {item.dueDate ? " · Due " + formatDay(item.dueDate) : ""}
                      {item.waivedReason ? " · Reason: " + item.waivedReason : ""}
                    </div>
                  </div>
                  <div className="ia-row">
                    <Button
                      size="sm"
                      variant="secondary"
                      disabled={!!saving}
                      busy={saving === item.itemId}
                      onClick={() => void update(item, "DONE")}
                    >
                      Done
                    </Button>
                    <Button
                      size="sm"
                      variant="tertiary"
                      disabled={!!saving}
                      onClick={() => void update(item, "WAIVED")}
                    >
                      Waive
                    </Button>
                  </div>
                </div>
              ))}
            </div>
          </>
        )}
      </Panel>
      {dialog}
    </>
  );
}
