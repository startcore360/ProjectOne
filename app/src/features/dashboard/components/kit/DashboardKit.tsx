import { useEffect, useState, type ReactNode } from "react";
import { Link } from "react-router-dom";
import { Icon, type IconName } from "../../../../components/ui/Icon";
import { Button, EmptyState, ErrorState, Kpi, PageHeader, Panel, SkeletonCard, SkeletonText } from "../../../../design-system/components";
import { formatDay } from "../../../../utils/dateUtils";
import { campusOperationsApi } from "../../../campus-operations/api/campusOperationsApi";
import { selfServiceApi } from "../../../self-service/api/selfServiceApi";
import { ButtonLink } from "../ButtonLink";
import "./dashboardKit.css";

/**
 * The one dashboard look (user decision 25 Dec 2026): every role uses these parts, in this order -
 * DashboardShell > DashboardHero > KpiRow > two columns (WorkList + NoticesPanel) > ShortcutGrid.
 * Only the content changes per role, so switching role never feels like another application.
 */
export type DashTone = "neutral" | "urgent" | "warning" | "good" | "info";

export type DashCard = {
  key: string;
  label: string;
  value: string | number;
  context?: string;
  icon: IconName;
  /** Where the figure comes from. Leave out when the person has no page to open. */
  to?: string;
  tone?: DashTone;
  /** [value, max, accessible label] */
  progress?: [number, number, string];
  status?: "ready" | "loading" | "error";
  onRetry?: () => void;
};

export type WorkItem = {
  key: string;
  icon: IconName;
  title: string;
  detail?: string;
  to?: string;
  action?: string;
  tone?: DashTone;
  /** A button of its own at the end of the row, for work that is not a page to open. */
  control?: ReactNode;
};

export type Shortcut = { label: string; description: string; to: string };

export interface DashboardShellProps {
  title: ReactNode;
  /** Role or class name. Today's date is added after it. */
  subtitle: string;
  onRefresh?: () => void;
  refreshing?: boolean;
  /** When the figures were read; shown as "Updated 10:42". */
  updatedAt?: Date | null;
  actions?: ReactNode;
  /** "student" adds the brighter student look; the structure stays the same. */
  variant?: "default" | "student";
  children: ReactNode;
}

