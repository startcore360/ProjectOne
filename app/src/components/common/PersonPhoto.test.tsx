import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { personPhotoApi } from "../../services/personPhotoApi";
import { PersonPhoto } from "./PersonPhoto";

vi.mock("../../services/personPhotoApi", () => ({ personPhotoApi: { get: vi.fn(), save: vi.fn(), remove: vi.fn() }, smallerPhoto: async (file: File) => file }));
const show = (canEdit = true) => { const onKnown = vi.fn(); render(<PersonPhoto tenantId="t1" person="students" profileId="p1" name="Ravi Rao" canEdit={canEdit} onKnown={onKnown} />); return onKnown; };

describe("PersonPhoto", () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => "blob:x"); URL.revokeObjectURL = vi.fn();
    vi.mocked(personPhotoApi.get).mockReset().mockResolvedValue(null);
    vi.mocked(personPhotoApi.save).mockReset().mockResolvedValue({ width: 1, height: 1 });
    vi.mocked(personPhotoApi.remove).mockReset().mockResolvedValue({} as never);
  });

  it("adds a photo and shows it", async () => {
    const onKnown = show();
    const input = await screen.findByLabelText("Add photo");
    expect(onKnown).toHaveBeenLastCalledWith(false);
    expect(screen.getByText(/parents' permission/)).toBeInTheDocument();
    vi.mocked(personPhotoApi.get).mockResolvedValue(new Blob(["x"]));
    fireEvent.change(input, { target: { files: [new File(["x"], "a.jpg", { type: "image/jpeg" })] } });
    expect(await screen.findByAltText("Photo of Ravi Rao")).toBeInTheDocument();
    expect(onKnown).toHaveBeenLastCalledWith(true);
  });
  it("refuses other files before they are sent", async () => {
    show();
    fireEvent.change(await screen.findByLabelText("Add photo"), { target: { files: [new File(["x"], "a.exe", { type: "application/x-msdownload" })] } });
    expect(await screen.findByText("Use a JPG or PNG photo.")).toBeInTheDocument();
    expect(personPhotoApi.save).not.toHaveBeenCalled();
  });
  it("asks before it removes a photo", async () => {
    vi.mocked(personPhotoApi.get).mockResolvedValue(new Blob(["x"]));
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Remove" }));
    expect(personPhotoApi.remove).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("button", { name: "Remove photo" }));
    await waitFor(() => expect(personPhotoApi.remove).toHaveBeenCalledWith("t1", "students", "p1"));
  });
  it("shows the photo without buttons to someone who may not edit, and can try again", async () => {
    vi.mocked(personPhotoApi.get).mockRejectedValueOnce(new Error("down"));
    show(false);
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByText(/Ask someone who may edit the profile/)).toBeInTheDocument();
    expect(screen.queryByLabelText("Add photo")).not.toBeInTheDocument();
  });
});
