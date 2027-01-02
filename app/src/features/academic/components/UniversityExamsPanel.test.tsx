import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import api from "../../../services/axios";
import { UniversityExamsPanel } from "./UniversityExamsPanel";

const toast = vi.hoisted(() => ({ success: vi.fn(), error: vi.fn() }));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), delete: vi.fn() },
}));
vi.mock("../../../hooks", async (orig) => ({
  ...(await orig<typeof import("../../../hooks")>()),
  feedback: toast,
}));

const exam = (status: string) => ({
  universityExamId: "u-1",
  name: "End exam",
  startDate: "2027-03-01",
  endDate: "2027-03-10",
  colleges: ["North", "South"].map((institutionName) => ({
    institutionId: institutionName,
    institutionName,
    examCycleId: `cy-${institutionName}`,
    status,
    paperCount: 1,
  })),
});

let status = "DRAFT";
const onChanged = vi.fn();

async function open() {
  render(<UniversityExamsPanel tenantId="t-1" onChanged={onChanged} />);
  await screen.findByText("End exam");
}

describe("Publishing a university exam", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    status = "DRAFT";
    vi.mocked(api.get).mockImplementation(async (url: string) =>
      url.endsWith("/options") ? { data: { colleges: [], courses: [] } } : { data: [exam(status)] },
    );
    vi.mocked(api.post).mockImplementation(async () => {
      status = "SCHEDULED";
      return { data: {} };
    });
  });

  it("asks first, says families will see the dates, and publishes", async () => {
    await open();
    fireEvent.click(screen.getByRole("button", { name: "Publish End exam for all colleges" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText(/will see the exam dates.*cannot be changed/)).toBeTruthy();
    expect(api.post).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole("button", { name: "Publish exam" }));
    await waitFor(() => expect(toast.success).toHaveBeenCalledWith('"End exam" was published.'));
    expect(api.post).toHaveBeenCalledWith("/api/tenants/t-1/academic/exams/university/u-1/publish");
    expect(onChanged).toHaveBeenCalled();
    await waitFor(() =>
      expect(screen.queryByRole("button", { name: /^Publish End exam/ })).toBeNull(),
    );
    expect(screen.queryByRole("button", { name: /^Delete End exam/ })).toBeNull();
  });

  it("does nothing when the question is cancelled", async () => {
    await open();
    fireEvent.click(screen.getByRole("button", { name: "Publish End exam for all colleges" }));
    fireEvent.click(
      within(await screen.findByRole("dialog")).getByRole("button", { name: "Cancel" }),
    );
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(api.post).not.toHaveBeenCalled();
  });

  it("shows why the server refused and keeps the button", async () => {
    vi.mocked(api.post).mockRejectedValue({
      isAxiosError: true,
      response: {
        status: 422,
        data: { error: "Nothing was published. Add at least one paper for: South." },
      },
    });
    await open();
    fireEvent.click(screen.getByRole("button", { name: "Publish End exam for all colleges" }));
    fireEvent.click(
      within(await screen.findByRole("dialog")).getByRole("button", { name: "Publish exam" }),
    );
    await waitFor(() =>
      expect(toast.error).toHaveBeenCalledWith(
        "Nothing was published. Add at least one paper for: South.",
      ),
    );
    expect(screen.getByRole("button", { name: "Publish End exam for all colleges" })).toBeTruthy();
  });

  it("offers no publish for a published exam", async () => {
    status = "SCHEDULED";
    await open();
    expect(screen.queryByRole("button", { name: /^Publish End exam/ })).toBeNull();
  });
});
