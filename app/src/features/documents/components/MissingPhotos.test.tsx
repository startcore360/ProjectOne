import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { personPhotoApi } from "../../../services/personPhotoApi";
import MissingPhotos from "./MissingPhotos";
import { matchPhotos } from "./matchPhotos";

vi.mock("../../../services/personPhotoApi", () => ({ personPhotoApi: { save: vi.fn() }, smallerPhoto: async (file: File) => file }));
const photo = (name: string, type = "image/jpeg") => new File(["x"], name, { type });
const noPhoto = [{ profileId: "p1", fullName: "Ravi Rao", profileCode: "INT-STU-0001" }, { profileId: "p2", fullName: "Asha Nair", profileCode: "INT-STU-0002" }, { profileId: "p3", fullName: "Kiran Das", profileCode: "INT-STU-0010" }];
const show = (canEdit = true) => {
  const onIssue = vi.fn(), onCancel = vi.fn();
  render(<MissingPhotos tenantId="t1" check={{ total: 40, noPhoto }} canEdit={canEdit} busy={false} onIssue={onIssue} onCancel={onCancel} />);
  return { onIssue, onCancel };
};

describe("MissingPhotos", () => {
  beforeEach(() => { vi.mocked(personPhotoApi.save).mockReset().mockResolvedValue({ width: 1, height: 1 }); });

  it("matches a photo only when the whole code fits one student", () => {
    const files = ["int_stu_0001.JPG", "INT-STU-001.jpg", "0002.jpg", "INT-STU-0010.png", "INT STU 0010.jpg", "holiday.jpg"].map((name) => photo(name));
    const { pairs, unmatched } = matchPhotos(files, noPhoto);
    expect(pairs.map(({ who }) => who.fullName)).toEqual(["Ravi Rao"]);
    expect(unmatched).toHaveLength(5);
  });

  it("names everybody without a photo, and accepts exactly those people", () => {
    const { onIssue, onCancel } = show();
    expect(screen.getByRole("heading", { name: "3 of 40 students have no photo" })).toBeInTheDocument();
    ["Ravi Rao", "Asha Nair", "Kiran Das"].forEach((name) => expect(screen.getByText(name)).toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(onCancel).toHaveBeenCalled(); expect(onIssue).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Make all 40 without these photos" }));
    expect(onIssue).toHaveBeenCalledWith(["p1", "p2", "p3"]);
  });

  it("saves many photos at once, lists what does not fit, and can try a failed one again", async () => {
    vi.mocked(personPhotoApi.save).mockImplementation(async (_t, _p, id) => { if (id === "p2" && vi.mocked(personPhotoApi.save).mock.calls.filter((call) => call[2] === "p2").length === 1) throw new Error("x"); return { width: 1, height: 1 }; });
    const { onIssue } = show();
    fireEvent.change(screen.getByLabelText("Add many photos at once"), { target: { files: [photo("INT-STU-0001.jpg"), photo("INT-STU-0002.jpg"), photo("beach.jpg")] } });
    expect(await screen.findByText(/does not match one student/)).toHaveTextContent("beach.jpg");
    fireEvent.click(await screen.findByRole("button", { name: "Try these again" }));
    await waitFor(() => expect(screen.getByRole("heading", { name: "1 of 40 students have no photo" })).toBeInTheDocument());
    await waitFor(() => expect(screen.getByRole("button", { name: "Make all 40 without this photo" })).toBeEnabled());
    fireEvent.click(screen.getByRole("button", { name: "Make all 40 without this photo" }));
    expect(onIssue).toHaveBeenCalledWith(["p3"]);
  });

  it("waits and goes on when the server asks to slow down", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    vi.mocked(personPhotoApi.save).mockRejectedValueOnce({ response: { status: 429 } });
    show();
    fireEvent.change(screen.getByLabelText("Add photo for Ravi Rao"), { target: { files: [photo("a.jpg")] } });
    expect(await screen.findByText(/Waiting a moment/)).toBeInTheDocument();
    await vi.advanceTimersByTimeAsync(15_500);
    vi.useRealTimers();
    await waitFor(() => expect(screen.queryByText("Ravi Rao")).not.toBeInTheDocument());
    expect(personPhotoApi.save).toHaveBeenCalledTimes(2);
  });

  it("shows the names but no upload to someone who may not edit students", () => {
    show(false);
    expect(screen.getByText("Ravi Rao")).toBeInTheDocument();
    expect(screen.queryByLabelText(/Add/)).not.toBeInTheDocument();
  });
});
