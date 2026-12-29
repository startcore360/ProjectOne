import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import api from "../../../services/axios";
import { StudyMaterialList, SyllabusList } from "./LearningViews";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn() } }));

const material = <StudyMaterialList tenantId="t1" endpoint="/materials" teacherLabel="Class Teacher" />;
const syllabus = <SyllabusList tenantId="t1" endpoint="/syllabus" teacherLabel="Class Teacher" />;

describe("Study material and syllabus", () => {
  beforeEach(() => vi.resetAllMocks());

  it("downloads a checked file and hides the button while the check runs", async () => {
    vi.mocked(api.get)
      .mockResolvedValueOnce({ data: [
        { id: "1", title: "Notes", subjectName: "Maths", fileId: "f1", fileName: "notes.pdf", fileReady: true },
        { id: "2", title: "Slides", subjectName: "Maths", fileId: "f2", fileName: "slides.pdf", fileReady: false },
      ] } as never)
      .mockResolvedValueOnce({ data: new Blob(["x"]) } as never);
    URL.createObjectURL = vi.fn(() => "blob:x");
    URL.revokeObjectURL = vi.fn();
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
    render(material);
    expect(await screen.findByText("Security check in progress")).toBeInTheDocument();
    expect(screen.getAllByRole("button", { name: /download/i })).toHaveLength(1);
    fireEvent.click(screen.getByRole("button", { name: "Download notes.pdf" }));
    await waitFor(() => expect(click).toHaveBeenCalled());
    expect(api.get).toHaveBeenLastCalledWith("/api/tenants/t1/files/f1/download", { responseType: "blob" });
    click.mockRestore();
  });

  it("shows syllabus text", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [{ id: "1", subjectName: "English", contentText: "Unit 1: Poems" }] } as never);
    render(syllabus);
    expect(await screen.findByText("Unit 1: Poems")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /download/i })).not.toBeInTheDocument();
  });

  it.each([[material, "No study material yet"], [syllabus, "No syllabus published yet"]])("shows an empty state", async (view, title) => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [] } as never);
    render(view);
    expect(await screen.findByText(title)).toBeInTheDocument();
  });

  it("retries after an error", async () => {
    vi.mocked(api.get).mockRejectedValueOnce({ response: { status: 500 } }).mockResolvedValueOnce({ data: [] } as never);
    render(material);
    fireEvent.click(await screen.findByRole("button", { name: "Retry" }));
    expect(await screen.findByText("No study material yet")).toBeInTheDocument();
  });

  it("gives no retry when refused", async () => {
    vi.mocked(api.get).mockRejectedValueOnce({ response: { status: 403 } });
    render(syllabus);
    expect(await screen.findByText(/You don't have access to syllabus/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Retry" })).not.toBeInTheDocument();
  });
});
