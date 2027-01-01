import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { platformOpsService, type ReleaseItem } from "../../api/platformOpsService";
import { ReleasesView } from "./ReleasesView";

const access = { role: "PRODUCT_OWNER" as string | null };
vi.mock("../../platformAccess", () => ({
  usePlatformAccess: () => ({ role: access.role, can: () => true }),
}));

vi.mock("../../api/platformOpsService", () => ({
  platformOpsService: {
    listReleases: vi.fn(),
    createRelease: vi.fn(),
    updateRelease: vi.fn(),
    transitionRelease: vi.fn(),
    scheduleRelease: vi.fn(),
  },
}));

const svc = vi.mocked(platformOpsService);

const staged: ReleaseItem = {
  releaseId: "r1",
  versionLabel: "v4.2.0",
  releaseNotes: "Fixes",
  isHotfix: false,
  status: "STAGING_TESTED",
  schemaVersion: "V42__fixes",
  createdAt: "2026-11-01T00:00:00Z",
  scheduledAt: null,
};

describe("ReleasesView", () => {
  afterEach(cleanup);
  beforeEach(() => {
    vi.clearAllMocks();
    access.role = "PRODUCT_OWNER";
    svc.listReleases.mockResolvedValue([staged]);
  });

  it("Product Owner deploys now with a reason from the deploy modal", async () => {
    svc.transitionRelease.mockResolvedValue({ ...staged, status: "DEPLOYED" });
    render(<ReleasesView />);
    fireEvent.click(await screen.findByRole("button", { name: "Deploy" }));
    const dialog = await screen.findByRole("dialog");

    fireEvent.click(within(dialog).getByRole("button", { name: "Deploy now" }));
    expect(await within(dialog).findByText(/why this release must be deployed now/i)).toBeTruthy();
    expect(svc.transitionRelease).not.toHaveBeenCalled();

    fireEvent.change(within(dialog).getByLabelText(/Reason for deploying now/), { target: { value: "  Urgent fix  " } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Deploy now" }));
    await waitFor(() => expect(svc.transitionRelease).toHaveBeenCalledWith("r1", "DEPLOYED", "Urgent fix"));
  });

  it("schedules a deployment time in the future", async () => {
    access.role = "RELEASE_MANAGER";
    svc.scheduleRelease.mockResolvedValue(staged);
    render(<ReleasesView />);
    fireEvent.click(await screen.findByRole("button", { name: "Deploy" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText(/Only the Product Owner can deploy before the planned time/)).toBeTruthy();

    fireEvent.change(within(dialog).getByLabelText(/Deployment date and time/), { target: { value: "2099-01-01T10:00" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save schedule" }));
    await waitFor(() => expect(svc.scheduleRelease).toHaveBeenCalledWith("r1", new Date("2099-01-01T10:00").toISOString()));
  });

  it("shows inline errors for spaces-only fields and Cancel resets the create form", async () => {
    render(<ReleasesView />);
    fireEvent.click(await screen.findByRole("button", { name: "Create New Release" }));
    let dialog = await screen.findByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Version Label/), { target: { value: "   " } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save Release" }));
    expect(await within(dialog).findByText("Enter a version label.")).toBeTruthy();
    expect(svc.createRelease).not.toHaveBeenCalled();

    fireEvent.change(within(dialog).getByLabelText(/Version Label/), { target: { value: "v9" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Cancel" }));
    fireEvent.click(screen.getByRole("button", { name: "Create New Release" }));
    dialog = await screen.findByRole("dialog");
    expect((within(dialog).getByLabelText(/Version Label/) as HTMLInputElement).value).toBe("");
    expect(within(dialog).queryByText("Enter a version label.")).toBeNull();
  });

  it("search ignores leading and trailing spaces", async () => {
    render(<ReleasesView />);
    await screen.findByText("v4.2.0");
    fireEvent.change(screen.getByPlaceholderText(/Search version/), { target: { value: "  v4.2  " } });
    expect(screen.getByText("v4.2.0")).toBeTruthy();
  });

  it("PL-05: asks before rolling back a release", async () => {
    svc.listReleases.mockResolvedValue([{ ...staged, status: "DEPLOYED" }]);
    svc.transitionRelease.mockResolvedValue({ ...staged, status: "ROLLED_BACK" });
    render(<ReleasesView />);
    fireEvent.click(await screen.findByRole("button", { name: "Rollback" }));
    expect(screen.getByText("Roll back release v4.2.0?")).toBeTruthy();
    expect(svc.transitionRelease).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Roll back release" }));
    await waitFor(() => expect(svc.transitionRelease).toHaveBeenCalledWith("r1", "ROLLED_BACK"));
  });
});
