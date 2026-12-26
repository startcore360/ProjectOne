import { useEffect, useState } from "react";
import { Button, EmptyState, Notice, PageHeader, Panel } from "../../../design-system/components";
import { feedback, useConfirm } from "../../../hooks";
import { LOGO_ADMIN_ROLES } from "../../../routes/tenantRouteActions";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { reloadBranding } from "../../branding/useTenantBranding";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import "../../../components/common/PersonPhoto.css";

const MAX_BYTES = 512 * 1024;

/** The server keeps PNG only (an SVG cannot be printed on a card). A JPG or a large picture is turned into a smaller PNG here. */
async function asLogo(file: File): Promise<Blob> {
  if (file.type === "image/png" && file.size <= MAX_BYTES) return file;
  const picture = await createImageBitmap(file, { imageOrientation: "from-image" });
  try {
    for (const side of [800, 600, 400, 250]) {
      const scale = Math.min(1, side / Math.max(picture.width, picture.height));
      const canvas = document.createElement("canvas");
      canvas.width = Math.max(1, Math.round(picture.width * scale));
      canvas.height = Math.max(1, Math.round(picture.height * scale));
      canvas.getContext("2d")!.drawImage(picture, 0, 0, canvas.width, canvas.height);
      const png = await new Promise<Blob | null>((done) => canvas.toBlob(done, "image/png"));
      if (png && png.size <= MAX_BYTES) return png;
    }
  } finally {
    picture.close();
  }
  throw new Error("This picture is too large. Use a simpler or smaller picture.");
}

/** TPA-28: the School or College Admin adds, changes or removes the logo of their own school or college. */
export default function InstitutionLogoPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const { permissions } = useTenantAccess();
  const role = permissions?.activeRoleCode ?? "";
  const allowed = LOGO_ADMIN_ROLES.includes(role);
  const place = role === "COLLEGE_ADMIN" ? "college" : "school";
  const { confirm, dialog } = useConfirm();
  const [address, setAddress] = useState<string | null>(null);
  const [state, setState] = useState<"loading" | "ready" | "failed">("loading");
  const [work, setWork] = useState("");
  const [error, setError] = useState("");
  const [turn, setTurn] = useState(0);

  useEffect(() => {
    if (!tenantId || !allowed) return undefined;
    let on = true;
    let made = "";
    const load = async () => {
      setState("loading");
      try {
        const { data } = await api.get<{ hasLogo: boolean }>(`/tenants/${tenantId}/branding`);
        const picture = data.hasLogo
          ? (await api.get<Blob>(`/tenants/${tenantId}/branding/logo`, { responseType: "blob" })).data
          : null;
        if (!on) return;
        if (picture) made = URL.createObjectURL(picture);
        setAddress(made || null);
        setState("ready");
      } catch {
        if (on) setState("failed");
      }
    };
    void load();
    return () => {
      on = false;
      if (made) URL.revokeObjectURL(made);
    };
  }, [tenantId, allowed, turn]);

  async function change(label: string, done: string, failed: string, send: () => Promise<unknown>) {
    setWork(label);
    setError("");
    try {
      await send();
      feedback.success(done);
      reloadBranding(tenantId);
      setTurn((old) => old + 1);
    } catch (cause) {
      setError(feedback.formError(cause, failed));
    } finally {
      setWork("");
    }
  }

  function save(file: File) {
    if (!["image/png", "image/jpeg"].includes(file.type)) {
      setError("Use a PNG or JPG picture.");
      return;
    }
    void change("Checking and saving…", "Logo saved.", "The logo was not saved. Use a PNG or JPG picture and try again.", async () => {
      const form = new FormData();
      form.append("file", await asLogo(file), "logo.png");
      await api.post(`/tenants/${tenantId}/branding/logo`, form);
    });
  }

  async function remove() {
    const sure = await confirm({
      title: "Remove the logo?",
      message: `Everyone in your ${place} will see the first letters of its name instead. New ID cards and certificates will not have your logo.`,
      confirmLabel: "Remove logo",
      confirmTone: "danger",
    });
    if (!sure) return;
    await change("Removing…", "Logo removed.", "The logo was not removed. Try again.", () =>
      api.delete(`/tenants/${tenantId}/branding/logo`),
    );
  }

  if (!allowed) {
    return (
      <EmptyState variant="page" icon="shield" title="Only the Admin can change the logo"
        description="Ask your School Admin or College Admin to add or change it." />
    );
  }

  return (
    <div className="app-page">
      {dialog}
      <PageHeader title={place === "college" ? "College logo" : "School logo"}
        description={`Everyone in your ${place} sees this logo in the menu. It also prints on ID cards and certificates.`} />
      <Panel title="Logo">
        <div className="person-photo">
          <div className="person-photo__frame person-photo__frame--logo" aria-busy={state === "loading" || Boolean(work)}>
            {address && state !== "failed" ? (
              <img src={address} alt={`Logo of your ${place}`} />
            ) : (
              <span>{state === "loading" ? "Loading…" : state === "failed" ? "Did not load" : "No logo"}</span>
            )}
          </div>
          <div className="person-photo__text">
            {state === "failed" ? (
              <>
                <p>The logo could not be loaded.</p>
                <Button size="sm" variant="secondary" onClick={() => setTurn((old) => old + 1)}>Try again</Button>
              </>
            ) : (
              <>
                <p>{address ? "This is your logo now." : `Your ${place} has no logo yet.`}</p>
                <div className="person-photo__actions">
                  <div className="person-photo__upload">
                    <label className="eds-button eds-button--secondary eds-button--sm" htmlFor="institution-logo"
                      aria-disabled={Boolean(work) || state === "loading"}>
                      {work || (address ? "Change logo" : "Add logo")}
                    </label>
                    <input id="institution-logo" type="file" accept="image/png,image/jpeg"
                      disabled={Boolean(work) || state === "loading"}
                      onChange={(event) => {
                        const file = event.target.files?.[0];
                        event.target.value = "";
                        if (file) save(file);
                      }} />
                  </div>
                  {address && (
                    <Button size="sm" variant="tertiary" disabled={Boolean(work)} onClick={() => void remove()}>Remove</Button>
                  )}
                </div>
                <p className="eds-field__hint">PNG or JPG. A square PNG with a clear background looks best.</p>
              </>
            )}
            {error && <Notice tone="danger" inline>{error}</Notice>}
          </div>
        </div>
      </Panel>
    </div>
  );
}
