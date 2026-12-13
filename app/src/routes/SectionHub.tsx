import { Suspense, useCallback, useRef, useState, type ReactNode } from "react";
import { useSearchParams } from "react-router-dom";
import { Tabs } from "../design-system/components";
import { HubTabsContext, type HubTabsSlot } from "../design-system/components/hubTabsContext";
import { useTenantAccess } from "../features/profile/hooks/useTenantAccess";
import ActionGate from "./ActionGate";

export type HubTab = {
  id: string;
  label: string;
  /** The person sees this tab only when they hold at least one of these actions. */
  anyOf?: readonly string[];
  /** Leave out anyOf to show the tab to every signed-in person. */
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
  const visible = tabs.filter((tab) => !tab.anyOf || canAny(tab.anyOf));
  const requested = params.get("tab");
  const active = visible.find((tab) => tab.id === requested) ?? visible[0];

  // The page inside claims the tab bar so it sits under its heading; with no heading, the hub shows it on top.
  // The ref answers claim() at once; the state re-renders the hub and tells the header it owns the tabs.
  const owner = useRef<symbol | null>(null);
  const [claimedBy, setClaimedBy] = useState<symbol | null>(null);
  const claimed = claimedBy !== null;
  const claim = useCallback((who: symbol) => {
    if (owner.current && owner.current !== who) return false;
    owner.current = who;
    setClaimedBy(who);
    return true;
  }, []);
  const release = useCallback((who: symbol) => {
    if (owner.current !== who) return;
    owner.current = null;
    setClaimedBy(null);
  }, []);

  const tabsNode = visible.length > 1 && active ? (
    <Tabs
      ariaLabel={ariaLabel}
      activeId={active.id}
      onChange={(id) => setParams({ tab: id }, { replace: true })}
      items={visible.map(({ id, label }) => ({ id, label }))}
    />
  ) : null;
  const slot: HubTabsSlot = { tabs: tabsNode, owner: claimedBy, claim, release };

  if (!active) return null;
  const page = <Suspense fallback={null}>{active.element}</Suspense>;
  return (
    <HubTabsContext.Provider value={tabsNode ? slot : null}>
      {tabsNode && !claimed && (
        <div className="app-page" style={{ paddingBottom: 0 }}>
          {tabsNode}
        </div>
      )}
      {active.anyOf ? (
        <ActionGate anyOf={active.anyOf} allowSupportSession={allowSupportSession}>
          {page}
        </ActionGate>
      ) : (
        page
      )}
    </HubTabsContext.Provider>
  );
}
