import { SkeletonText } from "../../../design-system/components";

/** Placeholder lines for a block that is loading. Screen readers hear the label. */
export function LoadingBlock({ label, lines = 3 }: { label: string; lines?: number }) {
  return (
    <div role="status" aria-busy="true">
      <span className="sr-only">{label}</span>
      <SkeletonText lines={lines} />
    </div>
  );
}
