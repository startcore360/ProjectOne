import { createContext } from "react";
import type { ReactNode } from "react";

/**
 * A tabbed hub (SectionHub) hands its tab bar to the page inside it, so the tabs sit right under that
 * page's heading. The first PageHeader that claims the tabs draws them; if no page header does, the
 * hub draws them itself at the top.
 */
export type HubTabsSlot = {
  tabs: ReactNode;
  /** The page header that currently draws the tabs, if any. */
  owner: symbol | null;
  claim: (owner: symbol) => boolean;
  release: (owner: symbol) => void;
};

export const HubTabsContext = createContext<HubTabsSlot | null>(null);