export function DashboardShell({ title, subtitle, onRefresh, refreshing = false, updatedAt, actions, variant = "default", children }: DashboardShellProps) {
  const today = new Date().toLocaleDateString("en-GB", { weekday: "long", day: "numeric", month: "long", year: "numeric" });
  return (
    <div className={variant === "student" ? "app-dashboard app-page dash dash--student" : "app-dashboard app-page dash"}>
      <PageHeader
        title={title}
        description={`${subtitle} · ${today}`}
        actions={(actions || onRefresh || updatedAt) ? (
          <div className="dash__actions">
            {updatedAt && <span className="dash__updated">Updated {updatedAt.toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" })}</span>}
            {actions}
            {onRefresh && (
              <Button variant="tertiary" size="sm" onClick={onRefresh} disabled={refreshing} aria-label="Refresh dashboard" title="Refresh">
                <Icon name="refresh" size={16} spin={refreshing} />
              </Button>
            )}
          </div>
        ) : undefined}
      />
      {children}
    </div>
  );
}

export interface DashboardHeroProps { kicker: string; title: string; text: string; to?: string; action?: string }

/** One message and one action: the single most important thing for this person now (D9 P9). */
export function DashboardHero({ kicker, title, text, to, action }: DashboardHeroProps) {
  return (
    <section className="hero" aria-label={kicker}>
      <div>
        <p className="kicker">{kicker}</p>
        <h2 className="hero__title">{title}</h2>
        <p>{text}</p>
        {to && action && <Link className="hero__cta" to={to}>{action}<Icon name="send" size={16} /></Link>}
      </div>
      <div className="hero__art" aria-hidden="true"><span className="halo" /><span className="leaf" /><span className="star" /></div>
    </section>
  );
}

/** Exactly four cards, most important first (user decision 25 Dec). The caller fills gaps with real figures; never pass a card the person may not see. */
export function KpiRow({ cards, loading = false }: { cards: DashCard[]; loading?: boolean }) {
  if (loading) {
    return <div className="kpi-grid" role="status" aria-busy="true" aria-label="Loading dashboard figures">{Array.from({ length: 4 }, (_, index) => <SkeletonCard key={index} />)}</div>;
  }
  if (cards.length === 0) return null;
  return (
    <div className="kpi-grid">
      {cards.slice(0, 4).map((card) => {
        const failed = card.status === "error";
        const waiting = card.status === "loading";
        const value = failed || waiting ? "—" : card.value;
        const context = failed ? "Could not load this." : waiting ? "Loading…" : card.context;
        const tile = <Kpi label={card.label} value={value} context={context} icon={card.icon} progress={failed || waiting ? undefined : card.progress} showSparkline={false} />;
        return (
          <article key={card.key} data-tone={card.tone ?? "neutral"} className={failed && card.onRetry ? "app-dashboard__metric app-dashboard__metric--retry" : "app-dashboard__metric"}>
            {card.to
              ? <Link to={card.to} className="app-dashboard__metric-link" aria-label={`${card.label}: ${value}. Open`}>{tile}</Link>
              : <div className="app-dashboard__metric-link">{tile}</div>}
            {failed && card.onRetry && (
              <button type="button" className="app-dashboard__metric-retry" onClick={card.onRetry} aria-label={`Try again: ${card.label}`} title="Try again">
                <Icon name="refresh" size={16} />
              </button>
            )}
          </article>
        );
      })}
    </div>
  );
}

export interface WorkListProps {
  title: string;
  description?: string;
  items: WorkItem[];
  loading?: boolean;
  error?: string | null;
  onRetry?: () => void;
  emptyTitle?: string;
  emptyText?: string;
  /** Link in the panel header. Name the destination ("All approvals"), never "View more". */
  link?: { label: string; to: string };
}

/** A panel of rows: icon, what it is, one line of detail, one action. */
export function WorkList({ title, description, items, loading = false, error, onRetry, emptyTitle = "Nothing waiting for you", emptyText = "New work will appear here.", link }: WorkListProps) {
  return (
    <Panel title={title} description={description} action={link ? <ButtonLink variant="tertiary" to={link.to}>{link.label}</ButtonLink> : undefined}>
      <div className="app-panel__body">
        {loading && <div role="status" aria-busy="true"><span className="sr-only">Loading {title}</span><SkeletonText lines={4} /></div>}
        {!loading && error && <ErrorState title="Could not load this" message={error} action={onRetry ? <Button size="sm" variant="secondary" onClick={onRetry}>Try again</Button> : undefined} />}
        {!loading && !error && items.length === 0 && <EmptyState title={emptyTitle} description={emptyText} icon="check-circle" />}
        {!loading && !error && items.length > 0 && (
          <ul className="dash-list">
            {items.map((item) => (
              <li key={item.key} className="dash-list__row" data-tone={item.tone ?? "neutral"}>
                <span className="dash-list__icon" aria-hidden="true"><Icon name={item.icon} size={18} /></span>
                <span className="dash-list__body"><strong>{item.title}</strong>{item.detail && <small>{item.detail}</small>}</span>
                {item.to && <ButtonLink to={item.to} aria-label={`${item.action ?? "Open"}: ${item.title}`}>{item.action ?? "Open"}</ButtonLink>}
                {item.control}
              </li>
            ))}
          </ul>
        )}
      </div>
    </Panel>
  );
}

/** Two equal columns on a laptop, one on a phone. */
export function DashColumns({ children }: { children: ReactNode }) {
  return <div className="app-two-col dash-columns">{children}</div>;
}

export function ShortcutGrid({ items, title = "Quick actions", description = "Start the work you do most often" }: { items: Shortcut[]; title?: string; description?: string }) {
  if (items.length === 0) return null;
  return (
    <Panel title={title} description={description}>
      <div className="app-action-grid">
        {items.map((item) => (
          <Link key={item.to} to={item.to} className="app-action-tile">
            <span className="app-action-tile__label">{item.label}</span>
            <span className="app-action-tile__desc">{item.description}</span>
          </Link>
        ))}
      </div>
    </Panel>
  );
}

type NoticeState = { key: string; items: WorkItem[]; error: boolean };

/** The three newest published notices. The server already limits them to the person's own audience. */
/** Parents may not read the notice board list; for them the signed-in person's own list is used. */
async function publishedNotices(tenantId: string, institutionId: string) {
  try {
    return await campusOperationsApi.notices(tenantId, institutionId);
  } catch (failure) {
    if ((failure as { response?: { status?: number } }).response?.status !== 403) throw failure;
    const own = await selfServiceApi.getNotices(tenantId);
    return own
      .filter((notice) => !notice.institutionId || notice.institutionId === institutionId)
      .map((notice) => ({ notice_id: notice.noticeId, title: notice.title, status: "PUBLISHED", published_at: notice.publishedAt ?? "" }));
  }
}

export function NoticesPanel({ tenantId, institutionId, refreshKey = 0, title = "Latest notices", linkTo = "/notices" }: {
  tenantId: string; institutionId: string; refreshKey?: number; title?: string; linkTo?: string | null;
}) {
  const [retry, setRetry] = useState(0);
  const [state, setState] = useState<NoticeState | null>(null);
  const key = `${tenantId}:${institutionId}:${refreshKey}:${retry}`;
  useEffect(() => {
    if (!tenantId || !institutionId) return undefined;
    let active = true;
    publishedNotices(tenantId, institutionId).then((rows) => {
      if (!active) return;
      const items = (Array.isArray(rows) ? rows : [])
        .filter((notice) => notice.status === "PUBLISHED")
        .sort((a, b) => String(b.published_at).localeCompare(String(a.published_at)))
        .slice(0, 3)
        .map((notice): WorkItem => ({
          key: notice.notice_id, icon: "bell", title: notice.title,
          detail: notice.published_at ? formatDay(notice.published_at.slice(0, 10)) : undefined,
        }));
      setState({ key, items, error: false });
    }).catch(() => { if (active) setState({ key, items: [], error: true }); });
    return () => { active = false; };
  }, [tenantId, institutionId, key]);
  const waiting = Boolean(tenantId && institutionId) && state === null;
  return (
    <WorkList title={title} description="News from your institution" items={state?.items ?? []} loading={waiting}
      error={state?.error ? "Notices could not be loaded. Try again." : null} onRetry={() => setRetry((value) => value + 1)}
      emptyTitle="No notices yet" emptyText="Published notices will appear here."
      link={linkTo ? { label: "All notices", to: linkTo } : undefined} />
  );
}
