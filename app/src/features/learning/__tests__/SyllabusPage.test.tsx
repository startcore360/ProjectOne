import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import SyllabusPage from "../pages/SyllabusPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn() }));
vi.mock("../../../services/axios", () => ({
  default: { get: mocks.get, post: mocks.post, put: mocks.put },
}));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (pick: (state: unknown) => unknown) =>
    pick({ auth: { user: { id: "me", tenantId: "t1" } } }),
}));
vi.mock("../../institution-admin/components/InstitutionPicker", async () => {
  const { useEffect } = await import("react");
  return {
    InstitutionPicker: ({ onChange }: { onChange: (id: string) => void }) => {
      useEffect(() => onChange("i1"), [onChange]);
      return null;
    },
  };
});
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useInstitutions: () => ({ institutions: [], loading: false, error: null, reload: vi.fn() }),
}));
const row = (over = {}) => ({
  id: "s1",
  subjectId: "sub1",
  subjectName: "Physics",
  subjectCode: "PHY",
  academicSessionId: null,
  academicSessionName: null,
  versionNo: 1,
  contentText: "Unit 1: Motion",
  fileId: null,
  fileName: null,
  fileReady: null,
  status: "DRAFT",
  updatedAt: "2026-12-01T10:00:00Z",
  version: 3,
  ...over,
});
const full = (items: unknown[], canManage = true) => ({
  items,
  canManage,
  canOpen: true,
  subjects: canManage ? [{ subjectId: "sub1", subjectName: "Physics", subjectCode: "PHY" }] : [],
  years: canManage ? [{ academicSessionId: "y1", sessionLabel: "2026-27" }] : [],
});
const httpError = (status: number, data: object = {}) =>
  Object.assign(new Error("x"), { isAxiosError: true, response: { status, data } });
function serve(list: unknown) {
  mocks.get.mockImplementation(() =>
    list instanceof Error ? Promise.reject(list) : Promise.resolve({ data: list }),
  );
}

describe("SyllabusPage", () => {
  beforeEach(() => vi.clearAllMocks());

  it("lists versions and shows one to read", async () => {
    serve(full([row({ status: "SUPERSEDED" })]));
    render(<SyllabusPage />);
    expect((await screen.findAllByText("Replaced")).length).toBeGreaterThan(0);
    fireEvent.click(screen.getAllByRole("button", { name: "View Physics version 1" })[0]);
    expect(within(screen.getByRole("dialog")).getByText("Unit 1: Motion")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^(Edit|Publish) / })).not.toBeInTheDocument();
  });

  it("hides new, edit and publish without the right", async () => {
    serve(full([row({ status: "PUBLISHED" })], false));
    render(<SyllabusPage />);
    await screen.findAllByRole("button", { name: "View Physics version 1" });
    expect(screen.queryByRole("button", { name: "New draft" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^(Edit|Publish) / })).not.toBeInTheDocument();
  });

  it("shows the empty state", async () => {
    serve(full([], false));
    render(<SyllabusPage />);
    expect(await screen.findByText("No syllabus has been published yet.")).toBeInTheDocument();
  });

  it("shows a load error and tries again", async () => {
    serve(httpError(500));
    render(<SyllabusPage />);
    expect(await screen.findByText("Syllabus could not be loaded")).toBeInTheDocument();
    serve(full([row()]));
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(
      (await screen.findAllByRole("button", { name: "View Physics version 1" })).length,
    ).toBeGreaterThan(0);
  });

  it("says so when the list is refused", async () => {
    serve(httpError(403));
    render(<SyllabusPage />);
    expect(await screen.findByText("You can't do this")).toBeInTheDocument();
  });

  it("asks for a subject and some content before saving", async () => {
    serve(full([]));
    render(<SyllabusPage />);
    fireEvent.click(await screen.findByRole("button", { name: "New draft" }));
    expect(await screen.findByRole("option", { name: "2026-27" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "2025-26" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    expect(screen.getByText("Choose a subject.")).toBeInTheDocument();
    expect(screen.getByText("Write the syllabus or attach a file.")).toBeInTheDocument();
    expect(mocks.post).not.toHaveBeenCalled();
  });

  it("says when a file was refused by the security check", async () => {
    serve(full([row({ fileId: "f1", fileName: "phy.pdf", fileReady: false, fileRefused: true })]));
    render(<SyllabusPage />);
    fireEvent.click((await screen.findAllByRole("button", { name: "View Physics version 1" }))[0]);
    expect(screen.getByText(/refused by the security check/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Open file" })).not.toBeInTheDocument();
  });

  it("creates a draft with a file", async () => {
    serve(full([]));
    mocks.post.mockImplementation((url: string) =>
      Promise.resolve({ data: url.endsWith("/files") ? { fileId: "f9" } : {} }),
    );
    render(<SyllabusPage />);
    fireEvent.click(await screen.findByRole("button", { name: "New draft" }));
    fireEvent.change(screen.getByLabelText(/^Subject/), { target: { value: "sub1" } });
    fireEvent.change(screen.getByLabelText(/^Academic year/), { target: { value: "y1" } });
    fireEvent.change(screen.getByLabelText(/^File/), {
      target: { files: [new File(["x"], "phy.pdf")] },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledTimes(2));
    expect((mocks.post.mock.calls[0][1] as FormData).get("purpose")).toBe("SYLLABUS");
    expect(mocks.post.mock.calls[1]).toEqual([
      "/api/tenants/t1/syllabi",
      {
        institutionId: "i1",
        subjectId: "sub1",
        academicSessionId: "y1",
        contentText: "",
        fileId: "f9",
      },
    ]);
  });

  it("edits a draft, keeping its file, with the version", async () => {
    serve(full([row({ fileId: "f1", fileName: "phy.pdf", fileReady: true })]));
    mocks.put.mockResolvedValue({ data: {} });
    render(<SyllabusPage />);
    fireEvent.click((await screen.findAllByRole("button", { name: "Edit Physics version 1" }))[0]);
    fireEvent.change(screen.getByLabelText(/^Syllabus text/), { target: { value: "Unit 2" } });
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    await waitFor(() =>
      expect(mocks.put).toHaveBeenCalledWith(
        "/api/tenants/t1/syllabi/s1",
        { contentText: "Unit 2", fileId: "f1" },
        { headers: { "If-Match": '"3"' } },
      ),
    );
  });

  it("shows the server's reason when a save is refused", async () => {
    serve(full([row()]));
    mocks.put.mockRejectedValue(httpError(409, { code: "VERSION_CONFLICT" }));
    render(<SyllabusPage />);
    fireEvent.click((await screen.findAllByRole("button", { name: "Edit Physics version 1" }))[0]);
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    expect(await screen.findByText(/changed by someone else/)).toBeInTheDocument();
  });

  it("publishes only after a confirm that explains the old version", async () => {
    serve(full([row()]));
    mocks.post.mockResolvedValue({ data: {} });
    render(<SyllabusPage />);
    fireEvent.click(
      (await screen.findAllByRole("button", { name: "Publish Physics version 1" }))[0],
    );
    const dialog = await screen.findByRole("dialog");
    expect(
      within(dialog).getByText(/old published version is kept but replaced/),
    ).toBeInTheDocument();
    expect(mocks.post).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole("button", { name: "Publish" }));
    await waitFor(() =>
      expect(mocks.post).toHaveBeenCalledWith("/api/tenants/t1/syllabi/s1/publication", undefined, {
        headers: { "If-Match": '"3"' },
      }),
    );
  });
});
