import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { DashboardShell, KpiRow, NoticesPanel, WorkList, type DashCard } from "./index";

const notices = vi.hoisted(() => vi.fn());
vi.mock("../../../campus-operations/api/campusOperationsApi", () => ({ campusOperationsApi: { notices } }));
const ownNotices = vi.hoisted(() => vi.fn());
vi.mock("../../../self-service/api/selfServiceApi", () => ({ selfServiceApi: { getNotices: ownNotices } }));
const show = (ui: React.ReactNode) => render(<MemoryRouter>{ui}</MemoryRouter>);
const card = (n: number, extra: Partial<DashCard> = {}): DashCard => ({ key: `c${n}`, label: `Card ${n}`, value: n, icon: "chart", ...extra });

describe("dashboard kit", () => {
  beforeEach(() => { notices.mockReset(); });

  it("shows at most four cards, in the order given", () => {
    show(<KpiRow cards={[1, 2, 3, 4, 5].map((n) => card(n))} />);
    expect(screen.getAllByRole("article").map((item) => item.querySelector(".kpi__label")?.textContent)).toEqual(["Card 1", "Card 2", "Card 3", "Card 4"]);
  });

  it("does not show a figure that failed to load, and offers a retry", async () => {
    const onRetry = vi.fn();
    show(<KpiRow cards={[card(7, { status: "error", onRetry })]} />);
    expect(screen.queryByText("7")).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Try again: Card 7" }));
    expect(onRetry).toHaveBeenCalledOnce();
  });

  it("names the destination of each work row", () => {
    show(<WorkList title="To do" items={[{ key: "a", icon: "clock", title: "3 leave requests", to: "/approvals", action: "Review" }]} />);
    expect(screen.getByRole("link", { name: "Review: 3 leave requests" })).toHaveAttribute("href", "/approvals");
  });

  it("lists only published notices, newest first", async () => {
    notices.mockResolvedValue([
      { notice_id: "1", title: "Old", status: "PUBLISHED", published_at: "2026-12-01T08:00:00Z" },
      { notice_id: "2", title: "Draft", status: "DRAFT", published_at: null },
      { notice_id: "3", title: "New", status: "PUBLISHED", published_at: "2026-12-20T08:00:00Z" },
    ]);
    show(<NoticesPanel tenantId="t" institutionId="i" />);
    await waitFor(() => expect(screen.getByText("New")).toBeInTheDocument());
    expect(screen.queryByText("Draft")).not.toBeInTheDocument();
    expect(screen.getAllByRole("listitem")[0]).toHaveTextContent("New");
  });

  it("says when notices could not be loaded instead of showing an empty list", async () => {
    notices.mockImplementation(async () => { throw new Error("down"); });
    show(<NoticesPanel tenantId="t" institutionId="i" />);
    expect(await screen.findByText("Notices could not be loaded. Try again.")).toBeInTheDocument();
  });

  it("TCH-05: a parent refused the board list still sees their own notices", async () => {
    notices.mockImplementation(async () => { throw { response: { status: 403 } }; });
    ownNotices.mockResolvedValue([
      { noticeId: "1", title: "Sports day", institutionId: "i", publishedAt: "2026-12-20T08:00:00Z" },
      { noticeId: "2", title: "Other school", institutionId: "other", publishedAt: "2026-12-20T08:00:00Z" },
    ]);
    show(<NoticesPanel tenantId="t" institutionId="i" />);
    expect(await screen.findByText("Sports day")).toBeInTheDocument();
    expect(screen.queryByText("Other school")).not.toBeInTheDocument();
  });

  it("uses the same shell for students, with the student look added", () => {
    const { container } = show(<DashboardShell title="Hi" subtitle="Student" variant="student"><p>x</p></DashboardShell>);
    expect(container.querySelector(".dash.dash--student")).toBeInTheDocument();
  });
});
