/** A placed design, as the server saves and draws it. Positions are millimetres, letter sizes are points. */
export type DesignItem = {
  id: string; type: "TEXT" | "DETAIL" | "PHOTO" | "LOGO" | "IMAGE" | "QR" | "BARCODE" | "SHAPE";
  name: string; x: number; y: number; w: number; h: number;
  [key: string]: unknown;
};
export type DesignSide = { fill?: string; gradient?: string[]; fileId?: string; elements: DesignItem[]; [key: string]: unknown };
export type Design = {
  version: 2; kind: DesignKind; page: { width: number; height: number; radius?: number };
  front: DesignSide; back: DesignSide | null; [key: string]: unknown;
};
export type DesignKind = "ID_CARD" | "CERTIFICATE";
export type SideName = "front" | "back";
export type DesignPart = { id: string; x: number; y: number; w: number; h: number; svg: string };
export type DesignPreview = { designJson: string; sides: { side: SideName; background: string; items: DesignPart[] }[] };
export type DesignField = { key: string; label: string; personal: boolean; sample?: string };
export type ReadyMadeDesign = { key: string; name: string; description: string; designJson: string; previewSvg: string };
/** logo: the school has one, has none, or has one that cannot be printed (an SVG file). */
export type DesignLibrary = { designs: ReadyMadeDesign[]; fields: DesignField[]; logo?: "READY" | "NONE" | "CANNOT_PRINT" };
export type SampleKind = "NORMAL" | "LONG_NAME" | "NO_PHOTO";
export type DesignRequest = {
  institutionId: string; kind: DesignKind; holderType?: string; certificateType?: string; layout?: string;
  designJson: string; sample?: SampleKind;
  /** Try the design with this real student or staff member. */
  personId?: string;
};
