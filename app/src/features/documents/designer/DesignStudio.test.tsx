import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import DesignStudio from "./DesignStudio";
import { designApi } from "./designApi";
import type { Design, DesignRequest } from "./designTypes";

vi.mock("./designApi", () => ({ designApi: { library: vi.fn(), preview: vi.fn(), samplePdf: vi.fn(), uploadPicture: vi.fn(), checkFile: vi.fn() } }));
const read = vi.hoisted(() => ({ openPicture: vi.fn(), readHtml: vi.fn(), made: null as unknown }));
vi.mock("./import/readPicture", () => ({ openPicture: read.openPicture }));
vi.mock("./import/readHtml", () => ({ readHtml: read.readHtml, HtmlProblem: class HtmlProblem extends Error {} }));
vi.mock("./import/PictureImport", () => ({ default: ({ onDone }: { onDone: (made: unknown) => void }) => <button type="button" onClick={() => onDone(read.made)}>Finish picture</button> }));

const design: Design = {
  version: 2, kind: "ID_CARD", page: { width: 54, height: 85.6 }, back: null, printNote: "keep me",
  front: { fill: "#FFFFFF", elements: [
    { id: "e1", type: "TEXT", name: "Title", x: 5, y: 5, w: 40, h: 6, text: "SCHOOL", size: 9, color: "#102A56" },
    { id: "e2", type: "QR", name: "QR code", x: 20, y: 60, w: 16, h: 16 },
    { id: "e3", type: "TEXT", name: "Name", x: 5, y: 45, w: 44, h: 7, text: "{{fullName}}", size: 10 },
  ] },
};
const drawn = (designJson: string) => ({ designJson, sides: [{ side: "front" as const, background: "<svg/>",
  items: (JSON.parse(designJson) as Design).front.elements.map((item) => ({ id: item.id, x: item.x, y: item.y, w: item.w, h: item.h, svg: "<svg/>" })) }] });
const show = (props: Partial<Parameters<typeof DesignStudio>[0]> = {}) => {
  const onSave = vi.fn().mockResolvedValue(undefined), onClose = vi.fn();
  render(<DesignStudio tenantId="t1" institutionId="i1" kind="ID_CARD" start={null} onSave={onSave} onClose={onClose} {...props} />);
  return { onSave: (props.onSave as typeof onSave) ?? onSave, onClose };
};
const lastDesign = () => JSON.parse((vi.mocked(designApi.preview).mock.calls.at(-1)![1] as DesignRequest).designJson) as Design;

