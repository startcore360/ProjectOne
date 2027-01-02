import type { DashCard } from "../../../dashboard/components/kit";
import { platformNotificationsApi, type PlatformBellNotification } from "../../api/platformNotificationsApi";
import { PLATFORM_PAGE_ACTIONS, usePlatformAccess } from "../../platformAccess";
import { DAY_MS, asList, isCard, sourceCard, useSource } from "./platformDash";

/** Figures every platform user may read: their own notifications and the pages their role opens. */
export function useFillerCards(needed: boolean, refreshKey: number): DashCard[] {
  const { canAny } = usePlatformAccess();
  // Only read when a role figure is missing.
  const notes = useSource<PlatformBellNotification[]>(needed, refreshKey, async () => asList(await platformNotificationsApi.list()));
  if (!needed) return [];
  const pages = Object.values(PLATFORM_PAGE_ACTIONS).filter((actions) => canAny(actions)).length;
  return [
    sourceCard(notes, { key: "unread", label: "Unread notifications", icon: "bell" }, (rows) => ({
      value: rows.filter((row) => !row.readAt).length, context: "Open the bell to read them",
    })),
    sourceCard(notes, { key: "week", label: "Notifications this week", icon: "clock" }, (rows) => ({
      value: rows.filter((row) => Date.now() - new Date(row.createdAt).getTime() <= 7 * DAY_MS).length, context: "Received in the last 7 days",
    })),
    sourceCard(notes, { key: "read", label: "Read notifications", icon: "check-circle" }, (rows) => ({
      value: rows.filter((row) => row.readAt).length, context: "Among your latest notifications",
    })),
    { key: "pages", label: "Pages you can open", value: pages, context: "Set by your role", icon: "shield" } as DashCard,
  ].filter(isCard);
}

/** Exactly four cards: the role's own figures in order, then the person's own ones. */
export function useFourCards(own: (DashCard | null)[], refreshKey: number) {
  const available = own.filter(isCard).slice(0, 4);
  const fillers = useFillerCards(available.length < 4, refreshKey);
  const cards = [...available, ...fillers].slice(0, 4);
  return { cards, loading: cards.some((card) => card.status === "loading") };
}
