import { Suspense, type ReactNode } from "react";
import { useSearchParams } from "react-router-dom";
import { Tabs } from "../design-system/components";
import { useTenantAccess } from "../features/profile/hooks/useTenantAccess";
import ActionGate from "./ActionGate";

export type HubTab = {
  id: string;
  label: string;
  /** The person sees this tab only when they hold at least one of these actions. */
  anyOf: readonly string[];
  element: ReactNode;
};

/**
 * One screen that groups related screens as tabs (for example Calendar + Weekly off). Each tab still shows
 * the original page, so nothing inside those pages changes. The tab lives in the address (?tab=...), so a
 * link or a bookmark opens the right one. Client-side hiding is for convenience only: every tab is also
 * wrapped in ActionGate and the server checks each action again.
 */
export default function SectionHub({ tabs, ariaLabel, allowSupportSession = true }: { tabs: HubTab[]; ariaLabel: string; allowSupportSession?: boolean }) {
  const { canAny } = useTenantAccess();
  const [params, setParams] = useSearchParams();
  const visible = tabs.filter((tab) => canAny(tab.anyOf));
  const requested = params.get("tab");
  const active = visible.find((tab) => tab.id === requested) ?? visible[0];
  if (!active) return null;
  return (
    <>
      {visible.length > 1 && (
        <div className="app-page" style={{ paddingBottom: 0 }}>
          <Tabs
            ariaLabel={ariaLabel}
            activeId={active.id}
            onChange={(id) => setParams({ tab: id }, { replace: true })}
            items={visible.map(({ id, label }) => ({ id, label }))}
          />
        </div>
      )}
      <ActionGate anyOf={active.anyOf} allowSupportSession={allowSupportSession}>
        <Suspense fallback={null}>{active.element}</Suspense>
      </ActionGate>
    </>
  );
}