describe("DesignStudio", () => {
  beforeEach(() => {
    localStorage.clear();
    vi.mocked(designApi.library).mockReset().mockResolvedValue({ fields: [{ key: "fullName", label: "Full name", personal: false }],
      designs: [{ key: "premium", name: "Premium", description: "Blue", designJson: JSON.stringify(design), previewSvg: "<svg/>" },
        { key: "blank", name: "Empty card", description: "", designJson: JSON.stringify({ ...design, front: { fill: "#FFFFFF", elements: [] } }), previewSvg: "<svg/>" }] });
    vi.mocked(designApi.preview).mockReset().mockImplementation(async (_tenant, body) => drawn(body.designJson));
  });

  it("guides from a ready design to a saved one, and keeps settings this screen does not know", async () => {
    const { onSave } = show();
    expect(screen.getByText("Create your own design, or start from a ready one.")).toBeInTheDocument();
    fireEvent.click(await screen.findByRole("button", { name: /Premium/ }));

    fireEvent.click(screen.getByRole("button", { name: "Change Title" }));
    fireEvent.change(screen.getByDisplayValue("SCHOOL"), { target: { value: "MY SCHOOL" } });
    await waitFor(() => expect(lastDesign().front.elements[0].text).toBe("MY SCHOOL"));

    fireEvent.click(screen.getByRole("button", { name: "Next: check it" }));
    fireEvent.change(screen.getByLabelText("Try it with"), { target: { value: "LONG_NAME" } });
    await waitFor(() => expect(vi.mocked(designApi.preview).mock.calls.at(-1)![1].sample).toBe("LONG_NAME"));

    fireEvent.change(screen.getByLabelText(/Name of this design/), { target: { value: " " } });
    fireEvent.click(screen.getByRole("button", { name: "Save design" }));
    expect(await screen.findByText("Give this design a name.")).toBeInTheDocument();
    expect(onSave).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText(/Name of this design/), { target: { value: "Class cards" } });
    fireEvent.click(screen.getByRole("button", { name: "Save design" }));
    await waitFor(() => expect(onSave).toHaveBeenCalledTimes(1));
    const saved = JSON.parse(onSave.mock.calls[0][0].designJson) as Design;
    expect(onSave.mock.calls[0][0]).toMatchObject({ name: "Class cards", holderType: "STUDENT" });
    expect(saved.printNote).toBe("keep me");
    expect(saved.front.elements[0].text).toBe("MY SCHOOL");
  });

  it("creates an own design from an empty card, without items lying on each other", async () => {
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Start with an empty card" }));
    fireEvent.click(await screen.findByRole("button", { name: "+ Person's name" }));
    fireEvent.click(screen.getByRole("button", { name: "Done" }));
    fireEvent.click(screen.getByRole("button", { name: "+ Photo" }));
    await waitFor(() => expect(lastDesign().front.elements).toHaveLength(2));
    const [name, photo] = lastDesign().front.elements;
    expect(name.text).toBe("{{fullName}}");
    expect(photo.y).toBeGreaterThanOrEqual(name.y + name.h);
  });

  it("checks a picture first, makes a live design from it and saves its pieces", async () => {
    vi.mocked(designApi.checkFile).mockResolvedValue("PICTURE");
    vi.mocked(designApi.uploadPicture).mockResolvedValue({ fileId: "f1", scanStatus: "CLEAN" });
    read.openPicture.mockResolvedValue(document.createElement("canvas"));
    read.made = { design: { ...design, front: { fill: "#FFFFFF", elements: [design.front.elements[2], { id: "l", type: "IMAGE", name: "Logo", x: 1, y: 1, w: 8, h: 8 }] } },
      pictures: [{ side: "front", id: "l", file: new File(["x"], "piece.png", { type: "image/png" }) }], notes: ["Check the logo."] };
    show();
    fireEvent.click(await screen.findByRole("button", { name: /Use a picture/ }));
    fireEvent.change(screen.getByLabelText("Upload a picture"), { target: { files: [new File(["x"], "card.png", { type: "image/png" })] } });
    fireEvent.click(await screen.findByRole("button", { name: "Finish picture" }));
    await waitFor(() => expect(lastDesign().front.elements[1].fileId).toBe("f1"));
    expect(lastDesign().front.elements[0].text).toBe("{{fullName}}");
    expect(screen.getByText("Check the logo.")).toBeInTheDocument();
  });

  it("never opens a file that is not safe", async () => {
    read.readHtml.mockClear();
    vi.mocked(designApi.checkFile).mockRejectedValue(Object.assign(new Error("no"), { isAxiosError: true, response: { status: 422, data: { code: "FILE_INFECTED", error: "This file is not safe, so it was not used. Do not upload it again." } } }));
    show();
    fireEvent.click(await screen.findByRole("button", { name: /Use my HTML file/ }));
    expect(screen.getByText("{{fullName}}")).toBeInTheDocument();
    expect(screen.getByText("{{qrCode}}")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Upload my HTML"), { target: { files: [new File(["<p>"], "id-card.html", { type: "text/html" })] } });
    expect(await screen.findByText(/This file is not safe/)).toBeInTheDocument();
    expect(read.readHtml).not.toHaveBeenCalled();
    expect(read.openPicture).not.toHaveBeenCalledTimes(2);
  });

  it("will not save a design without the person's name, and offers to add it", async () => {
    const { onSave } = show({ start: { name: "Old", designJson: JSON.stringify({ ...design, front: { ...design.front, elements: design.front.elements.slice(0, 2) } }) } });
    expect(await screen.findByText(/would be the same for everyone/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Next: check it" }));
    fireEvent.click(screen.getByRole("button", { name: "Save design" }));
    expect(onSave).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Add the name" }));
    await waitFor(() => expect(screen.queryByText(/would be the same for everyone/)).not.toBeInTheDocument());
  });

  it("changes the words of the design when the card is for staff", async () => {
    const words = (title: string) => ({ ...design, front: { ...design.front, elements: [{ ...design.front.elements[0], text: title }, ...design.front.elements.slice(1)] } });
    vi.mocked(designApi.library).mockImplementation(async (_tenant, { holderType }) => ({ fields: [{ key: "fullName", label: "Full name", personal: false }, ...(holderType === "STAFF" ? [{ key: "designation", label: "Designation", personal: false }] : [{ key: "rollNumber", label: "Roll number", personal: false }])],
      designs: [{ key: "premium", name: "Premium", description: "", designJson: JSON.stringify(words(holderType === "STAFF" ? "STAFF CARD" : "STUDENT CARD")), previewSvg: "<svg/>" }] }));
    show();
    fireEvent.click(await screen.findByRole("button", { name: /Premium/ }));
    fireEvent.change(screen.getByLabelText("Who is this card for?"), { target: { value: "STAFF" } });
    await waitFor(() => expect(lastDesign().front.elements[0].text).toBe("STAFF CARD"));
    expect(screen.getByText(/We changed the words of your design/)).toBeInTheDocument();
  });

  it("lets the user choose QR code, barcode, both or none", async () => {
    show({ start: { name: "Old", designJson: JSON.stringify(design) } });
    fireEvent.click(await screen.findByRole("button", { name: "Both" }));
    await waitFor(() => expect(lastDesign().front.elements.map((item) => item.type)).toContain("BARCODE"));
    fireEvent.click(screen.getByRole("button", { name: "None" }));
    expect(screen.getByText(/Nobody can check this card by scanning/)).toBeInTheDocument();
    await waitFor(() => expect(lastDesign().front.elements.filter((item) => ["QR", "BARCODE"].includes(item.type)).every((item) => item.visible === false)).toBe(true));
  });

  it("takes a logo uploaded on the design screen", async () => {
    vi.mocked(designApi.uploadPicture).mockResolvedValue({ fileId: "logo1", scanStatus: "CLEAN" });
    show({ start: { name: "Old", designJson: JSON.stringify(design) } });
    fireEvent.click(await screen.findByRole("button", { name: "+ Logo" }));
    fireEvent.change(screen.getByLabelText("Upload your logo"), { target: { files: [new File(["x"], "logo.png", { type: "image/png" })] } });
    await waitFor(() => expect(lastDesign().front.elements[3]).toMatchObject({ type: "IMAGE", name: "Logo", fileId: "logo1" }));
  });

  it("hides, adds and undoes", async () => {
    show({ start: { name: "Old", designJson: JSON.stringify(design) } });
    fireEvent.click(await screen.findByRole("switch", { name: "QR code" }));
    await waitFor(() => expect(lastDesign().front.elements[1].visible).toBe(false));
    fireEvent.click(screen.getByRole("button", { name: "Undo" }));
    await waitFor(() => expect(lastDesign().front.elements[1].visible).toBeUndefined());
    fireEvent.click(screen.getByRole("button", { name: "+ Signature" }));
    await waitFor(() => expect(lastDesign().front.elements).toHaveLength(4));
  });

  it("moves an item by dragging, as one undo step, and with the arrow keys", async () => {
    show({ start: { name: "Old", designJson: JSON.stringify(design) } });
    const page = await screen.findByTestId("design-page");
    const scale = Math.min(528 / 54, 480 / 85.6);
    const at = (x: number, y: number) => ({ clientX: x * scale, clientY: y * scale, button: 0, pointerId: 1 });
    // jsdom has no PointerEvent, so mouse events carry the position.
    const fire = (type: string, x: number, y: number) => fireEvent(page, new MouseEvent(type, { bubbles: true, ...at(x, y) }));
    fire("pointerdown", 28, 68); fire("pointermove", 28, 40); fire("pointermove", 28, 38); fire("pointerup", 28, 38);
    await waitFor(() => expect(lastDesign().front.elements[1].y).toBeLessThan(35));
    fireEvent.click(screen.getByRole("button", { name: "Undo" }));
    await waitFor(() => expect(lastDesign().front.elements[1].y).toBe(60));
    expect(screen.getByRole("button", { name: "Undo" })).toBeDisabled();
    fireEvent.keyDown(within(page).getByRole("button", { name: /^QR code/ }), { key: "ArrowDown" });
    await waitFor(() => expect(lastDesign().front.elements[1].y).toBe(60.5));
  });

  it("explains a version conflict and keeps the work", async () => {
    const onSave = vi.fn().mockRejectedValue({ response: { status: 409, data: {} } });
    show({ start: { name: "Old", designJson: JSON.stringify(design) }, onSave });
    fireEvent.click(await screen.findByRole("button", { name: "Next: check it" }));
    fireEvent.click(screen.getByRole("button", { name: "Save design" }));
    expect(await screen.findByText(/Someone else changed this design/)).toBeInTheDocument();
    expect(screen.getByLabelText(/Name of this design/)).toHaveValue("Old");
  });

  it("asks before closing with unsaved changes", async () => {
    const { onClose } = show({ start: { name: "Old", designJson: JSON.stringify(design) } });
    fireEvent.click(await screen.findByRole("switch", { name: "QR code" }));
    fireEvent.click(screen.getByRole("button", { name: "Close" }));
    fireEvent.click(await screen.findByRole("button", { name: "Leave" }));
    await waitFor(() => expect(onClose).toHaveBeenCalled());
  });

  it("offers to try again when the ready designs do not load", async () => {
    vi.mocked(designApi.library).mockRejectedValueOnce(new Error("down"));
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByRole("button", { name: /Premium/ })).toBeInTheDocument();
  });
});
