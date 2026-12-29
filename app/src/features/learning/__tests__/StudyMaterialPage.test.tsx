import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import StudyMaterialPage from "../pages/StudyMaterialPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }));
vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post } }));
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
  id: "m1",
  title: "Chapter 1 notes",
  description: "Read before class",
  fileId: "f1",
  fileName: "notes.pdf",
  fileReady: true,
  subjectName: "Maths",
  audience: "Class 5 - A",
  uploadedBy: "me",
  uploadedByName: "Asha",
  createdAt: "2026-12-01T10:00:00Z",
  version: 2,
  ...over,
});
const choice = {
  courseOfferingId: "o1",
  sectionId: "s1",
  subjectGroupId: null,
  subjectName: "Maths",
  audience: "Class 5 - A",
};

function serve(list: unknown, choices: unknown = [choice]) {
  mocks.get.mockImplementation((url: string) => {
    if (url.endsWith("/download")) return Promise.resolve({ data: new Blob(["x"]) });
    const answer = url.endsWith("/choices") ? choices : list;
    return answer instanceof Error ? Promise.reject(answer) : Promise.resolve({ data: answer });
  });
}
const httpError = (status: number, data: object = {}) =>
  Object.assign(new Error("x"), { isAxiosError: true, response: { status, data } });
const full = (items: unknown[], canUpload = true, canOpen = true) => ({
  items,
  canUpload,
  canOpen,
});
const chooseFile = (file: File) =>
  fireEvent.change(screen.getByLabelText(/^File/), { target: { files: [file] } });

describe("StudyMaterialPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    URL.createObjectURL = vi.fn(() => "blob:1");
    URL.revokeObjectURL = vi.fn();
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
  });

  it("lists material and opens a file as a download", async () => {
    serve(full([row()]));
    render(<StudyMaterialPage />);
    expect((await screen.findAllByText("Chapter 1 notes")).length).toBeGreaterThan(0);
    fireEvent.click(screen.getAllByRole("button", { name: "Open file for Chapter 1 notes" })[0]);
    await waitFor(() =>
      expect(mocks.get).toHaveBeenCalledWith("/api/tenants/t1/files/f1/download", {
        responseType: "blob",
      }),
    );
  });

  it("waits for the security check before a file can be opened", async () => {
    serve(full([row({ fileReady: false })]));
    render(<StudyMaterialPage />);
    expect((await screen.findAllByText("Security check in progress")).length).toBeGreaterThan(0);
    expect(screen.queryByRole("button", { name: /^Open file/ })).not.toBeInTheDocument();
  });

  it("hides add, remove and open without the right", async () => {
    serve(full([row()], false, false));
    render(<StudyMaterialPage />);
    await screen.findAllByText("Chapter 1 notes");
    for (const name of ["Add material", /^Remove/, /^Open file/]) {
      expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
    }
  });

  it("offers remove only to the uploader", async () => {
    serve(full([row({ uploadedBy: "someone" })]));
    render(<StudyMaterialPage />);
    await screen.findAllByText("Chapter 1 notes");
    expect(screen.queryByRole("button", { name: /^Remove/ })).not.toBeInTheDocument();
  });

  it("removes after a confirm, sending the version", async () => {
    serve(full([row()]));
    mocks.post.mockResolvedValue({ data: {} });
    render(<StudyMaterialPage />);
    fireEvent.click((await screen.findAllByRole("button", { name: "Remove Chapter 1 notes" }))[0]);
    const dialog = await screen.findByRole("dialog");
    expect(mocks.post).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole("button", { name: "Remove" }));
    await waitFor(() =>
      expect(mocks.post).toHaveBeenCalledWith(
        "/api/tenants/t1/study-materials/m1/archive",
        undefined,
        {
          headers: { "If-Match": '"2"' },
        },
      ),
    );
  });

  it("shows the empty state", async () => {
    serve(full([]));
    render(<StudyMaterialPage />);
    expect(
      await screen.findByText("No material yet. Use Add material to share a file."),
    ).toBeInTheDocument();
  });

  it("shows a load error and tries again", async () => {
    serve(httpError(500));
    render(<StudyMaterialPage />);
    expect(await screen.findByText("Study material could not be loaded")).toBeInTheDocument();
    serve(full([row()]));
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect((await screen.findAllByText("Chapter 1 notes")).length).toBeGreaterThan(0);
  });

  it("says so when the list is refused", async () => {
    serve(httpError(403));
    render(<StudyMaterialPage />);
    expect(await screen.findByText("You can't do this")).toBeInTheDocument();
  });

  it("checks the form before sending", async () => {
    serve(full([]));
    render(<StudyMaterialPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Add material" }));
    await screen.findByRole("option", { name: "Class 5 - A - Maths" });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(screen.getByText("Choose a class and subject.")).toBeInTheDocument();
    expect(screen.getByText("Enter a title.")).toBeInTheDocument();
    expect(screen.getByText("Choose a file.")).toBeInTheDocument();
    chooseFile(new File([new Uint8Array(10 * 1024 * 1024 + 1)], "big.pdf"));
    expect(screen.getByText(/larger than 10 MB/)).toBeInTheDocument();
    expect(mocks.post).not.toHaveBeenCalled();
  });

  async function fillAndSave() {
    fireEvent.click(await screen.findByRole("button", { name: "Add material" }));
    await screen.findByRole("option", { name: "Class 5 - A - Maths" });
    fireEvent.change(screen.getByLabelText(/^Class and subject/), { target: { value: "o1|s1" } });
    fireEvent.change(screen.getByLabelText(/^Title/), { target: { value: "Week 2" } });
    chooseFile(new File(["x"], "week2.pdf"));
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
  }

  it("uploads the file first and then saves the material", async () => {
    serve(full([]));
    mocks.post.mockImplementation((url: string) =>
      Promise.resolve({ data: url.endsWith("/files") ? { fileId: "f9" } : {} }),
    );
    render(<StudyMaterialPage />);
    await fillAndSave();
    await waitFor(() => expect(mocks.post).toHaveBeenCalledTimes(2));
    const [url, form] = mocks.post.mock.calls[0] as [string, FormData];
    expect(url).toBe("/api/tenants/t1/files");
    expect(form.get("purpose")).toBe("STUDY_MATERIAL");
    expect(form.get("institutionId")).toBe("i1");
    expect(mocks.post.mock.calls[1]).toEqual([
      "/api/tenants/t1/study-materials",
      {
        institutionId: "i1",
        courseOfferingId: "o1",
        sectionId: "s1",
        subjectGroupId: null,
        title: "Week 2",
        description: "",
        fileId: "f9",
      },
    ]);
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("keeps the form open and shows why the server said no", async () => {
    serve(full([]));
    mocks.post.mockRejectedValue(
      httpError(422, {
        message: "This academic year is closed. Material can be added only to an open year.",
      }),
    );
    render(<StudyMaterialPage />);
    await fillAndSave();
    expect(await screen.findByText(/This academic year is closed/)).toBeInTheDocument();
    expect(screen.getByRole("dialog")).toBeInTheDocument();
  });
});
