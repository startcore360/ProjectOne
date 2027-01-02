import { useCallback, useEffect, useRef, useState } from "react";
import type { DashCard } from "../../../dashboard/components/kit";
import type { SupportTicketItem } from "../../api/platformOpsService";
import { platformTenantService, type TenantItem } from "../../api/platformTenantService";

export type Source<T> = {
  status: "loading" | "ready" | "error" | "denied";
  data?: T;
  busy: boolean;
  retry: () => void;
};

/** One data source: called only when permitted, fails on its own, keeps old data while refreshing. */
export function useSource<T>(permitted: boolean, refreshKey: number, fetcher: () => Promise<T>): Source<T> {
  const fetcherRef = useRef(fetcher);
  useEffect(() => { fetcherRef.current = fetcher; });
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<{ key: string; data?: T; failed: boolean } | null>(null);
  const key = `${refreshKey}:${attempt}`;
  useEffect(() => {
    if (!permitted) return undefined;
    let active = true;
    Promise.resolve()
      .then(() => fetcherRef.current())
      .then(
        (data) => { if (active) setResult({ key, data, failed: false }); },
        () => { if (active) setResult({ key, failed: true }); },
      );
    return () => { active = false; };
  }, [permitted, key]);
  const retry = useCallback(() => setAttempt((value) => value + 1), []);
  const current = result?.key === key;
  const status = !permitted ? "denied"
    : !result || (!current && result.failed) ? "loading"
      : result.failed ? "error" : "ready";
  return { status, data: result?.data, busy: permitted && !current, retry };
}

export function useRefresh() {
  const [state, setState] = useState(() => ({ key: 0, at: new Date() }));
  const refresh = useCallback(() => setState((old) => ({ key: old.key + 1, at: new Date() })), []);
  return { refreshKey: state.key, updatedAt: state.at, refresh };
}

/** A card for one source, or null when the person may not see it. */
export function sourceCard<T>(
  source: Source<T>,
  base: Omit<DashCard, "value" | "status" | "onRetry">,
  read: (data: T) => Partial<DashCard> & { value: string | number },
): DashCard | null {
  if (source.status === "denied") return null;
  if (source.status !== "ready") return { ...base, value: "", status: source.status, onRetry: source.retry };
  return { ...base, ...read(source.data as T) };
}

export const isCard = (card: DashCard | null): card is DashCard => card !== null;

/** Loading, error and retry for one list built from several sources. */
export function listState(sources: Source<unknown>[], itemCount: number) {
  const allowed = sources.filter((source) => source.status !== "denied");
  const failed = allowed.filter((source) => source.status === "error");
  return {
    loading: allowed.some((source) => source.status === "loading"),
    failed: failed.length > 0,
    // Never say "nothing waiting" when part of the list could not be read.
    error: failed.length > 0 && itemCount === 0 ? "Some of this list could not be loaded." : null,
    onRetry: () => failed.forEach((source) => source.retry()),
  };
}

export const DAY_MS = 86_400_000;

export const plural = (count: number, one: string, many: string) => `${count} ${count === 1 ? one : many}`;

export function money(amount: number, currency = "INR") {
  const text = Number(amount).toLocaleString("en-IN");
  return currency === "INR" ? `₹${text}` : `${currency} ${text}`;
}

export const oldestFirst = <T extends { createdAt?: string }>(rows: T[]) =>
  [...rows].sort((a, b) => String(a.createdAt ?? "").localeCompare(String(b.createdAt ?? "")));

export const asList = <T>(rows: T[] | null | undefined): T[] => (Array.isArray(rows) ? rows : []);

export const isOpenTicket = (ticket: SupportTicketItem) => ticket.status !== "RESOLVED" && ticket.status !== "CLOSED";

export const isEscalated = (ticket: SupportTicketItem) =>
  isOpenTicket(ticket) && (ticket.status === "ESCALATED" || Boolean(ticket.escalatedAt));

export async function getAllTenants(): Promise<TenantItem[]> {
  const all: TenantItem[] = [];
  for (let page = 0; ; page += 1) {
    const response = await platformTenantService.getTenants(page, 200);
    const rows = response.data.items ?? [];
    all.push(...rows);
    if (rows.length < 200) return all;
  }
}
