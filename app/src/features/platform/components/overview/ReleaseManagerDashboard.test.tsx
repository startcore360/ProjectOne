import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { ReleaseManagerDashboard } from "./ReleaseManagerDashboard";
import { platformOpsService } from "../../api/platformOpsService";

const access = vi.hoisted(() => ({ can: vi.fn<(action: string) => boolean>(), canAny: vi.fn<(actions: string[]) => boolean>(() => false) }));
vi.mock("../../platformAccess", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../platformAccess")>()),
  usePlatformAccess: () => access,
}));
vi.mock("../../api/platformNotificationsApi", () => ({ platformNotificationsApi: { list: vi.fn(async () => []) } }));
vi.mock("../../api/platformOpsService", () => ({ platformOpsService: { listReleases: vi.fn() } }));

const ops = vi.mocked(platformOpsService);
const renderDashboard = () => render(<MemoryRouter><ReleaseManagerDashboard /></MemoryRouter>);
const labels = () => Array.from(document.querySelectorAll(".kpi__label"), (node) => node.textContent);
const lastLink = "Deployed releases: 1. Open";
const release = (id: string, status: string, extra: Record<string, unknown> = {}) =>
  ({ releaseId: id, versionLabel: `v${id}`, status, isHotfix: false, createdAt: `2026-12-0${id}T10:00:00Z`, ...extra });

describe("ReleaseManagerDashboard", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    access.can.mockReturnValue(true);
    ops.listReleases.mockResolvedValue([
      release("1", "DEPLOYED", { deployedAt: "2026-12-02T10:00:00Z" }), release("2", "STAGING_TESTED"), release("3", "UPLOADED"),
    ] as never);
  });

  it("shows waiting releases and the last deployment, with no made-up trend", async () => {
    const { container } = renderDashboard();
    expect(await screen.findByRole("link", { name: lastLink })).toBeInTheDocument();
    expect(labels()).toEqual(["Waiting for staging test", "Ready to deploy", "Deployed releases", "Rolled back"]);
    expect(screen.getByText("Last: v1 on 2 Dec 2026")).toBeInTheDocument();
    expect(screen.getByText("Ready to deploy · added 2 Dec 2026")).toBeInTheDocument();
    expect(container.querySelector(".kpi__sparkline-wrap")).toBeNull();
  });

  it("retries when releases could not load", async () => {
    ops.listReleases.mockRejectedValueOnce(new Error("down"));
    renderDashboard();
    fireEvent.click(await screen.findByRole("button", { name: "Try again: Deployed releases" }));
    expect(await screen.findByRole("link", { name: lastLink })).toBeInTheDocument();
  });

  it("shows the person's own figures and makes no release call without the right", async () => {
    access.can.mockReturnValue(false);
    renderDashboard();
    expect(await screen.findByText("Pages you can open")).toBeInTheDocument();
    expect(labels()).toHaveLength(4);
    expect(ops.listReleases).not.toHaveBeenCalled();
  });
});
