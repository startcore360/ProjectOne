import { useEffect, useState } from "react";
import { Button, EmptyState, Panel, SkeletonText, StatusBadge } from "../../../design-system/components";
import { designApi } from "./designApi";
import { svgAddress } from "./designModel";
import type { Design, DesignKind, DesignPreview } from "./designTypes";
import "./designer.css";

export type SavedDesign = {
  id: string; name: string; about: string; active: boolean;
  /** Empty for an older HTML certificate, which has no picture and cannot be opened on the design screen. */
  designJson: string; layout?: string; holderType?: string; certificateType?: string; version: number;
};
type Props = {
  tenantId: string; institutionId: string; kind: DesignKind; designs: SavedDesign[]; loading: boolean; busy: boolean;
  onNew: () => void; onEdit: (design: SavedDesign) => void; onCopy: (design: SavedDesign) => void; onSwitch: (design: SavedDesign) => void;
};

/** A small true picture of a saved design. The name beside it says what it is, so it is hidden from screen readers. */
function Thumb({ tenantId, institutionId, kind, design }: { tenantId: string; institutionId: string; kind: DesignKind; design: SavedDesign }) {
  const [preview, setPreview] = useState<DesignPreview | null>(null);
  const { designJson, layout, holderType, certificateType } = design;
  useEffect(() => {
    let on = true;
    designApi.preview(tenantId, { institutionId, kind, designJson, layout, holderType, certificateType })
      .then((result) => { if (on) setPreview(result); }).catch(() => { /* the row works without its picture */ });
    return () => { on = false; };
  }, [tenantId, institutionId, kind, designJson, layout, holderType, certificateType]);
  const front = preview?.sides[0];
  if (!preview || !front) return null;
  const { width, height } = (JSON.parse(preview.designJson) as Design).page;
  const part = (value: number, of: number) => `${(value / of) * 100}%`;
  return (
    <span className="saved-design__page" style={{ aspectRatio: `${width} / ${height}`, ...(width > height ? { width: "100%" } : { height: "100%" }) }}>
      <img src={svgAddress(front.background)} alt="" style={{ left: 0, top: 0, width: "100%", height: "100%" }} />
      {front.items.map((item) => <img key={item.id} src={svgAddress(item.svg)} alt="" style={{ left: part(item.x, width), top: part(item.y, height), width: part(item.w, width), height: part(item.h, height) }} />)}
    </span>
  );
}

export default function SavedDesigns({ tenantId, institutionId, kind, designs, loading, busy, onNew, onEdit, onCopy, onSwitch }: Props) {
  const card = kind === "ID_CARD";
  return (
    <Panel title={card ? "Card designs" : "Certificate designs"}
      description={card ? "Create your own design, or start from a ready one. No design skills needed." : "Create your own design, or start from a ready one. No design skills needed."}
      action={<Button size="sm" onClick={onNew} disabled={!institutionId}>Create a design</Button>}>
      <div className="app-panel__body">
        {!institutionId ? <EmptyState icon="file-text" title="Choose an institution" description="Each school or college has its own designs." />
          : loading && designs.length === 0 ? <SkeletonText lines={4} />
            : designs.length === 0 ? <EmptyState icon="file-text" title="No designs yet" description="Press Create a design. It takes about two minutes." action={<Button onClick={onNew}>Create a design</Button>} />
              : <ul className="saved-designs">
                {designs.map((design) => (
                  <li key={design.id} className="saved-design">
                    <span className="saved-design__art" aria-hidden="true">
                      {design.designJson ? <Thumb tenantId={tenantId} institutionId={institutionId} kind={kind} design={design} /> : <span>Older HTML design</span>}
                    </span>
                    <div className="saved-design__text"><p className="docs-item__title">{design.name}</p><p className="docs-item__meta">{design.about}</p>
                      <div><StatusBadge value={design.active ? "ACTIVE" : "INACTIVE"} label={design.active ? "In use" : "Switched off"} /></div></div>
                    <div className="studio-actions">
                      {design.designJson && <>
                        <Button size="sm" variant="secondary" disabled={busy} aria-label={`Change ${design.name}`} onClick={() => onEdit(design)}>Change</Button>
                        <Button size="sm" variant="secondary" disabled={busy} aria-label={`Copy ${design.name}`} onClick={() => onCopy(design)}>Copy</Button>
                      </>}
                      <Button size="sm" variant="tertiary" disabled={busy} aria-label={`${design.active ? "Switch off" : "Switch on"} ${design.name}`} onClick={() => onSwitch(design)}>{design.active ? "Switch off" : "Switch on"}</Button>
                    </div>
                  </li>
                ))}
              </ul>}
      </div>
    </Panel>
  );
}
