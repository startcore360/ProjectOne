import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { DesignField } from "../designTypes";
import PictureImport from "./PictureImport";
import * as reader from "./readPicture";
import type { Found } from "./readPicture";

vi.mock("./readPicture", async (load) => ({
  ...(await load<typeof import("./readPicture")>()),
  flatten: vi.fn(), readWords: vi.fn(), findPictures: vi.fn(), understand: vi.fn(), buildDesign: vi.fn(),
}));

const fields = [["fullName", "Full name"], ["classSection", "Class and section"]].map(([key, label]) => ({ key, label, sample: "", personal: false })) as unknown as DesignField[];
const canvas = (width: number, height: number) => Object.assign(document.createElement("canvas"), { width, height });
const word = (id: string, text: string, as: string, y: number): Found => ({ id, text, as, x: 20, y, w: 200, h: 20, sure: true });
const imported = { design: {}, pictures: [], notes: [] };

function open(more: Partial<Parameters<typeof PictureImport>[0]> = {}) {
  const onDone = vi.fn().mockResolvedValue(undefined), onCancel = vi.fn();
  render(<PictureImport picture={canvas(540, 856)} kind="ID_CARD" fields={fields} schoolHasLogo onDone={onDone} onCancel={onCancel} {...more} />);
  return { onDone, onCancel };
}
const read = async () => { fireEvent.click(screen.getByRole("button", { name: "Read this picture" })); await screen.findByText("2. Check what we found"); };

beforeEach(() => {
  vi.mocked(reader.flatten).mockReturnValue({ canvas: canvas(540, 856), paper: { width: 54, height: 85.6 } });
  vi.mocked(reader.readWords).mockResolvedValue([]);
  vi.mocked(reader.findPictures).mockReturnValue([]);
  vi.mocked(reader.understand).mockReturnValue([word("w1", "Arav Sharma", "words", 400), word("w2", "IX - B", "classSection", 440)]);
  vi.mocked(reader.buildDesign).mockResolvedValue(imported as never);
});

describe("PictureImport", () => {
  it("does not go on until it knows where the name is", async () => {
    const { onDone } = open();
    await read();
    const make = screen.getByRole("button", { name: "Make my design" });
    expect(make).toBeDisabled();
    fireEvent.change(screen.getByLabelText("What is Arav Sharma?"), { target: { value: "fullName" } });
    expect(make).toBeEnabled();
    fireEvent.click(make);
    await waitFor(() => expect(onDone).toHaveBeenCalledWith(imported));
    const [, found, kind, style, hasLogo] = vi.mocked(reader.buildDesign).mock.calls.at(-1)!;
    expect(found[0]).toMatchObject({ text: "Arav Sharma", as: "fullName", sure: true });
    expect([kind, style, hasLogo]).toEqual(["ID_CARD", "SHAPES", true]);
  });

  it("can keep the picture behind", async () => {
    vi.mocked(reader.understand).mockReturnValue([word("w1", "Arav Sharma", "fullName", 400)]);
    open();
    await read();
    fireEvent.click(screen.getByRole("radio", { name: /My picture stays behind/ }));
    fireEvent.click(screen.getByRole("button", { name: "Make my design" }));
    await waitFor(() => expect(vi.mocked(reader.buildDesign).mock.calls.at(-1)![3]).toBe("BACKGROUND"));
  });

  it("lets the user mark everything by hand when the words cannot be read", async () => {
    vi.mocked(reader.readWords).mockRejectedValue(new Error("no reader"));
    open();
    await read();
    expect(document.body).toHaveTextContent("The words could not be read.");
    fireEvent.click(screen.getByRole("button", { name: "+ Add a box" }));
    fireEvent.change(screen.getByLabelText("What is this?"), { target: { value: "fullName" } });
    expect(screen.getByRole("button", { name: "Make my design" })).toBeEnabled();
  });

  it("can be stopped while reading, and nothing comes later", async () => {
    vi.mocked(reader.readWords).mockImplementation((_canvas, signal) => new Promise((_done, fail) => signal.addEventListener("abort", () => fail(new Error("stopped")))));
    open();
    fireEvent.click(screen.getByRole("button", { name: "Read this picture" }));
    await waitFor(() => expect(reader.readWords).toHaveBeenCalled());
    fireEvent.click(await screen.findByRole("button", { name: "Stop" }));
    expect(await screen.findByRole("button", { name: "Read this picture" })).toBeEnabled();
    expect(screen.queryByText("2. Check what we found")).toBeNull();
  });

  it("moves a corner with the keyboard", async () => {
    open();
    fireEvent.keyDown(screen.getByRole("button", { name: /Top left corner/ }), { key: "ArrowRight", shiftKey: true });
    await read();
    expect(vi.mocked(reader.flatten).mock.calls.at(-1)![1][0].x).toBeGreaterThan(5);
  });
});
